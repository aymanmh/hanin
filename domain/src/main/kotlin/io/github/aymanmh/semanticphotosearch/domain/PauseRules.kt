/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** Raw signals that can pause a run. Supplied by the caller; no Android types here. */
data class PauseSignals(
    /** PowerManager thermal status: 0 none, 1 moderate, 2 severe, 3 critical. */
    val thermalStatus: Int = THERMAL_STATUS_NONE,
    val batteryPercent: Int = 100,
    val charging: Boolean = false,
    val batterySaver: Boolean = false,
    val userPaused: Boolean = false,
) {
    companion object {
        const val THERMAL_STATUS_NONE = 0
        const val THERMAL_STATUS_MODERATE = 1
        const val THERMAL_STATUS_SEVERE = 2
        const val THERMAL_STATUS_CRITICAL = 3
    }
}

/**
 * Turns [PauseSignals] into active [PauseReason]s, applying the hysteresis from
 * `runtime-behaviour.md` §3:
 * - thermal pauses at CRITICAL and resumes only at MODERATE or lower;
 * - low battery pauses below 15% when not charging and resumes at 20% or when charging.
 */
class PauseRule {
    private var thermalLatched: Boolean = false
    private var lowBatteryLatched: Boolean = false

    fun evaluate(signals: PauseSignals): Set<PauseReason> {
        thermalLatched =
            if (thermalLatched) {
                signals.thermalStatus > PauseSignals.THERMAL_STATUS_MODERATE
            } else {
                signals.thermalStatus >= PauseSignals.THERMAL_STATUS_CRITICAL
            }

        lowBatteryLatched =
            if (lowBatteryLatched) {
                !signals.charging && signals.batteryPercent < LOW_BATTERY_RESUME_PERCENT
            } else {
                !signals.charging && signals.batteryPercent < LOW_BATTERY_PAUSE_PERCENT
            }

        return buildSet {
            if (signals.userPaused) add(PauseReason.USER)
            if (lowBatteryLatched) add(PauseReason.LOW_BATTERY)
            if (signals.batterySaver) add(PauseReason.BATTERY_SAVER)
            if (thermalLatched) add(PauseReason.THERMAL)
        }
    }

    private companion object {
        const val LOW_BATTERY_PAUSE_PERCENT = 15
        const val LOW_BATTERY_RESUME_PERCENT = 20
    }
}

/** Display order; the first active reason is the one the UI and notification show. */
val PAUSE_PRIORITY: List<PauseReason> =
    listOf(
        PauseReason.USER,
        PauseReason.LOW_BATTERY,
        PauseReason.BATTERY_SAVER,
        PauseReason.THERMAL,
    )

fun mostImportantPause(reasons: Set<PauseReason>): PauseReason? = PAUSE_PRIORITY.firstOrNull { it in reasons }
