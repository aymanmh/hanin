/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseRulesTest {
    @Test
    fun thermalPausesAtCriticalAndResumesOnlyAtModerate() {
        val rule = PauseRule()
        val critical = PauseSignals(thermalStatus = PauseSignals.THERMAL_STATUS_CRITICAL)
        val severe = PauseSignals(thermalStatus = PauseSignals.THERMAL_STATUS_SEVERE)
        val moderate = PauseSignals(thermalStatus = PauseSignals.THERMAL_STATUS_MODERATE)

        assertEquals(setOf(PauseReason.THERMAL), rule.evaluate(critical))
        assertEquals(setOf(PauseReason.THERMAL), rule.evaluate(severe))
        assertTrue(rule.evaluate(moderate).isEmpty())
    }

    @Test
    fun lowBatteryPausesBelowFifteenAndResumesAtTwentyOrWhenCharging() {
        val rule = PauseRule()

        assertEquals(setOf(PauseReason.LOW_BATTERY), rule.evaluate(PauseSignals(batteryPercent = 14)))
        assertEquals(setOf(PauseReason.LOW_BATTERY), rule.evaluate(PauseSignals(batteryPercent = 19)))
        assertTrue(rule.evaluate(PauseSignals(batteryPercent = 20)).isEmpty())
        assertTrue(rule.evaluate(PauseSignals(batteryPercent = 10, charging = true)).isEmpty())

        val chargingRule = PauseRule()
        assertEquals(setOf(PauseReason.LOW_BATTERY), chargingRule.evaluate(PauseSignals(batteryPercent = 14)))
        assertTrue(chargingRule.evaluate(PauseSignals(batteryPercent = 14, charging = true)).isEmpty())
    }

    @Test
    fun batterySaverPausesAndClearsWithTheMode() {
        val rule = PauseRule()

        assertEquals(setOf(PauseReason.BATTERY_SAVER), rule.evaluate(PauseSignals(batterySaver = true)))
        assertTrue(rule.evaluate(PauseSignals(batterySaver = false)).isEmpty())
    }

    @Test
    fun allActiveReasonsAreReportedAndDisplayFollowsPriority() {
        val rule = PauseRule()
        val reasons =
            rule.evaluate(
                PauseSignals(
                    thermalStatus = PauseSignals.THERMAL_STATUS_CRITICAL,
                    batteryPercent = 10,
                    batterySaver = true,
                    userPaused = true,
                ),
            )

        assertEquals(
            setOf(
                PauseReason.USER,
                PauseReason.LOW_BATTERY,
                PauseReason.BATTERY_SAVER,
                PauseReason.THERMAL,
            ),
            reasons,
        )
        assertEquals(PauseReason.USER, mostImportantPause(reasons))
        assertEquals(
            PauseReason.LOW_BATTERY,
            mostImportantPause(reasons - PauseReason.USER),
        )
        assertEquals(
            PauseReason.BATTERY_SAVER,
            mostImportantPause(reasons - PauseReason.USER - PauseReason.LOW_BATTERY),
        )
        assertEquals(
            PauseReason.THERMAL,
            mostImportantPause(reasons - PauseReason.USER - PauseReason.LOW_BATTERY - PauseReason.BATTERY_SAVER),
        )
    }
}
