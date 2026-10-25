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
import io.github.aymanmh.semanticphotosearch.data.index.IndexingRunner
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import timber.log.Timber

/** Periodic update run. Trigger rules and escalation live in [IndexingCoordinator]. */
@HiltWorker
class UpdateWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val coordinator: IndexingCoordinator,
        private val runner: IndexingRunner,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            if (coordinator.state.value.active) {
                Timber.i("Update worker skipped: reason=run_active")
                return Result.success()
            }

            val pending =
                try {
                    runner.pendingCount()
                } catch (_: Exception) {
                    Timber.w("Update worker skipped: reason=pending_count_failed")
                    return Result.success()
                }
            if (pending == 0) {
                Timber.i("Update worker skipped: reason=no_pending_photos")
                return Result.success()
            }

            if (pending > ESCALATION_THRESHOLD) {
                coordinator.request(IndexTrigger.PERIODIC)
                return Result.success()
            }

            if (pending > FOREGROUND_THRESHOLD) {
                setForeground(foregroundInfo())
            }

            coordinator.requestAndAwait(IndexTrigger.PERIODIC)
            Timber.i("Update worker finished: pending=%d", pending)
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

        private companion object {
            const val ESCALATION_THRESHOLD = 500
            const val FOREGROUND_THRESHOLD = 50
        }
    }
