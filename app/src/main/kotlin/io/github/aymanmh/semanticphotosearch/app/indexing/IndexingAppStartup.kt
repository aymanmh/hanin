/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.annotation.SuppressLint
import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.index.AppOpenDecision
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadScheduler
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.PhotoCatalog
import io.github.aymanmh.semanticphotosearch.domain.ReconcileIndex
import io.github.aymanmh.semanticphotosearch.domain.ReconcileResult
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-start work: schedule the six-hour update job with the current constraints, then let the
 * coordinator decide between resuming an interrupted service run and an app-open update.
 */
@Singleton
class IndexingAppStartup
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val coordinator: IndexingCoordinator,
        private val settings: SettingsRepository,
        private val modelFiles: ModelFiles,
        private val downloads: ModelDownloadScheduler,
        private val catalog: PhotoCatalog,
        private val reconcileIndex: ReconcileIndex,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        @Volatile
        private var observingDownloads = false

        fun onAppStart() {
            observeModelDownloads()
            scope.launch {
                Timber.i(
                    "App start: sinceProcessStartMs=%d",
                    android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime(),
                )
                // Item D: reconcile the index with what MediaStore exposes before anything else,
                // so a revoke purges even when the model or onboarding state would skip the run.
                val reconciled = reconcile()
                val appSettings = settings.settings.first()
                if (!appSettings.onboardingDone) {
                    Timber.i("App-open indexing skipped: reason=onboarding")
                    return@launch
                }
                scheduleUpdates(appSettings)
                if (modelFiles.status() != ModelStatus.READY) {
                    Timber.i("App-open indexing skipped: reason=model_missing")
                    return@launch
                }
                if (catalog.accessLevel() == PhotoAccess.NONE) {
                    Timber.i("App-open indexing skipped: reason=no_permission")
                    return@launch
                }
                if (reconciled == ReconcileResult.Unavailable) {
                    Timber.w("App-start reconcile skipped: reason=catalog_unavailable")
                }
                val trigger =
                    when (val decision = coordinator.appOpenDecision()) {
                        is AppOpenDecision.ResumeService -> decision.trigger
                        else -> IndexTrigger.APP_OPEN
                    }
                coordinator.request(trigger)
            }
        }

        private suspend fun reconcile(): ReconcileResult =
            try {
                reconcileIndex().also { result ->
                    when (result) {
                        is ReconcileResult.Changed -> {
                            if (result.indexChanged) {
                                Timber.i(
                                    "App-start reconcile changed the index: removed=%d purged=%s",
                                    result.removed,
                                    result.purged,
                                )
                            }
                        }

                        is ReconcileResult.PruneDeferred -> {
                            Timber.i(
                                "App-start reconcile deferred the prune: wouldRemove=%d reason=rescan_guard",
                                result.wouldRemove,
                            )
                        }

                        ReconcileResult.Unavailable -> {
                            Timber.w("App-start reconcile skipped: reason=catalog_unavailable")
                        }

                        ReconcileResult.NoChange -> {
                            Unit
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Timber.w(t, "App-start reconcile failed")
                ReconcileResult.Unavailable
            }

        /**
         * Starts the pending first index as soon as the download installs the model (patch 8.1).
         * Onboarding records the request in the persisted bulk flag, so after a process restart
         * the ordinary app-open decision above resumes it instead; this covers the case where the
         * download finishes while the app is running. A model download that was not requested by
         * onboarding leaves no flag and starts nothing.
         */
        private fun observeModelDownloads() {
            if (observingDownloads) return
            observingDownloads = true
            scope.launch {
                downloads.workInfo.collect { info ->
                    if (info?.state != WorkInfo.State.SUCCEEDED) return@collect
                    val appSettings = settings.settings.first()
                    val trigger =
                        modelReadyTrigger(
                            onboardingDone = appSettings.onboardingDone,
                            modelReady = modelFiles.status() == ModelStatus.READY,
                            decision = coordinator.appOpenDecision(),
                        ) ?: return@collect
                    Timber.i("Indexing trigger on model ready: trigger=%s", trigger)
                    coordinator.request(trigger)
                }
            }
        }

        @SuppressLint("IdleBatteryChargingConstraints")
        private suspend fun scheduleUpdates(appSettings: AppSettings) {
            try {
                val constraints =
                    Constraints
                        .Builder()
                        .apply {
                            if (appSettings.updatesOnlyWhileCharging) {
                                setRequiresCharging(true)
                                setRequiresDeviceIdle(true)
                            }
                        }.build()
                val request =
                    PeriodicWorkRequestBuilder<UpdateWorker>(UPDATE_INTERVAL_HOURS, TimeUnit.HOURS)
                        .setConstraints(constraints)
                        .build()
                WorkManager
                    .getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            } catch (t: Throwable) {
                Timber.w(t, "Could not schedule the index update worker")
            }
        }

        private companion object {
            const val WORK_NAME = "index-updates"
            const val UPDATE_INTERVAL_HOURS = 6L
        }
    }

/**
 * The trigger a completed model download starts, if any (patch 8.1). It reuses the app-open
 * decision: a first index that onboarding requested but never started is the persisted
 * `bulk_index_in_progress` flag with a trigger, and [AppOpenDecision.ResumeService] names it. An
 * active run keeps the slot; nothing pending means nothing to start.
 */
internal fun modelReadyTrigger(
    onboardingDone: Boolean,
    modelReady: Boolean,
    decision: AppOpenDecision,
): IndexTrigger? =
    if (onboardingDone && modelReady) {
        (decision as? AppOpenDecision.ResumeService)?.trigger
    } else {
        null
    }
