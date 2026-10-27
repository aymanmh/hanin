/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/**
 * Boundary between a small update and a large batch for the charging policy. At or below this
 * count an update runs immediately; above it the run waits for the charger.
 */
const val CHARGING_THRESHOLD = 100

enum class ChargingDecision {
    RUN_NOW,
    WAIT_FOR_CHARGER,
}

/** Where a waiting run is carried (slice 9.3): visible app, or a charging-constrained one-shot. */
enum class ChargingWaitMode {
    IN_APP,
    BACKGROUND,
}

/** The hand-off decision is only about visibility; the policy above still decides whether to wait. */
fun chargingWaitMode(inForeground: Boolean): ChargingWaitMode = if (inForeground) ChargingWaitMode.IN_APP else ChargingWaitMode.BACKGROUND

/**
 * The one charging policy for every indexing start (slice 9.2). Pure: the coordinator supplies the
 * trigger, its pending count, the setting and the current charging state.
 *
 * - Setting off → run now, exactly as before.
 * - "Index now" is a one-shot override for the waiting run only.
 * - FIRST_INDEX and REINDEX wait for charging when the setting is on.
 * - Incremental updates wait only above [CHARGING_THRESHOLD].
 */
fun chargingDecision(
    trigger: IndexTrigger,
    pendingCount: Int,
    updatesOnlyWhileCharging: Boolean,
    charging: Boolean,
    indexNow: Boolean = false,
): ChargingDecision {
    if (!updatesOnlyWhileCharging || charging || indexNow) return ChargingDecision.RUN_NOW
    return when (trigger) {
        IndexTrigger.FIRST_INDEX, IndexTrigger.REINDEX -> {
            ChargingDecision.WAIT_FOR_CHARGER
        }

        IndexTrigger.APP_OPEN, IndexTrigger.PERIODIC, IndexTrigger.RETRY_SKIPPED -> {
            if (pendingCount > CHARGING_THRESHOLD) {
                ChargingDecision.WAIT_FOR_CHARGER
            } else {
                ChargingDecision.RUN_NOW
            }
        }
    }
}
