/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseConditionsTest {
    @Test
    fun uPause5SignalStateSeedsStartValuesAndAppliesSaverUpdatesWithoutService() =
        runTest {
            val state = PauseSignalState(FakeIndexRunStore())
            val conditions = PauseConditionsImpl(FakePauseSignalSource(state.signals))

            state.seed(
                PauseSignals(
                    thermalStatus = PauseSignals.THERMAL_STATUS_CRITICAL,
                    batteryPercent = 12,
                    charging = false,
                    batterySaver = true,
                ),
            )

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
            assertEquals(setOf(PauseReason.BATTERY_SAVER), conditions.active.first())

            state.setBatterySaver(false)
            assertTrue(conditions.active.first().isEmpty())
        }

    private class FakePauseSignalSource(
        override val signals: Flow<PauseSignals>,
    ) : PauseSignalSource {
        override fun start() = Unit
    }
}
