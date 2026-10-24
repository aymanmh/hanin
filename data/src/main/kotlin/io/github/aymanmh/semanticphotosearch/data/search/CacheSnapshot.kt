/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.search

import io.github.aymanmh.semanticphotosearch.domain.DateRange
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.FileNameMatcher
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.ScoredPhoto
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters

const val EMBEDDING_DIMS = 768

data class CacheRow(
    val id: Long,
    val embedding: FloatArray,
    val dateTakenMs: Long,
    val bucketId: Long,
    val displayName: String,
)

/** Pure, Room-independent ranking over a flat n x dims snapshot. */
class CacheSnapshot private constructor(
    private val vectors: FloatArray,
    private val ids: LongArray,
    private val dates: LongArray,
    private val buckets: LongArray,
    private val names: List<Set<String>>,
    val dims: Int,
) {
    val size: Int
        get() = ids.size

    fun topK(
        query: Embedding,
        filters: SearchFilters,
        k: Int,
        exclude: Set<MediaId> = emptySet(),
    ): List<ScoredPhoto> {
        if (k <= 0 || size == 0) return emptyList()
        require(query.dims == dims) {
            "Query dimensions differ: ${query.dims} and $dims"
        }
        val excluded = exclude.mapTo(HashSet()) { it.value }
        val scored = ArrayList<ScoredPhoto>(size)
        val queryValues = query.values
        for (index in 0 until size) {
            if (!matchesFilters(index, filters)) continue
            if (ids[index] in excluded) continue
            val offset = index * dims
            var score = 0f
            for (dimension in 0 until dims) {
                score += queryValues[dimension] * vectors[offset + dimension]
            }
            scored += ScoredPhoto(MediaId(ids[index]), score)
        }
        scored.sortByDescending { it.score }
        return if (k >= scored.size) scored else scored.subList(0, k).toList()
    }

    fun nameMatches(
        queryWords: List<String>,
        filters: SearchFilters,
        cap: Int,
    ): List<MediaId> {
        if (cap <= 0 || queryWords.isEmpty() || size == 0) return emptyList()
        val words = queryWords.map { it.lowercase() }
        val matches = ArrayList<Pair<Long, Long>>()
        for (index in 0 until size) {
            if (!matchesFilters(index, filters)) continue
            if (!FileNameMatcher.matches(words, names[index])) continue
            matches += ids[index] to dates[index]
        }
        matches.sortByDescending { it.second }
        return matches.take(cap).map { MediaId(it.first) }
    }

    private fun matchesFilters(
        index: Int,
        filters: SearchFilters,
    ): Boolean {
        if (filters.bucketIds.isNotEmpty() && buckets[index] !in filters.bucketIds) return false
        val range = filters.dateRange ?: return true
        return matchesDate(dates[index], range)
    }

    companion object {
        fun from(
            rows: List<CacheRow>,
            dims: Int = EMBEDDING_DIMS,
        ): CacheSnapshot {
            val vectors = FloatArray(rows.size * dims)
            val ids = LongArray(rows.size)
            val dates = LongArray(rows.size)
            val buckets = LongArray(rows.size)
            val names = ArrayList<Set<String>>(rows.size)
            rows.forEachIndexed { index, row ->
                require(row.embedding.size == dims) {
                    "Row ${row.id} has ${row.embedding.size} dimensions, expected $dims"
                }
                row.embedding.copyInto(vectors, index * dims)
                ids[index] = row.id
                dates[index] = row.dateTakenMs
                buckets[index] = row.bucketId
                names += FileNameMatcher.tokenize(row.displayName)
            }
            return CacheSnapshot(vectors, ids, dates, buckets, names, dims)
        }

        private fun matchesDate(
            dateMs: Long,
            range: DateRange,
        ): Boolean = dateMs >= range.fromMs && dateMs < range.toMsExclusive
    }
}
