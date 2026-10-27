/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import kotlinx.coroutines.flow.StateFlow

/** The trigger and pending scope a background charging wait will re-enter with. */
data class BackgroundWait(
    val trigger: IndexTrigger,
    val pendingCount: Int,
)

enum class BackgroundWorkState { NONE, WAITING, RUNNING }

/** REINDEX > FIRST_INDEX > update; equal ranks keep the larger pending count. */
fun mergeBackgroundWait(
    existing: BackgroundWait,
    incoming: BackgroundWait,
): BackgroundWait {
    fun rank(trigger: IndexTrigger): Int =
        when (trigger) {
            IndexTrigger.REINDEX -> 3
            IndexTrigger.FIRST_INDEX -> 2
            IndexTrigger.APP_OPEN, IndexTrigger.PERIODIC, IndexTrigger.RETRY_SKIPPED -> 1
        }
    val trigger =
        if (rank(incoming.trigger) > rank(existing.trigger)) incoming.trigger else existing.trigger
    return BackgroundWait(trigger, maxOf(existing.pendingCount, incoming.pendingCount))
}

/**
 * Carries a charging wait when there is no visible UI (slice 9.3). The implementation is a unique
 * charging-constrained one-shot work; [pending] is non-null only while that work is enqueued or
 * blocked, never while it is running.
 */
interface BackgroundIndexWait {
    val pending: StateFlow<BackgroundWait?>
    val state: StateFlow<BackgroundWorkState>

    fun schedule(
        trigger: IndexTrigger,
        pendingCount: Int,
    )

    fun cancel()

    /** Appends a continuation of the current worker run; same unique name/constraint. */
    fun continueAfterCurrent(
        trigger: IndexTrigger,
        pendingCount: Int,
    )
}
