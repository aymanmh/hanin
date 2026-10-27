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
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the periodic `UpdateWorker` constraints. The startup path schedules with `KEEP`; Settings
 * re-enqueues with `UPDATE` when "updates only while charging" changes.
 */
@Singleton
class UpdateScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        @SuppressLint("IdleBatteryChargingConstraints")
        fun schedule(
            previousCharging: Boolean?,
            updatesOnlyWhileCharging: Boolean,
        ) {
            try {
                val schedule = updateSchedule(previousCharging, updatesOnlyWhileCharging)
                val constraints =
                    Constraints
                        .Builder()
                        .apply {
                            if (schedule.requiresCharging) {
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
                    .enqueueUniquePeriodicWork(WORK_NAME, schedule.policy.toWorkPolicy(), request)
            } catch (t: Throwable) {
                Timber.w(t, "Could not schedule the index update worker")
            }
        }

        private fun UpdateWorkPolicy.toWorkPolicy(): ExistingPeriodicWorkPolicy =
            when (this) {
                UpdateWorkPolicy.KEEP -> ExistingPeriodicWorkPolicy.KEEP
                UpdateWorkPolicy.UPDATE -> ExistingPeriodicWorkPolicy.UPDATE
            }

        private companion object {
            const val WORK_NAME = "index-updates"
            const val UPDATE_INTERVAL_HOURS = 6L
        }
    }
