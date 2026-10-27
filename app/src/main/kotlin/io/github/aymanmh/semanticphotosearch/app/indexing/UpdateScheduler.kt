/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the periodic `UpdateWorker` schedule. Charging is no longer a WorkManager constraint: the
 * worker always runs at its interval and `IndexingCoordinator` applies the one charging policy to
 * every trigger (slice 9.2), so small updates run immediately while large ones wait for the charger.
 */
@Singleton
class UpdateScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun schedule() {
            try {
                val request =
                    PeriodicWorkRequestBuilder<UpdateWorker>(UPDATE_INTERVAL_HOURS, TimeUnit.HOURS)
                        .build()
                WorkManager
                    .getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            } catch (t: Throwable) {
                Timber.w(t, "Could not schedule the index update worker")
            }
        }

        private companion object {
            const val WORK_NAME = "index-updates"
            const val UPDATE_INTERVAL_HOURS = 6L
        }
    }
