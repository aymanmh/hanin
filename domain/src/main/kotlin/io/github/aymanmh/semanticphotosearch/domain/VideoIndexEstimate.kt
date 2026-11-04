/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/**
 * The onboarding and Settings estimate for indexing videos (`spec.md` §4.2, §4.7).
 *
 * A work unit is estimated at the S22 GPU average of 0.9 s per unit (`spec.md` §6.5), and the
 * estimate is a range up to twice that, like the run ETA's early phase. The helper is pure so it
 * can be tested with [EtaEstimator]; the UI formats the range with the shared duration strings.
 */
object VideoIndexEstimate {
    const val MS_PER_UNIT = 900L
    const val RANGE_FACTOR = 2L

    /** Eligible videos' work units × 0.9 s, as a range up to 2x. */
    fun range(videos: List<MediaItem>): Eta.Range = rangeOfUnits(videos.sumOf { WorkUnits.of(it) })

    /** [units] × 0.9 s, as a range up to 2x. */
    fun rangeOfUnits(units: Int): Eta.Range {
        val minMs = units.coerceAtLeast(0) * MS_PER_UNIT
        return Eta.Range(minMs = minMs, maxMs = minMs * RANGE_FACTOR)
    }
}
