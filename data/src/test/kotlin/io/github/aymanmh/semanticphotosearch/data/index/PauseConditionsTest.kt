/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PauseConditionsTest {
    @Test
    fun uPause5SignalStateSeedsStartValuesAndAppliesSaverUpdatesWithoutService() =
        runTest {
            val state = PauseSignalState(FakeIndexRunStore())
            val source = FakePauseSignalSource(state)
            val conditions = PauseConditionsImpl(source, backgroundScope)

            state.seed(
                PauseSignals(
                    thermalStatus = PauseSignals.THERMAL_STATUS_CRITICAL,
                    batteryPercent = 12,
                    charging = false,
                    batterySaver = true,
                ),
            )
            runCurrent()

            val seeded = state.signals.first()
            assertEquals(12, seeded.batteryPercent)
            assertFalse(seeded.charging)
            assertEquals(PauseSignals.THERMAL_STATUS_CRITICAL, seeded.thermalStatus)
            assertEquals(
                setOf(PauseReason.LOW_BATTERY, PauseReason.BATTERY_SAVER, PauseReason.THERMAL),
                conditions.active.first(),
            )

            // Clear the other conditions; the source is not started and there is no service.
            state.setBattery(50, charging = true)
            state.setThermal(PauseSignals.THERMAL_STATUS_NONE)
            runCurrent()
            assertEquals(setOf(PauseReason.BATTERY_SAVER), conditions.active.first())

            state.setBatterySaver(false)
            runCurrent()
            assertTrue(conditions.active.first().isEmpty())
        }

    @Test
    fun uPause6HysteresisHoldsAcrossSeparateCollectorsAndFirstCalls() =
        runTest {
            val state = PauseSignalState(FakeIndexRunStore())
            val source = FakePauseSignalSource(state)
            val conditions = PauseConditionsImpl(source, backgroundScope)

            state.setThermal(PauseSignals.THERMAL_STATUS_CRITICAL)
            runCurrent()
            assertEquals(setOf(PauseReason.THERMAL), conditions.active.first())

            state.setThermal(PauseSignals.THERMAL_STATUS_SEVERE)
            runCurrent()
            assertEquals(setOf(PauseReason.THERMAL), conditions.active.first())

            state.setThermal(PauseSignals.THERMAL_STATUS_MODERATE)
            runCurrent()
            assertTrue(conditions.active.first().isEmpty())

            state.setBattery(14, charging = false)
            runCurrent()
            assertEquals(setOf(PauseReason.LOW_BATTERY), conditions.active.first())

            state.setBattery(17, charging = false)
            runCurrent()
            assertEquals(setOf(PauseReason.LOW_BATTERY), conditions.active.first())

            state.setBattery(20, charging = false)
            runCurrent()
            assertTrue(conditions.active.first().isEmpty())

            state.setBattery(14, charging = false)
            runCurrent()
            assertEquals(setOf(PauseReason.LOW_BATTERY), conditions.active.first())

            state.setCharging(true)
            runCurrent()
            assertTrue(conditions.active.first().isEmpty())
        }

    private class FakePauseSignalSource(
        private val state: PauseSignalState,
    ) : PauseSignalSource {
        override val signals: Flow<PauseSignals> get() = state.signals

        override val current: PauseSignals get() = state.current

        override fun start() = Unit
    }
}
