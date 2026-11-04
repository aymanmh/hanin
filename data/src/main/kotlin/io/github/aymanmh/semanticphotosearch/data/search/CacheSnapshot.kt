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
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.NameMatch
import io.github.aymanmh.semanticphotosearch.domain.ScoredItem
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters

const val EMBEDDING_DIMS = 768

/** One vector row: a photo, or one kept frame of a video with its parent's values. */
data class CacheRow(
    val id: Long,
    val embedding: FloatArray,
    val dateTakenMs: Long,
    val bucketId: Long,
    val displayName: String,
    val kind: MediaKind = MediaKind.PHOTO,
    val frameMs: Long? = null,
)

/** Pure, Room-independent ranking over a flat n x dims snapshot. */
class CacheSnapshot private constructor(
    private val vectors: FloatArray,
    private val parentIds: LongArray,
    private val kinds: IntArray,
    private val frameTimes: LongArray,
    private val dates: LongArray,
    private val buckets: LongArray,
    private val itemIds: LongArray,
    private val itemKinds: IntArray,
    private val itemDates: LongArray,
    private val itemBuckets: LongArray,
    private val itemNames: List<Set<String>>,
    val dims: Int,
) {
    val size: Int
        get() = parentIds.size

    fun topK(
        query: Embedding,
        filters: SearchFilters,
        k: Int,
        exclude: Set<MediaId> = emptySet(),
    ): List<ScoredItem> {
        if (k <= 0 || size == 0) return emptyList()
        require(query.dims == dims) {
            "Query dimensions differ: ${query.dims} and $dims"
        }
        val excluded = exclude.mapTo(HashSet()) { it.value }
        val queryValues = query.values
        // Collapse a video's frames to its best one while scoring, so k counts items and a
        // video can never appear twice.
        val bestRowByParent = HashMap<Long, Int>()
        val bestScoreByParent = HashMap<Long, Float>()
        for (index in 0 until size) {
            if (!matchesFilters(index, filters)) continue
            val parent = parentIds[index]
            if (parent in excluded) continue
            val offset = index * dims
            var score = 0f
            for (dimension in 0 until dims) {
                score += queryValues[dimension] * vectors[offset + dimension]
            }
            val best = bestScoreByParent[parent]
            if (best == null || score > best) {
                bestScoreByParent[parent] = score
                bestRowByParent[parent] = index
            }
        }
        val scored =
            bestRowByParent.map { (parent, row) ->
                ScoredItem(
                    id = MediaId(parent),
                    kind = kindOf(kinds[row]),
                    score = requireNotNull(bestScoreByParent[parent]),
                    frameMs = frameTimes[row].takeIf { it >= 0 },
                )
            }
        return scored.sortedByDescending { it.score }.let { sorted ->
            if (k >= sorted.size) sorted else sorted.subList(0, k).toList()
        }
    }

    fun nameMatches(
        queryWords: List<String>,
        filters: SearchFilters,
        cap: Int,
    ): List<NameMatch> {
        if (cap <= 0 || queryWords.isEmpty() || itemIds.isEmpty()) return emptyList()
        val words = queryWords.map { it.lowercase() }
        val matches = ArrayList<NameMatchCandidate>()
        for (index in itemIds.indices) {
            if (!matchesItemFilters(index, filters)) continue
            if (!FileNameMatcher.matches(words, itemNames[index])) continue
            matches += NameMatchCandidate(id = itemIds[index], dateMs = itemDates[index], kind = itemKinds[index])
        }
        matches.sortByDescending { it.dateMs }
        return matches.take(cap).map { NameMatch(MediaId(it.id), kindOf(it.kind)) }
    }

    private fun matchesFilters(
        index: Int,
        filters: SearchFilters,
    ): Boolean {
        if (filters.kinds.isNotEmpty() && kindOf(kinds[index]) !in filters.kinds) return false
        if (filters.bucketIds.isNotEmpty() && buckets[index] !in filters.bucketIds) return false
        val range = filters.dateRange ?: return true
        return matchesDate(dates[index], range)
    }

    private fun matchesItemFilters(
        index: Int,
        filters: SearchFilters,
    ): Boolean {
        if (filters.kinds.isNotEmpty() && kindOf(itemKinds[index]) !in filters.kinds) return false
        if (filters.bucketIds.isNotEmpty() && itemBuckets[index] !in filters.bucketIds) return false
        val range = filters.dateRange ?: return true
        return matchesDate(itemDates[index], range)
    }

    private class NameMatchCandidate(
        val id: Long,
        val dateMs: Long,
        val kind: Int,
    )

    companion object {
        fun from(
            rows: List<CacheRow>,
            dims: Int = EMBEDDING_DIMS,
        ): CacheSnapshot {
            val vectors = FloatArray(rows.size * dims)
            val parentIds = LongArray(rows.size)
            val kinds = IntArray(rows.size)
            val frameTimes = LongArray(rows.size)
            val dates = LongArray(rows.size)
            val buckets = LongArray(rows.size)
            // Name tokens belong to the item, not to each frame.
            val items = LinkedHashMap<Long, CacheRow>(rows.size)
            rows.forEachIndexed { index, row ->
                require(row.embedding.size == dims) {
                    "Row ${row.id} has ${row.embedding.size} dimensions, expected $dims"
                }
                row.embedding.copyInto(vectors, index * dims)
                parentIds[index] = row.id
                kinds[index] = row.kind.ordinal
                frameTimes[index] = row.frameMs ?: NO_FRAME
                dates[index] = row.dateTakenMs
                buckets[index] = row.bucketId
                items.putIfAbsent(row.id, row)
            }
            val itemRows = items.values.toList()
            val itemNames = itemRows.map { FileNameMatcher.tokenize(it.displayName) }
            return CacheSnapshot(
                vectors = vectors,
                parentIds = parentIds,
                kinds = kinds,
                frameTimes = frameTimes,
                dates = dates,
                buckets = buckets,
                itemIds = LongArray(itemRows.size) { itemRows[it].id },
                itemKinds = IntArray(itemRows.size) { itemRows[it].kind.ordinal },
                itemDates = LongArray(itemRows.size) { itemRows[it].dateTakenMs },
                itemBuckets = LongArray(itemRows.size) { itemRows[it].bucketId },
                itemNames = itemNames,
                dims = dims,
            )
        }

        private fun matchesDate(
            dateMs: Long,
            range: DateRange,
        ): Boolean = dateMs >= range.fromMs && dateMs < range.toMsExclusive

        private fun kindOf(index: Int): MediaKind = MediaKind.entries[index]

        private const val NO_FRAME = -1L
    }
}
