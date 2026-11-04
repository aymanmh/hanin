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
            // Work units drive progress and ETA; the banner's pending label counts items. The
            // per-kind counters are exact item counts, so use them when a run has a plan.
            if (progress.photosTotal + progress.videosTotal > 0) {
                (
                    (progress.photosTotal - progress.photosDone) +
                        (progress.videosTotal - progress.videosDone)
                ).coerceAtLeast(0)
            } else {
                (progress.total - progress.done).coerceAtLeast(0)
            }
        } else {
            (eligible - indexed - skipped).coerceAtLeast(0)
        }
}

/** The queued line decision (slice 9.4): shown only while a second run really adds work. */
internal data class QueuedLine(
    val visible: Boolean,
    val fullLibrary: Boolean,
)

/**
 * Complete queued-line table (`runtime-behaviour.md` §1): idle and waiting never show it; a
 * running context run shows it only when the deferred run's scope differs; a REINDEX always does
 * work. FULL + FIRST_INDEX/REINDEX is the only "Full library" wording.
 */
internal fun queuedRunLine(
    active: Boolean,
    waiting: Boolean,
    access: PhotoAccess,
    queued: IndexTrigger?,
    activeAccess: PhotoAccess?,
    activeEligible: Int?,
    currentEligible: Int,
): QueuedLine {
    if (waiting || !active || queued == null || access == PhotoAccess.NONE) {
        return QueuedLine(visible = false, fullLibrary = false)
    }
    val scopeDiffers =
        activeAccess != null &&
            activeEligible != null &&
            (activeAccess != access || activeEligible != currentEligible)
    val full = access == PhotoAccess.FULL
    return when (queued) {
        IndexTrigger.REINDEX -> {
            QueuedLine(visible = true, fullLibrary = full)
        }

        IndexTrigger.FIRST_INDEX -> {
            QueuedLine(visible = scopeDiffers, fullLibrary = full)
        }

        IndexTrigger.APP_OPEN, IndexTrigger.PERIODIC, IndexTrigger.RETRY_SKIPPED -> {
            QueuedLine(visible = scopeDiffers, fullLibrary = false)
        }
    }
}
