/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import dagger.hilt.android.AndroidEntryPoint
import io.github.aymanmh.semanticphotosearch.app.AppForegroundState
import io.github.aymanmh.semanticphotosearch.data.index.AppOpenDecision
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.SearchableCount
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Foreground service that keeps a bulk index alive with the screen off. It does not own the run:
 * `IndexingCoordinator` does, so an app-open trigger, the worker and the service share one lock.
 */
@AndroidEntryPoint
class IndexingService : Service() {
    @Inject
    lateinit var coordinator: IndexingCoordinator

    @Inject
    lateinit var appForeground: AppForegroundState

    @Inject
    lateinit var vectorIndex: VectorIndex

    @Inject
    lateinit var searchableCount: SearchableCount

    @Inject
    lateinit var settings: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var runJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var ownsRun: Boolean = false

    override fun onCreate() {
        super.onCreate()
        IndexingNotifications.ensureChannels(this)
        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock =
            powerManager
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:indexing")
                ?.apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            // 13.5 F: the notification does not carry its own paused/running flag. It flips the
            // one observed state through SetUserPaused and is rebuilt from that state.
            ACTION_TOGGLE_PAUSE -> {
                scope.launch {
                    val active = coordinator.state.value.active
                    if (active) {
                        val paused = coordinator.toggleUserPaused()
                        // Rebuild only once the observed state has caught up with the write.
                        coordinator.userPaused.first { it == paused }
                        updateNotification()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            ?.cancel(IndexingNotifications.PROGRESS_NOTIFICATION_ID)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
                return START_STICKY
            }
        }

        if (intent == null) {
            startInForeground()
            scope.launch { handleNullIntent() }
            return START_STICKY
        }

        startInForeground()
        acquireWakeLock()
        val forceNow = intent.getBooleanExtra(EXTRA_FORCE_NOW, false)

        if (runJob?.isActive != true) {
            val trigger = intent.trigger()
            runJob = scope.launch { runUntilFinished(trigger, forceNow) }
        } else {
            val trigger = intent.trigger()
            Timber.i("Indexing service trigger: trigger=%s source=service", trigger)
            Timber.i("Indexing service trigger skipped: trigger=%s reason=run_active", trigger)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (ownsRun) coordinator.cancelActive()
        scope.cancel()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    /** `START_STICKY` restart: use the same decision as the app-open check. */
    private suspend fun handleNullIntent() {
        when (val decision = coordinator.appOpenDecision()) {
            is AppOpenDecision.ResumeService -> {
                Timber.i("Indexing service restart: trigger=%s", decision.trigger)
                acquireWakeLock()
                runJob = scope.launch { runUntilFinished(decision.trigger) }
            }

            AppOpenDecision.RequestAppOpen -> {
                Timber.i("Indexing service restart: requesting APP_OPEN")
                coordinator.request(IndexTrigger.APP_OPEN)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            AppOpenDecision.RunActive -> {
                Timber.i("Indexing service restart skipped: reason=run_active")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            AppOpenDecision.Stopped -> {
                Timber.i("Indexing service restart skipped: reason=with_indexing_stopped")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun runUntilFinished(
        trigger: IndexTrigger,
        forceNow: Boolean = false,
    ) {
        if (!coordinator.startServiceRun(trigger, forceNow)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        ownsRun = true

        val progressJob =
            scope.launch {
                coordinator.progress.collect {
                    updateNotification()
                }
            }
        // Slice 9.2: a run waiting for the charger is not doing work; do not hold the wake lock.
        val waitingJob =
            scope.launch {
                coordinator.state.collect { state ->
                    if (state.waitingForCharger) {
                        releaseWakeLock()
                    } else if (state.active) {
                        acquireWakeLock()
                    }
                }
            }
        val pauseJob =
            scope.launch {
                coordinator.pauseReasons.collect { reasons ->
                    updateWakeLock(reasons)
                    updateNotification()
                }
            }
        val userPauseJob =
            scope.launch {
                coordinator.userPaused.collect { updateNotification() }
            }

        coordinator.state.first { !it.active }

        progressJob.cancel()
        waitingJob.cancel()
        pauseJob.cancel()
        userPauseJob.cancel()

        val final = coordinator.progress.value
        if (final != null && shouldNotifyCompletion(trigger, final.phase)) {
            notifyCompletion(final)
        } else if (final != null) {
            IndexingNotifications.notifyFailureIfNeeded(
                context = this,
                phase = final.phase,
                abort = final.abort,
                failureVisibleInUi = appForeground.failureVisibleInUi(),
            )
        }
        getSystemService(NotificationManager::class.java)?.cancel(IndexingNotifications.PROGRESS_NOTIFICATION_ID)
        Timber.i("Indexing service finished: trigger=%s phase=%s", trigger, final?.phase)
        ownsRun = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        releaseWakeLock()
        stopSelf()
    }

    private fun startInForeground() {
        val notification =
            IndexingNotifications.progress(
                context = this,
                progress = coordinator.progress.value,
                pauseReasons = coordinator.pauseReasons.value,
                userPaused = coordinator.userPaused.value,
                active = coordinator.state.value.active,
                waitingForCharger = coordinator.state.value.waitingForCharger,
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                IndexingNotifications.PROGRESS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(IndexingNotifications.PROGRESS_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val notification =
            IndexingNotifications.progress(
                context = this,
                progress = coordinator.progress.value,
                pauseReasons = coordinator.pauseReasons.value,
                userPaused = coordinator.userPaused.value,
                active = coordinator.state.value.active,
                waitingForCharger = coordinator.state.value.waitingForCharger,
            )
        getSystemService(NotificationManager::class.java)
            ?.notify(IndexingNotifications.PROGRESS_NOTIFICATION_ID, notification)
    }

    private suspend fun notifyCompletion(progress: IndexProgress) {
        // C: the same searchable total the in-app banner shows (indexed ∩ eligible), not this
        // run's new-photo delta. The raw count is only a fallback when the catalog cannot be read.
        val searchable =
            runCatching { searchableCount() }.getOrNull()
                ?: runCatching { vectorIndex.count() }.getOrDefault(progress.total)
        val indexVideos =
            runCatching { settings.settings.first().indexVideos }.getOrDefault(false)
        getSystemService(NotificationManager::class.java)
            ?.notify(
                IndexingNotifications.DONE_NOTIFICATION_ID,
                IndexingNotifications.completion(
                    this,
                    searchable = searchable,
                    newPhotos = progress.total,
                    indexVideos = indexVideos,
                ),
            )
        getSystemService(NotificationManager::class.java)?.cancel(IndexingNotifications.PROGRESS_NOTIFICATION_ID)
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) {
            lock.acquire()
            Timber.i("Indexing wake lock acquired")
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) {
            lock.release()
            Timber.i("Indexing wake lock released")
        }
    }

    private fun updateWakeLock(reasons: Set<PauseReason>) {
        val batterySensitive =
            reasons.any {
                it == PauseReason.USER ||
                    it == PauseReason.LOW_BATTERY ||
                    it == PauseReason.BATTERY_SAVER
            }
        if (batterySensitive) {
            releaseWakeLock()
        } else if (coordinator.state.value.active) {
            acquireWakeLock()
        }
    }

    private fun Intent?.trigger(): IndexTrigger {
        val name = this?.getStringExtra(EXTRA_TRIGGER)
        return name?.let { runCatching { IndexTrigger.valueOf(it) }.getOrNull() } ?: IndexTrigger.APP_OPEN
    }

    companion object {
        private const val ACTION_TOGGLE_PAUSE =
            "io.github.aymanmh.semanticphotosearch.action.TOGGLE_PAUSE_INDEXING"
        private const val EXTRA_TRIGGER = "trigger"
        private const val EXTRA_FORCE_NOW = "force_now"

        fun startIntent(
            context: Context,
            trigger: IndexTrigger,
            forceNow: Boolean = false,
        ): Intent =
            Intent(context, IndexingService::class.java)
                .putExtra(EXTRA_TRIGGER, trigger.name)
                .putExtra(EXTRA_FORCE_NOW, forceNow)

        fun commandIntent(context: Context): PendingIntent {
            val intent = Intent(context, IndexingService::class.java).setAction(ACTION_TOGGLE_PAUSE)
            return PendingIntent.getService(
                context,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}

/** The first index posts the completion notification; resumed bulk runs keep their trigger. */
internal fun shouldNotifyCompletion(
    trigger: IndexTrigger,
    phase: IndexPhase?,
): Boolean = trigger == IndexTrigger.FIRST_INDEX && phase == IndexPhase.DONE

/**
 * Model-missing and permission-lost aborts need the user (`runtime-behaviour.md` §6.3). Nothing is
 * posted while the app is in the foreground: the banner already shows the failure.
 */
internal fun shouldNotifyFailure(
    phase: IndexPhase?,
    abort: AbortReason?,
    failureVisibleInUi: Boolean,
): Boolean =
    !failureVisibleInUi &&
        phase == IndexPhase.ABORTED &&
        (abort == AbortReason.MODEL_MISSING || abort == AbortReason.NO_PERMISSION)
