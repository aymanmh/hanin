/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/**
 * The cost unit for pendingCount, escalation (> 50, > 500), the charging gate (> 100), the
 * background-wait merge, progress and the ETA. Labels the user reads count items, never units.
 */
object WorkUnits {
    /** 1 for a photo, FrameSampler.frameCount(durationMs) for a video (at least 1). */
    fun of(item: MediaItem): Int =
        when (item.kind) {
            MediaKind.PHOTO -> 1
            MediaKind.VIDEO -> FrameSampler.frameCount(item.durationMs).coerceAtLeast(1)
        }
}
