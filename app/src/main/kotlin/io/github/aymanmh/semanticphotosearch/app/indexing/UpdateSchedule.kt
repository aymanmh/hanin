/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

/** What the periodic update worker should be enqueued with (U-WORK). */
internal enum class UpdateWorkPolicy {
    KEEP,
    UPDATE,
}

internal data class UpdateSchedule(
    val requiresCharging: Boolean,
    val requiresDeviceIdle: Boolean,
    val policy: UpdateWorkPolicy,
)

/**
 * The pure decision behind the periodic `UpdateWorker` constraints (`spec.md` §4.7):
 * "updates only while charging" adds both the charging and the idle requirement. The policy is
 * `UPDATE` only when the user actually changed the setting, so an unchanged setting keeps the
 * existing work (`slices/09-settings-release.md`).
 */
internal fun updateSchedule(
    previousCharging: Boolean?,
    nextCharging: Boolean,
): UpdateSchedule =
    UpdateSchedule(
        requiresCharging = nextCharging,
        requiresDeviceIdle = nextCharging,
        policy =
            if (previousCharging != null && previousCharging != nextCharging) {
                UpdateWorkPolicy.UPDATE
            } else {
                UpdateWorkPolicy.KEEP
            },
    )
