/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakePhotoCatalog
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** C: the one searchable-count definition (patch 8.3). */
class SearchableCountTest {
    private fun count(
        photos: List<MediaItem>,
        indexed: List<IndexedPhoto>,
        excludedBucketIds: Set<Long> = emptySet(),
        access: PhotoAccess = PhotoAccess.FULL,
        catalogFailure: Throwable? = null,
    ): Int? {
        val catalog = FakePhotoCatalog(photos.toMutableList(), access)
        catalog.allMediaFailure = catalogFailure
        val index = FakeVectorIndex()
        indexed.forEach { index.seed(it) }
        val useCase =
            SearchableCount(
                catalog = catalog,
                vectorIndex = index,
                settings = FakeSettingsRepository(AppSettings(excludedBucketIds = excludedBucketIds)),
            )
        return runBlocking { useCase() }
    }

    @Test
    fun excludedFoldersAreNotSearchable() {
        val photos = listOf(photo(1, bucketId = 10), photo(2, bucketId = 10), photo(3, bucketId = 20))
        val indexed = listOf(indexedPhoto(1, bucketId = 10), indexedPhoto(2, bucketId = 10), indexedPhoto(3, bucketId = 20))

        assertEquals(1, count(photos, indexed, excludedBucketIds = setOf(10L)))
    }

    @Test
    fun aVectorPendingRemovalIsNotCounted() {
        // MediaItem 2 is still in the index but MediaStore no longer exposes it.
        assertEquals(1, count(listOf(photo(1)), listOf(indexedPhoto(1), indexedPhoto(2))))
    }

    @Test
    fun anEmptySelectionOrNoAccessIsZero() {
        assertEquals(0, count(emptyList(), listOf(indexedPhoto(1)), access = PhotoAccess.PARTIAL))
        assertEquals(0, count(listOf(photo(1)), listOf(indexedPhoto(1)), access = PhotoAccess.NONE))
        assertEquals(0, count(listOf(photo(1)), emptyList()))
    }

    @Test
    fun aFailedCatalogReadReturnsNull() {
        assertNull(
            count(
                photos = listOf(photo(1)),
                indexed = listOf(indexedPhoto(1)),
                catalogFailure = CatalogUnavailableException("boom"),
            ),
        )
    }

    @Test
    fun thePureCountAppliesAccessAndExclusions() {
        val photos = listOf(photo(1, bucketId = 10), photo(2, bucketId = 20), photo(3, bucketId = 20))
        assertEquals(
            3,
            searchableCount(
                indexed = setOf(MediaId(1), MediaId(2), MediaId(3)),
                exposed = photos,
                excludedBucketIds = emptySet(),
                access = PhotoAccess.FULL,
            ),
        )
        assertEquals(
            1,
            searchableCount(
                indexed = setOf(MediaId(1), MediaId(2), MediaId(3)),
                exposed = photos,
                excludedBucketIds = setOf(20L),
                access = PhotoAccess.FULL,
            ),
        )
        assertEquals(
            0,
            searchableCount(setOf(MediaId(1)), photos, emptySet(), PhotoAccess.NONE),
        )
    }

    @Test
    fun uSearch15PhotosAndVideosCountItemsAndAnExcludedVideoIsNotCounted() {
        val catalogPhotos = listOf(photo(1, bucketId = 10), photo(2, bucketId = 20))
        val catalogVideos = listOf(video(3, bucketId = 30), video(4, bucketId = 20))
        val catalog = FakePhotoCatalog((catalogPhotos + catalogVideos).toMutableList(), PhotoAccess.FULL)
        catalog.videoAccessValue = true
        val index = FakeVectorIndex()
        catalogPhotos.forEach { index.seed(indexedPhoto(it.id.value, bucketId = it.bucketId)) }
        catalogVideos.forEach { index.seedVideo(indexedVideo(it.id.value, bucketId = it.bucketId)) }
        val useCase =
            SearchableCount(
                catalog = catalog,
                vectorIndex = index,
                settings = FakeSettingsRepository(AppSettings(indexVideos = true, excludedBucketIds = setOf(30L))),
            )

        // Four indexed items, one of them a video in an excluded folder.
        assertEquals(3, runBlocking { useCase() })
    }

    @Test
    fun theLimitedAccessBannerCountFollowsTheSharedDefinition() {
        // 8.4: 15 selected, 2 of them in an excluded folder → the banner shows 13, not 15.
        fun selected(count: Long): List<MediaItem> = (1L..count).map { id -> photo(id, bucketId = if (id <= 2) 20 else 10) }

        fun indexed(photos: List<MediaItem>): List<IndexedPhoto> = photos.map { indexedPhoto(it.id.value, bucketId = it.bucketId) }

        val fifteen = selected(15)
        assertEquals(13, count(fifteen, indexed(fifteen), excludedBucketIds = setOf(20L)))

        // A selection change (15 → 10) recomputes from the new exposed set (2 excluded still).
        val ten = selected(10)
        assertEquals(8, count(ten, indexed(ten), excludedBucketIds = setOf(20L)))

        // An exclusion change (none → 2 excluded) recomputes from the same index.
        assertEquals(15, count(fifteen, indexed(fifteen), excludedBucketIds = emptySet()))
        assertEquals(13, count(fifteen, indexed(fifteen), excludedBucketIds = setOf(20L)))

        // Partial access is an input as well: the same index under a smaller selection.
        assertEquals(8, count(ten, indexed(fifteen), excludedBucketIds = setOf(20L), access = PhotoAccess.PARTIAL))
    }

    private fun video(
        id: Long,
        bucketId: Long = 1,
    ) = MediaItem(
        id = MediaId(id),
        kind = MediaKind.VIDEO,
        volume = "external_primary",
        displayName = "video-$id.mp4",
        bucketId = bucketId,
        bucketName = "Camera",
        dateTakenMs = id * 1000,
        generationModified = 1,
        mimeType = "video/mp4",
        sizeBytes = 1_000,
        width = 1920,
        height = 1080,
        durationMs = 10_000,
    )

    private fun photo(
        id: Long,
        bucketId: Long = 1,
    ) = photo(id = id, generationModified = 1, volume = "external_primary", dateTakenMs = id * 1000, bucketId = bucketId)
}
