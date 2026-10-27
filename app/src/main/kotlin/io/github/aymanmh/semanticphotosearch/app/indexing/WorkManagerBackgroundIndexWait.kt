/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.index.BackgroundIndexWait
import io.github.aymanmh.semanticphotosearch.data.index.BackgroundWait
import io.github.aymanmh.semanticphotosearch.data.index.BackgroundWorkState
import io.github.aymanmh.semanticphotosearch.data.index.mergeBackgroundWait
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

internal object IndexWhenChargingWork {
    const val NAME = "index_when_charging"
    const val KEY_TRIGGER = "trigger"
    const val KEY_PENDING = "pending"
    const val TAG_TRIGGER = "sps_wait_trigger:"
    const val TAG_PENDING = "sps_wait_pending:"
}

/**
 * WorkManager implementation of the background charging wait (slice 9.3). The one-shot carries the
 * trigger and pending count; [pending] is exposed only while it is enqueued or blocked, so the
 * banner never says "preparing" for a work item that is already running.
 */
@Singleton
class WorkManagerBackgroundIndexWait
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : BackgroundIndexWait {
        private val workManager = WorkManager.getInstance(context)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val mutablePending = MutableStateFlow<BackgroundWait?>(null)
        override val pending: StateFlow<BackgroundWait?> = mutablePending.asStateFlow()
        private val mutableState = MutableStateFlow(BackgroundWorkState.NONE)
        override val state: StateFlow<BackgroundWorkState> = mutableState.asStateFlow()

        init {
            scope.launch {
                workManager.getWorkInfosForUniqueWorkFlow(IndexWhenChargingWork.NAME).collect { infos ->
                    val info =
                        infos.firstOrNull {
                            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED
                        }
                    mutableState.value =
                        when {
                            infos.any { it.state == WorkInfo.State.RUNNING } -> BackgroundWorkState.RUNNING
                            info != null -> BackgroundWorkState.WAITING
                            else -> BackgroundWorkState.NONE
                        }
                    mutablePending.value =
                        if (info != null) {
                            BackgroundWait(
                                trigger =
                                    info.tags
                                        .firstOrNull { it.startsWith(IndexWhenChargingWork.TAG_TRIGGER) }
                                        ?.removePrefix(IndexWhenChargingWork.TAG_TRIGGER)
                                        ?.let { name -> runCatching { IndexTrigger.valueOf(name) }.getOrNull() }
                                        ?: IndexTrigger.APP_OPEN,
                                pendingCount =
                                    info.tags
                                        .firstOrNull { it.startsWith(IndexWhenChargingWork.TAG_PENDING) }
                                        ?.removePrefix(IndexWhenChargingWork.TAG_PENDING)
                                        ?.toIntOrNull()
                                        ?: 0,
                            )
                        } else {
                            null
                        }
                }
            }
        }

        override fun schedule(
            trigger: IndexTrigger,
            pendingCount: Int,
        ) {
            try {
                val incoming = BackgroundWait(trigger, pendingCount)
                when (state.value) {
                    BackgroundWorkState.RUNNING -> {
                        // Never cancel a running run/continuation; append the new scope after it.
                        continueAfterCurrent(trigger, pendingCount)
                    }

                    BackgroundWorkState.WAITING -> {
                        val merged = pending.value?.let { mergeBackgroundWait(it, incoming) } ?: incoming
                        workManager.enqueueUniqueWork(
                            IndexWhenChargingWork.NAME,
                            ExistingWorkPolicy.REPLACE,
                            request(merged.trigger, merged.pendingCount),
                        )
                        Timber.i(
                            "Indexing charging work merged: trigger=%s pending=%d",
                            merged.trigger,
                            merged.pendingCount,
                        )
                    }

                    BackgroundWorkState.NONE -> {
                        workManager.enqueueUniqueWork(
                            IndexWhenChargingWork.NAME,
                            ExistingWorkPolicy.REPLACE,
                            request(trigger, pendingCount),
                        )
                        Timber.i("Indexing charging work scheduled: trigger=%s pending=%d", trigger, pendingCount)
                    }
                }
            } catch (t: Throwable) {
                Timber.w(t, "Could not schedule the charging work")
            }
        }

        private fun request(
            trigger: IndexTrigger,
            pendingCount: Int,
        ): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<IndexWhenChargingWorker>()
                .setConstraints(
                    Constraints
                        .Builder()
                        .setRequiresCharging(true)
                        .build(),
                ).setInputData(
                    workDataOf(
                        IndexWhenChargingWork.KEY_TRIGGER to trigger.name,
                        IndexWhenChargingWork.KEY_PENDING to pendingCount,
                    ),
                ).addTag(IndexWhenChargingWork.TAG_TRIGGER + trigger.name)
                .addTag(IndexWhenChargingWork.TAG_PENDING + pendingCount)
                .build()

        override fun continueAfterCurrent(
            trigger: IndexTrigger,
            pendingCount: Int,
        ) {
            try {
                val request = request(trigger, pendingCount)
                workManager.enqueueUniqueWork(
                    IndexWhenChargingWork.NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request,
                )
                Timber.i("Indexing charging work continued: trigger=%s pending=%d", trigger, pendingCount)
            } catch (t: Throwable) {
                Timber.w(t, "Could not continue the charging work")
            }
        }

        override fun cancel() {
            try {
                workManager.cancelUniqueWork(IndexWhenChargingWork.NAME)
                Timber.i("Indexing charging work cancelled")
            } catch (t: Throwable) {
                Timber.w(t, "Could not cancel the charging work")
            }
        }
    }
