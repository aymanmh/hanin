/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

data class SearchFilters(
    val dateRange: DateRange? = null,
    val bucketIds: Set<Long> = emptySet(), // empty = all folders
    val kinds: Set<MediaKind> = emptySet(), // empty = all
)

data class DateRange(
    val fromMs: Long,
    val toMsExclusive: Long,
)

sealed interface SearchInput {
    data class Text(
        val query: String,
    ) : SearchInput

    /** [frameMs] null for a photo, or for a video opened from a name match (then its first stored frame is used). */
    data class Similar(
        val source: MediaId,
        val frameMs: Long? = null,
    ) : SearchInput
}

data class SearchResult(
    val nameMatches: List<NameMatch>, // max 20, newest first, filtered
    val semantic: List<ScoredItem>, // max 100, best first, name matches removed
    val dividerIndex: Int?, // first index in [semantic] below the divider; null = none
    val yearSuggestion: YearSuggestion?,
    val indexedFraction: Float, // drives the "X% indexed" notice; items
)

data class ScoredItem(
    val id: MediaId,
    val kind: MediaKind,
    val score: Float, // a video's best frame
    val frameMs: Long?, // that frame's time; null for photos
)

data class NameMatch(
    val id: MediaId,
    val kind: MediaKind,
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
