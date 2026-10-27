/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger

data class BannerCounts(
    val indexed: Int,
    val pending: Int,
    val skipped: Int,
    val excluded: Int,
)

/**
 * Derives the banner's counts (U-UI 6). While a run is active, pending is the remaining work of
 * the latest progress (`total - done`). Otherwise it is `eligible - indexed - skipped`, clamped at
 * zero: vectors on unmounted volumes and pending mass removals can make the raw difference negative.
 */
object BannerCountsRule {
    fun derive(
        active: Boolean,
        progress: IndexProgress?,
        indexed: Int,
        eligible: Int,
        skipped: Int,
        excluded: Int,
    ): BannerCounts =
        BannerCounts(
            indexed = indexed,
            pending = pending(active, progress, indexed, eligible, skipped),
            skipped = skipped,
            excluded = excluded,
        )

    fun pending(
        active: Boolean,
        progress: IndexProgress?,
        indexed: Int,
        eligible: Int,
        skipped: Int,
    ): Int =
        if (active && progress != null) {
            (progress.total - progress.done).coerceAtLeast(0)
        } else {
            (eligible - indexed - skipped).coerceAtLeast(0)
        }
}

/**
 * F: while a run (running or paused) holds the slot and a trigger waits to be replayed, the banner
 * says the run is queued. No scheduling change; the trigger still starts when the run ends.
 */
internal fun queuedRunVisible(
    active: Boolean,
    queued: IndexTrigger?,
): Boolean = active && queued != null
