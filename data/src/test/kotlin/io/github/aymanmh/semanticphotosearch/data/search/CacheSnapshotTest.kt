/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.search

import io.github.aymanmh.semanticphotosearch.domain.DateRange
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.NameMatch
import io.github.aymanmh.semanticphotosearch.domain.ScoredItem
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CacheSnapshotTest {
    @Test
    fun topKEqualsNaiveSort() {
        val random = Random(7)
        val rows =
            (0 until 1000).map { index ->
                CacheRow(
                    id = index.toLong(),
                    embedding = unitVector(random),
                    dateTakenMs = index.toLong(),
                    bucketId = (index % 5).toLong(),
                    displayName = "photo_$index.jpg",
                )
            }
        val snapshot = CacheSnapshot.from(rows)
        val query = Embedding.of(randomValues(random))

        val actual = snapshot.topK(query, SearchFilters(), k = 20)
        val expected =
            rows
                .map { row ->
                    ScoredItem(MediaId(row.id), MediaKind.PHOTO, query dot Embedding.of(row.embedding), frameMs = null)
                }.sortedByDescending { it.score }
                .take(20)

        assertEquals(expected.map { it.id }, actual.map { it.id })
        expected.zip(actual).forEach { (expectedPhoto, actualPhoto) ->
            assertTrue(abs(expectedPhoto.score - actualPhoto.score) < 1e-5f)
        }
    }

    @Test
    fun filtersExcludeRowsBeforeRanking() {
        val snapshot =
            CacheSnapshot.from(
                listOf(
                    CacheRow(1, axisVector(0), dateTakenMs = 100, bucketId = 1, displayName = "one.jpg"),
                    CacheRow(2, axisVector(1), dateTakenMs = 200, bucketId = 2, displayName = "two.jpg"),
                    CacheRow(3, axisVector(0), dateTakenMs = 250, bucketId = 1, displayName = "three.jpg"),
                ),
            )
        val query = Embedding.of(axisVector(0))

        val byDate = snapshot.topK(query, SearchFilters(dateRange = DateRange(150, 300)), k = 10)
        assertEquals(listOf(MediaId(3), MediaId(2)), byDate.map { it.id })

        val byBucket = snapshot.topK(query, SearchFilters(bucketIds = setOf(2)), k = 10)
        assertEquals(listOf(MediaId(2)), byBucket.map { it.id })
        assertFalse(byBucket.any { it.id == MediaId(1) })
    }

    @Test
    fun excludeAndNameMatchesHonourFiltersAndCap() {
        val snapshot =
            CacheSnapshot.from(
                listOf(
                    CacheRow(1, axisVector(0), 100, 1, "Beach_Sunset.jpg"),
                    CacheRow(2, axisVector(1), 300, 2, "beach-day.jpg"),
                    CacheRow(3, axisVector(2), 200, 1, "sunset.jpg"),
                ),
            )
        val query = Embedding.of(axisVector(0))

        val withoutOne = snapshot.topK(query, SearchFilters(), k = 10, exclude = setOf(MediaId(1)))
        assertFalse(withoutOne.any { it.id == MediaId(1) })

        val newestBeach = snapshot.nameMatches(listOf("beach"), SearchFilters(), cap = 1)
        assertEquals(listOf(NameMatch(MediaId(2), MediaKind.PHOTO)), newestBeach)

        val bothWords = snapshot.nameMatches(listOf("beach", "sunset"), SearchFilters(), cap = 10)
        assertEquals(listOf(NameMatch(MediaId(1), MediaKind.PHOTO)), bothWords)

        val filtered = snapshot.nameMatches(listOf("beach"), SearchFilters(bucketIds = setOf(1)), cap = 10)
        assertEquals(listOf(NameMatch(MediaId(1), MediaKind.PHOTO)), filtered)
    }

    @Test
    fun uCache5AVideoIsScoredByItsBestFrameAndCarriesThatFrameTime() {
        val snapshot =
            CacheSnapshot.from(
                listOf(
                    CacheRow(10, axisVector(1), 1_000, 1, "VID_10.mp4", MediaKind.VIDEO, frameMs = 1_000),
                    CacheRow(10, axisVector(0), 1_000, 1, "VID_10.mp4", MediaKind.VIDEO, frameMs = 5_000),
                    CacheRow(1, axisVector(2), 1_000, 1, "photo_1.jpg"),
                ),
            )
        val query = Embedding.of(axisVector(0))

        val result = snapshot.topK(query, SearchFilters(), k = 10)

        val video = result.first { it.id == MediaId(10) }
        assertEquals(MediaKind.VIDEO, video.kind)
        assertEquals(5_000L, video.frameMs)
        assertEquals(1f, video.score, 1e-5f)
        assertEquals(1, result.count { it.id == MediaId(10) })
    }

    @Test
    fun uCache6KCountsItemsAndAVideoAppearsOnce() {
        val rows = ArrayList<CacheRow>()
        // One video with 30 top-scoring frames.
        repeat(30) { index ->
            rows += CacheRow(1, axisVector(0), 1_000, 1, "VID_1.mp4", MediaKind.VIDEO, frameMs = index * 1_000L)
        }
        // 100 lower-scoring photos.
        (2L..101L).forEach { id ->
            rows += CacheRow(id, axisVector(1), 1_000, 1, "photo_$id.jpg")
        }
        val snapshot = CacheSnapshot.from(rows)

        val result = snapshot.topK(Embedding.of(axisVector(0)), SearchFilters(), k = 100)

        assertEquals(100, result.size)
        assertEquals(1, result.count { it.id == MediaId(1) })
        assertEquals(MediaKind.VIDEO, result.first().kind)
    }

    @Test
    fun uCache7KindsFilterPhotosAndVideosAndEmptyMeansBoth() {
        val snapshot =
            CacheSnapshot.from(
                listOf(
                    CacheRow(1, axisVector(0), 1_000, 1, "photo_1.jpg"),
                    CacheRow(2, axisVector(0), 1_000, 1, "VID_2.mp4", MediaKind.VIDEO, frameMs = 500),
                ),
            )
        val query = Embedding.of(axisVector(0))

        val photosOnly = snapshot.topK(query, SearchFilters(kinds = setOf(MediaKind.PHOTO)), k = 10)
        assertEquals(listOf(MediaId(1)), photosOnly.map { it.id })
        assertTrue(photosOnly.all { it.kind == MediaKind.PHOTO })

        val videosOnly = snapshot.topK(query, SearchFilters(kinds = setOf(MediaKind.VIDEO)), k = 10)
        assertEquals(listOf(MediaId(2)), videosOnly.map { it.id })
        assertTrue(videosOnly.all { it.kind == MediaKind.VIDEO })

        val both = snapshot.topK(query, SearchFilters(), k = 10)
        assertEquals(setOf(MediaId(1), MediaId(2)), both.map { it.id }.toSet())
    }

    @Test
    fun uCache8ExcludingAVideoRemovesAllItsFrames() {
        val snapshot =
            CacheSnapshot.from(
                listOf(
                    CacheRow(2, axisVector(0), 1_000, 1, "photo_2.jpg"),
                    CacheRow(10, axisVector(0), 1_000, 1, "VID_10.mp4", MediaKind.VIDEO, frameMs = 1_000),
                    CacheRow(10, axisVector(0), 1_000, 1, "VID_10.mp4", MediaKind.VIDEO, frameMs = 5_000),
                ),
            )

        val result =
            snapshot.topK(
                Embedding.of(axisVector(0)),
                SearchFilters(),
                k = 10,
                exclude = setOf(MediaId(10)),
            )

        assertEquals(listOf(MediaId(2)), result.map { it.id })
        assertFalse(result.any { it.id == MediaId(10) })
    }

    private fun unitVector(random: Random): FloatArray = Embedding.of(randomValues(random)).values

    private fun randomValues(random: Random): FloatArray = FloatArray(EMBEDDING_DIMS) { random.nextFloat() * 2f - 1f }

    private fun axisVector(index: Int): FloatArray = FloatArray(EMBEDDING_DIMS) { if (it == index) 1f else 0f }
}
