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
import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Battery, charging, Battery Saver and thermal signals for `PauseConditions`. The service calls
 * [start] when a run begins and [stop] in `onDestroy`; no manifest receivers.
 */
@Singleton
class AndroidPauseSignalSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : PauseSignalSource {
        private val powerManager: PowerManager? = context.getSystemService(PowerManager::class.java)
        private val mutableSignals = MutableStateFlow(readSignals())
        override val signals: Flow<PauseSignals> = mutableSignals.asStateFlow()

        private var receiver: BroadcastReceiver? = null
        private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null
        private var started: Boolean = false

        override fun start() {
            if (started) return
            started = true
            mutableSignals.value = readSignals()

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
                        refresh()
                    }
                }
            receiver = newReceiver
            ContextCompat.registerReceiver(
                context,
                newReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )

            val listener =
                PowerManager.OnThermalStatusChangedListener { status ->
                    mutableSignals.update { it.copy(thermalStatus = status) }
                }
            thermalListener = listener
            powerManager?.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
        }

        override fun stop() {
            if (!started) return
            started = false
            receiver?.let { runCatching { context.unregisterReceiver(it) } }
            receiver = null
            thermalListener?.let { runCatching { powerManager?.removeThermalStatusListener(it) } }
            thermalListener = null
        }

        private fun refresh() {
            val current = readSignals()
            mutableSignals.update {
                it.copy(
                    batteryPercent = current.batteryPercent,
                    charging = current.charging,
                    batterySaver = current.batterySaver,
                    thermalStatus = current.thermalStatus,
                )
            }
        }

        private fun readSignals(): PauseSignals {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else 100
            val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            return PauseSignals(
                thermalStatus = powerManager?.currentThermalStatus ?: PauseSignals.THERMAL_STATUS_NONE,
                batteryPercent = percent,
                charging = charging,
                batterySaver = powerManager?.isPowerSaveMode ?: false,
            )
        }
    }
