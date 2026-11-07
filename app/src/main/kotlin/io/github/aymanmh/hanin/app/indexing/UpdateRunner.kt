/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.app.indexing

internal const val UPDATE_ESCALATION_THRESHOLD = 500
internal const val UPDATE_FOREGROUND_THRESHOLD = 50

/**
 * The pending-count branch of the periodic update worker. Pending `0` still runs the update so a
 * plan with only removals is applied and the large-drop confirmation advances. Returns true when
 * the run happened locally (false when it was escalated to the service).
 */
internal suspend fun runUpdate(
    pending: Int,
    requestPeriodic: suspend () -> Unit,
    showForeground: suspend () -> Unit,
    runPeriodic: suspend () -> Boolean,
): Boolean {
    if (pending > UPDATE_ESCALATION_THRESHOLD) {
        requestPeriodic()
        return false
    }
    if (pending > UPDATE_FOREGROUND_THRESHOLD) {
        showForeground()
    }
    return runPeriodic()
}
