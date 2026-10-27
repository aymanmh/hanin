/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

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
 * Slice 9.1: "queued" means a second job will actually add work after the active run. A deferred
 * service trigger always starts a full service run. A deferred update is only worth showing when
 * the active run's last diff used a different access level or a different eligible set (the repro:
 * a run that already picked up full access plus the new exclusions must not claim "full library
 * queued"). The flag itself stays in the coordinator; this is the display decision.
 */
internal fun queuedRunVisible(
    active: Boolean,
    queued: IndexTrigger?,
    activeAccess: PhotoAccess?,
    currentAccess: PhotoAccess,
    activeEligible: Int,
    currentEligible: Int,
): Boolean {
    if (!active || queued == null) return false
    if (queued == IndexTrigger.FIRST_INDEX || queued == IndexTrigger.REINDEX) return true
    return activeAccess != currentAccess || activeEligible != currentEligible
}
