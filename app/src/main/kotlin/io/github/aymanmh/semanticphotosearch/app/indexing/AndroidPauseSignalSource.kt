/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.index.PauseSignalSource
import io.github.aymanmh.semanticphotosearch.data.index.PauseSignalState
import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Battery, charging, Battery Saver, thermal and user-pause signals for `PauseConditions`.
 *
 * The source is process-wide: `PhotoSearchApp.onCreate` calls [start] once, which registers the
 * receivers and the thermal listener and seeds the current values. Nothing unregisters them, so an
 * app-open run without an `IndexingService` still sees later broadcasts (the Battery Saver bug).
 * No manifest receivers. The Android-free seed/update logic lives in [PauseSignalState].
 */
@Singleton
class AndroidPauseSignalSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val state: PauseSignalState,
    ) : PauseSignalSource {
        private val powerManager: PowerManager? = context.getSystemService(PowerManager::class.java)

        override val signals: Flow<PauseSignals> = state.signals

        override val current: PauseSignals get() = state.current

        private var receiver: BroadcastReceiver? = null
        private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null
        private var started: Boolean = false

        override fun start() {
            if (started) return
            started = true

            val filter =
                IntentFilter().apply {
                    addAction(Intent.ACTION_BATTERY_CHANGED)
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                }
            val newReceiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        refresh(intent)
                    }
                }
            receiver = newReceiver
            // registration returns the sticky ACTION_BATTERY_CHANGED, the initial level/plugged state.
            val stickyBattery =
                ContextCompat.registerReceiver(
                    context,
                    newReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            state.seed(seed(stickyBattery))

            val listener =
                PowerManager.OnThermalStatusChangedListener { status ->
                    state.setThermal(status)
                }
            thermalListener = listener
            powerManager?.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
        }

        private fun refresh(intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    state.setBattery(batteryPercent(intent), isCharging(intent))
                }

                Intent.ACTION_POWER_CONNECTED -> {
                    state.setCharging(true)
                }

                Intent.ACTION_POWER_DISCONNECTED -> {
                    state.setCharging(false)
                }

                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    state.setBatterySaver(powerManager?.isPowerSaveMode ?: false)
                }
            }
        }

        private fun seed(battery: Intent?): PauseSignals =
            PauseSignals(
                thermalStatus = powerManager?.currentThermalStatus ?: PauseSignals.THERMAL_STATUS_NONE,
                batteryPercent = batteryPercent(battery),
                charging = isCharging(battery),
                batterySaver = powerManager?.isPowerSaveMode ?: false,
            )

        private fun batteryPercent(intent: Intent?): Int {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            return if (level >= 0 && scale > 0) level * 100 / scale else 100
        }

        private fun isCharging(intent: Intent?): Boolean = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }
