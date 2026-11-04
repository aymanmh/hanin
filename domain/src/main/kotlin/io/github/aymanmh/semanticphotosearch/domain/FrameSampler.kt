/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** Which frames of a video are sampled (rev. 4.0). */
object FrameSampler {
    const val INTERVAL_MS = 5_000L
    const val MAX_FRAMES = 30

    /** n = clamp(ceil(durationMs / INTERVAL_MS), 1, MAX_FRAMES). 0 for durationMs <= 0. */
    fun frameCount(durationMs: Long): Int {
        if (durationMs <= 0) return 0
        val byInterval = (durationMs + INTERVAL_MS - 1) / INTERVAL_MS
        return byInterval.coerceIn(1, MAX_FRAMES.toLong()).toInt()
    }

    /** t_i = (i + 0.5) * durationMs / n, rounded down to whole ms; ascending; empty for durationMs <= 0. */
    fun times(durationMs: Long): List<Long> {
        val n = frameCount(durationMs)
        if (n == 0) return emptyList()
        return List(n) { index ->
            // (2i + 1) * duration / (2n) is the integer floor of the contract's formula.
            ((2L * index + 1) * durationMs) / (2L * n)
        }
    }
}
