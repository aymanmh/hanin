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
import io.github.aymanmh.semanticphotosearch.app.AppForegroundState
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
        private val appForeground: AppForegroundState,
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

            // pending == 0 still requests the run: a deletion-only diff must apply removals and
            // advance the large-drop confirmation.
            val ranLocally =
                runUpdate(
                    pending = pending,
                    requestPeriodic = { coordinator.request(IndexTrigger.PERIODIC) },
                    showForeground = { setForeground(foregroundInfo()) },
                    runPeriodic = { coordinator.requestAndAwait(IndexTrigger.PERIODIC) },
                )
            if (ranLocally) {
                IndexingNotifications.notifyFailureIfNeeded(
                    context = applicationContext,
                    phase = coordinator.progress.value?.phase,
                    abort = coordinator.progress.value?.abort,
                    failureVisibleInUi = appForeground.failureVisibleInUi(),
                )
            }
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
    }

internal const val UPDATE_ESCALATION_THRESHOLD = 500
internal const val UPDATE_FOREGROUND_THRESHOLD = 50

/**
 * The pending-count branch of [UpdateWorker]. Pending `0` still runs the update so a plan with
 * only removals is applied and the large-drop confirmation advances. Returns true when the run
 * happened locally (false when it was escalated to the service).
 */
internal suspend fun runUpdate(
    pending: Int,
    requestPeriodic: suspend () -> Unit,
    showForeground: suspend () -> Unit,
    runPeriodic: suspend () -> Boolean,
): Boolean {
    if (pending > UPDATE_ESCALATION_THRESHOLD) {
        requestPeriodic()
        return false
    }
    if (pending > UPDATE_FOREGROUND_THRESHOLD) {
        showForeground()
    }
    runPeriodic()
    return true
}
