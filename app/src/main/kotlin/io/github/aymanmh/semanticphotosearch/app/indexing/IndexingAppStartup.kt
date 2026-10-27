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
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.index.AppOpenDecision
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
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
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun onAppStart() {
            scope.launch {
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
                val trigger =
                    when (val decision = coordinator.appOpenDecision()) {
                        is AppOpenDecision.ResumeService -> decision.trigger
                        else -> IndexTrigger.APP_OPEN
                    }
                coordinator.request(trigger)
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
