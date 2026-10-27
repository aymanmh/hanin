/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.domain.ModelDownloadPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enqueues [ModelDownloadWorker] with the network constraint the user's choice implies: `UNMETERED`
 * by default, `CONNECTED` once mobile data is approved (`runtime-behaviour.md` §5.2).
 */
@Singleton
class ModelDownloadScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val prefs: ModelDownloadPrefs,
    ) {
        // Lazy: the scheduler is constructed during Application injection, before WorkManager may
        // be initialized; the flow is first touched by a ViewModel or at app start.
        val workInfo: Flow<WorkInfo?> by lazy {
            ModelDownloadPhases.log("workmanager_init")
            WorkManager
                .getInstance(context)
                .getWorkInfosForUniqueWorkFlow(ModelDownloadWork.UNIQUE_NAME)
                .map { it.firstOrNull() }
        }

        suspend fun enqueue(replace: Boolean = false) {
            val allowed = prefs.mobileDataAllowed.first()
            ModelDownloadPhases.log(
                "enqueue",
                "constraint=${if (allowed) "connected" else "unmetered"} replace=$replace",
            )
            val request =
                OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                    .setConstraints(
                        Constraints
                            .Builder()
                            .setRequiredNetworkType(
                                if (allowed) NetworkType.CONNECTED else NetworkType.UNMETERED,
                            ).build(),
                    ).setInputData(workDataOf(ModelDownloadWork.KEY_REPLACE to replace))
                    // B: a foreground, user-initiated download does not need WorkManager's default
                    // 30 s first backoff; 10 s keeps a network blip from looking like a hang.
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .build()
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    ModelDownloadWork.UNIQUE_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request,
                )
        }

        /**
         * Applies a mobile-data approval to a download that is already waiting for its network
         * (`runtime-behaviour.md` §5.2). The caller stores the preference first; [enqueue] then
         * reads it. The `.part` file stays, so the new attempt resumes with `Range`.
         */
        suspend fun reenqueueIfWaiting() {
            if (!ModelDownloadPolicy.shouldReenqueueOnPreferenceChange(workInfo.first()?.state)) return
            enqueue()
        }

        fun cancel() {
            WorkManager.getInstance(context).cancelUniqueWork(ModelDownloadWork.UNIQUE_NAME)
        }
    }
