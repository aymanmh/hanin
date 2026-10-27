/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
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
            coordinator.requestAndAwait(trigger, fromBackgroundWait = true)
            return Result.success()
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
