/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.aymanmh.hanin.app.indexing.IndexWhenChargingWork
import io.github.aymanmh.hanin.app.indexing.IndexingNotifications
import io.github.aymanmh.hanin.app.indexing.UPDATE_FOREGROUND_THRESHOLD
import io.github.aymanmh.hanin.app.indexing.shouldNotifyCompletion
import io.github.aymanmh.hanin.data.index.BackgroundIndexWait
import io.github.aymanmh.hanin.data.index.IndexingCoordinator
import io.github.aymanmh.hanin.data.index.IndexingRunner
import io.github.aymanmh.hanin.domain.IndexTrigger
import io.github.aymanmh.hanin.domain.SearchableCount
import io.github.aymanmh.hanin.domain.SettingsRepository
import io.github.aymanmh.hanin.domain.VectorIndex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Charging-constrained one-shot (slice 9.3). WorkManager starts the process when the charger
 * connects; the coordinator re-evaluates the normal policy and, because the constraint is met,
 * starts the run. Nothing is kept alive while the work is merely waiting.
 */
@HiltWorker
class IndexWhenChargingWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val coordinator: IndexingCoordinator,
        private val runner: IndexingRunner,
        private val backgroundWait: BackgroundIndexWait,
        private val searchableCount: SearchableCount,
        private val vectorIndex: VectorIndex,
        private val settings: SettingsRepository,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val trigger =
                inputData
                    .getString(IndexWhenChargingWork.KEY_TRIGGER)
                    ?.let { name -> runCatching { IndexTrigger.valueOf(name) }.getOrNull() }
                    ?: IndexTrigger.APP_OPEN
            val pending = inputData.getInt(IndexWhenChargingWork.KEY_PENDING, 0)
            if (pending > UPDATE_FOREGROUND_THRESHOLD) {
                try {
                    setForeground(foregroundInfo())
                } catch (t: Throwable) {
                    Timber.w(t, "Charging work could not enter the foreground")
                }
            }
            Timber.i("Indexing charging work fired: trigger=%s pending=%d", trigger, pending)
            val completed =
                withTimeoutOrNull(INDEX_WORK_BUDGET_MS) {
                    coordinator.requestAndAwait(
                        trigger,
                        fromBackgroundWait = true,
                        runInWorker = true,
                    )
                }
            if (completed == null) {
                val remaining =
                    try {
                        runner.pendingCount()
                    } catch (_: Exception) {
                        0
                    }
                Timber.i(
                    "Indexing charging work continuing: trigger=%s remaining=%d",
                    trigger,
                    remaining,
                )
                if (remaining > 0) {
                    backgroundWait.continueAfterCurrent(trigger, remaining)
                }
            } else if (completed) {
                val progress = coordinator.progress.value
                if (shouldNotifyCompletion(trigger, progress?.phase)) {
                    runCatching {
                        val searchable = searchableCount() ?: vectorIndex.count()
                        val indexVideos = settings.settings.first().indexVideos
                        applicationContext
                            .getSystemService(NotificationManager::class.java)
                            ?.notify(
                                IndexingNotifications.DONE_NOTIFICATION_ID,
                                IndexingNotifications.completion(
                                    applicationContext,
                                    searchable = searchable,
                                    newPhotos = progress?.total ?: 0,
                                    indexVideos = indexVideos,
                                ),
                            )
                        applicationContext
                            .getSystemService(NotificationManager::class.java)
                            ?.cancel(IndexingNotifications.PROGRESS_NOTIFICATION_ID)
                    }.onFailure { Timber.w(it, "Charging work could not post the completion notification") }
                }
            }
            return Result.success()
        }

        private companion object {
            /** Below WorkManager's 10-minute execution limit; the checkpoint is one batch. */
            const val INDEX_WORK_BUDGET_MS = 8 * 60 * 1000L
        }

        private fun foregroundInfo(): ForegroundInfo {
            val notification = IndexingNotifications.worker(applicationContext)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ForegroundInfo(
                    IndexingNotifications.WORKER_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                ForegroundInfo(IndexingNotifications.WORKER_NOTIFICATION_ID, notification)
            }
        }
    }
