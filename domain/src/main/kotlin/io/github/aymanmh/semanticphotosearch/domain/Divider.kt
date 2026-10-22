/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

object Divider {
    /** Index of the first semantic result below max(floor, best - gap). Result 0 is never below. */
    fun index(
        scores: FloatArray,
        config: ScoringConfig,
    ): Int? {
        if (scores.size <= 1) return null

        val divider = maxOf(config.floor, scores[0] - config.gap)
        for (index in 1 until scores.size) {
            if (scores[index] < divider) return index
        }
        return null
    }
}
