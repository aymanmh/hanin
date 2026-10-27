/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

data class SearchFilters(
    val dateRange: DateRange? = null,
    val bucketIds: Set<Long> = emptySet(), // empty = all folders
)

data class DateRange(
    val fromMs: Long,
    val toMsExclusive: Long,
)

sealed interface SearchInput {
    data class Text(
        val query: String,
    ) : SearchInput

    data class Similar(
        val source: MediaId,
    ) : SearchInput
}

data class SearchResult(
    val nameMatches: List<MediaId>, // max 20, newest first, filtered
    val semantic: List<ScoredPhoto>, // max 100, best first, name matches removed
    val dividerIndex: Int?, // first index in [semantic] below the divider; null = none
    val yearSuggestion: YearSuggestion?,
    val indexedFraction: Float, // drives the "X% indexed" notice
)

data class ScoredPhoto(
    val id: MediaId,
    val score: Float,
)

data class YearSuggestion(
    val year: Int,
    val queryWithoutYear: String,
)

data class ScoringConfig(
    val floor: Float, // 0.64
    val gap: Float, // 0.09
    val minScore: Float = 0.60f, // hide text-search semantic results below this; find similar ignores it
    val topK: Int = 100,
    val nameMatchCap: Int = 20,
) {
    companion object {
        val DEFAULT: ScoringConfig = ScoringConfig(floor = 0.64f, gap = 0.09f, minScore = 0.60f)
    }
}

/** Thresholds per index key; a missing key falls back to [ScoringConfig.DEFAULT] with a logged warning. */
interface ScoringConfigProvider {
    fun forIndex(indexKey: String): ScoringConfig
}
