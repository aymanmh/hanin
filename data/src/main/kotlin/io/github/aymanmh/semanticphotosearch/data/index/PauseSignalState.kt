/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android-free holder for the process-wide pause signals. `AndroidPauseSignalSource` only wires
 * the broadcasts and the thermal listener into this class, which keeps the seed/update logic
 * testable on the JVM (U-PAUSE 5).
 *
 * The user pause is part of [signals] because it is read from `IndexRunStore.userPaused`; it is
 * not a platform broadcast.
 */
@Singleton
class PauseSignalState
    @Inject
    constructor(
        private val runStore: IndexRunStore,
    ) {
        private val mutableSignals = MutableStateFlow(PauseSignals())

        val signals: Flow<PauseSignals> =
            combine(mutableSignals, runStore.userPaused) { signals, userPaused ->
                signals.copy(userPaused = userPaused)
            }

        val current: PauseSignals get() = mutableSignals.value

        /** Replaces the platform values with the values read when the process registered. */
        fun seed(signals: PauseSignals) {
            mutableSignals.value = signals
        }

        fun setBattery(
            percent: Int,
            charging: Boolean,
        ) {
            mutableSignals.update {
                it.copy(batteryPercent = percent, charging = charging)
            }
        }

        fun setCharging(charging: Boolean) {
            mutableSignals.update { it.copy(charging = charging) }
        }

        fun setBatterySaver(enabled: Boolean) {
            mutableSignals.update { it.copy(batterySaver = enabled) }
        }

        fun setThermal(status: Int) {
            mutableSignals.update { it.copy(thermalStatus = status) }
        }
    }
