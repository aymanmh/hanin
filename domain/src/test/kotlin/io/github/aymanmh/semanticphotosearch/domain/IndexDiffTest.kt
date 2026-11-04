/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexDiffTest {
    @Test
    fun newPhotosAreIndexedNewestFirst() {
        val catalog =
            listOf(
                photo(id = 1, dateTakenMs = 100),
                photo(id = 2, dateTakenMs = 300),
                photo(id = 3, dateTakenMs = 200),
            )

        val plan = IndexDiff.plan(catalog, emptySet(), emptyMap(), emptyMap())

        assertEquals(listOf(mediaId(2), mediaId(3), mediaId(1)), plan.toIndex)
        assertTrue(plan.toRemove.isEmpty())
        assertTrue(plan.toReindex.isEmpty())
    }

    @Test
    fun equalDatesAreBrokenByMediaIdDescending() {
        val catalog =
            listOf(
                photo(id = 1, dateTakenMs = 100),
                photo(id = 2, dateTakenMs = 100),
            )

        val plan = IndexDiff.plan(catalog, emptySet(), emptyMap(), emptyMap())

        assertEquals(listOf(mediaId(2), mediaId(1)), plan.toIndex)
    }

    @Test
    fun indexedPhotosMissingFromTheCatalogAreRemoved() {
        val catalog = listOf(photo(id = 1))

        val plan =
            IndexDiff.plan(
                catalog = catalog,
                excludedBucketIds = emptySet(),
                indexed = mapOf(mediaId(1) to 1L, mediaId(2) to 1L),
                skipped = emptyMap(),
            )

        assertEquals(setOf(mediaId(2)), plan.toRemove)
        assertTrue(plan.toIndex.isEmpty())
        assertTrue(plan.toReindex.isEmpty())
    }

    @Test
    fun onlyAHigherCatalogGenerationTriggersReindex() {
        val catalog =
            listOf(
                photo(id = 1, generationModified = 5),
                photo(id = 2, generationModified = 3),
                photo(id = 3, generationModified = 2),
            )
        val indexed = mapOf(mediaId(1) to 4L, mediaId(2) to 3L, mediaId(3) to 5L)

        val plan = IndexDiff.plan(catalog, emptySet(), indexed, emptyMap())

        assertEquals(listOf(mediaId(1)), plan.toReindex)
        assertTrue(plan.toIndex.isEmpty())
        assertTrue(plan.toRemove.isEmpty())
    }

    @Test
    fun reindexListIsNewestFirst() {
        val catalog =
            listOf(
                photo(id = 1, dateTakenMs = 100, generationModified = 2),
                photo(id = 2, dateTakenMs = 300, generationModified = 2),
                photo(id = 3, dateTakenMs = 200, generationModified = 2),
            )
        val indexed = mapOf(mediaId(1) to 1L, mediaId(2) to 1L, mediaId(3) to 1L)

        val plan = IndexDiff.plan(catalog, emptySet(), indexed, emptyMap())

        assertEquals(listOf(mediaId(2), mediaId(3), mediaId(1)), plan.toReindex)
    }

    @Test
    fun excludedFoldersAreNeverIndexedAndIndexedPhotosThereAreRemoved() {
        val catalog =
            listOf(
                photo(id = 1, dateTakenMs = 100, bucketId = 10),
                photo(id = 2, dateTakenMs = 200, bucketId = 20),
            )

        val plan =
            IndexDiff.plan(
                catalog = catalog,
                excludedBucketIds = setOf(10L),
                indexed = mapOf(mediaId(1) to 1L),
                skipped = emptyMap(),
            )

        assertEquals(listOf(mediaId(2)), plan.toIndex)
        assertEquals(setOf(mediaId(1)), plan.toRemove)
    }

    @Test
    fun skippedPhotosWithTheSameGenerationStaySkipped() {
        val catalog = listOf(photo(id = 1, generationModified = 1))

        val plan =
            IndexDiff.plan(
                catalog = catalog,
                excludedBucketIds = emptySet(),
                indexed = emptyMap(),
                skipped = mapOf(mediaId(1) to skipped(id = 1, generationModified = 1)),
            )

        assertTrue(plan.toIndex.isEmpty())
    }

    @Test
    fun skippedPhotosWithAChangedGenerationAreIndexedAgain() {
        val catalog = listOf(photo(id = 1, generationModified = 2))

        val plan =
            IndexDiff.plan(
                catalog = catalog,
                excludedBucketIds = emptySet(),
                indexed = emptyMap(),
                skipped = mapOf(mediaId(1) to skipped(id = 1, generationModified = 1)),
            )

        assertEquals(listOf(mediaId(1)), plan.toIndex)
    }

    @Test
    fun aPhotoIsNeverInTwoLists() {
        val catalog =
            listOf(
                photo(id = 1, dateTakenMs = 100, generationModified = 2),
                photo(id = 2, dateTakenMs = 200, generationModified = 1),
                photo(id = 3, dateTakenMs = 300, generationModified = 1),
                photo(id = 5, dateTakenMs = 500, generationModified = 1, bucketId = 10),
                photo(id = 6, dateTakenMs = 600, generationModified = 1, bucketId = 10),
            )
        val indexed = mapOf(mediaId(1) to 1L, mediaId(4) to 1L, mediaId(5) to 1L)
        val skipped = mapOf(mediaId(2) to skipped(id = 2, generationModified = 1), mediaId(6) to skipped(id = 6, generationModified = 1))

        val plan = IndexDiff.plan(catalog, excludedBucketIds = setOf(10L), indexed = indexed, skipped = skipped)
        val index = plan.toIndex.toSet()
        val reindex = plan.toReindex.toSet()

        assertEquals(setOf(mediaId(3)), index)
        assertEquals(setOf(mediaId(1)), reindex)
        assertEquals(setOf(mediaId(4), mediaId(5)), plan.toRemove)
        assertTrue((index intersect reindex).isEmpty())
        assertTrue((index intersect plan.toRemove).isEmpty())
        assertTrue((reindex intersect plan.toRemove).isEmpty())
    }

    @Test
    fun rebuiltVolumesReindexOnAnyGenerationChange() {
        val catalog =
            listOf(
                photo(id = 1, generationModified = 1, volume = "rebuilt"),
                photo(id = 2, generationModified = 1, volume = "stable"),
            )
        val indexed = mapOf(mediaId(1) to 2L, mediaId(2) to 2L)

        val plan =
            IndexDiff.plan(
                catalog = catalog,
                excludedBucketIds = emptySet(),
                indexed = indexed,
                skipped = emptyMap(),
                rebuiltVolumes = setOf("rebuilt"),
            )

        assertEquals(listOf(mediaId(1)), plan.toReindex)
        assertTrue(plan.toIndex.isEmpty())
        assertTrue(plan.toRemove.isEmpty())
    }

    @Test
    fun uDiff9PhotosComeBeforeVideosWhateverTheDates() {
        val catalog =
            listOf(
                photo(id = 1, dateTakenMs = 100),
                videoItem(id = 2, dateTakenMs = 900),
                photo(id = 3, dateTakenMs = 300),
                videoItem(id = 4, dateTakenMs = 800),
            )

        val plan = IndexDiff.plan(catalog, emptySet(), emptyMap(), emptyMap())

        assertEquals(listOf(mediaId(3), mediaId(1), mediaId(2), mediaId(4)), plan.toIndex)
    }

    @Test
    fun uDiff10AnEditedVideoReindexesAfterThePhotoReindexes() {
        val catalog =
            listOf(
                photo(id = 1, generationModified = 2),
                videoItem(id = 2, generationModified = 2),
                videoItem(id = 3, generationModified = 2),
                photo(id = 4, generationModified = 2),
            )
        val indexed = mapOf(mediaId(1) to 1L, mediaId(2) to 1L, mediaId(3) to 1L, mediaId(4) to 1L)

        val plan = IndexDiff.plan(catalog, emptySet(), indexed, emptyMap())

        assertEquals(listOf(mediaId(4), mediaId(1), mediaId(3), mediaId(2)), plan.toReindex)
        assertTrue(plan.toIndex.isEmpty())
    }

    @Test
    fun uDiff11ExcludedFoldersExcludeTheirVideosToo() {
        val catalog =
            listOf(
                photo(id = 1, bucketId = 10),
                videoItem(id = 2, bucketId = 10),
                videoItem(id = 3, bucketId = 20),
            )

        val plan =
            IndexDiff.plan(
                catalog = catalog,
                excludedBucketIds = setOf(10L),
                indexed = mapOf(mediaId(2) to 1L),
                skipped = emptyMap(),
            )

        assertEquals(listOf(mediaId(3)), plan.toIndex)
        assertEquals(setOf(mediaId(2)), plan.toRemove)
    }

    private fun videoItem(
        id: Long,
        dateTakenMs: Long = 0L,
        generationModified: Long = 1L,
        bucketId: Long = 1L,
        volume: String = "external_primary",
    ) = MediaItem(
        id = mediaId(id),
        kind = MediaKind.VIDEO,
        volume = volume,
        displayName = "video-$id.mp4",
        bucketId = bucketId,
        bucketName = "bucket-$bucketId",
        dateTakenMs = dateTakenMs,
        generationModified = generationModified,
        mimeType = "video/mp4",
        sizeBytes = 1_000L,
        width = 1920,
        height = 1080,
        durationMs = 10_000L,
    )

    private fun photo(
        id: Long,
        dateTakenMs: Long = 0L,
        generationModified: Long = 1L,
        bucketId: Long = 1L,
        volume: String = "external_primary",
    ) = MediaItem(
        id = mediaId(id),
        kind = MediaKind.PHOTO,
        volume = volume,
        displayName = "photo-$id.jpg",
        bucketId = bucketId,
        bucketName = "bucket-$bucketId",
        dateTakenMs = dateTakenMs,
        generationModified = generationModified,
        mimeType = "image/jpeg",
        sizeBytes = 1_000L,
        width = 100,
        height = 100,
        durationMs = 0,
    )

    private fun skipped(
        id: Long,
        generationModified: Long,
    ) = SkippedPhoto(
        id = mediaId(id),
        attempts = FailureLog.MAX_ATTEMPTS,
        reason = FailureReason.DECODE,
        generationModified = generationModified,
    )

    private fun mediaId(id: Long) = MediaId(id)
}
