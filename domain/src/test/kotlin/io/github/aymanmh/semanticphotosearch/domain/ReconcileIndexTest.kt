/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeClock
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeEmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.fake.FakePhotoCatalog
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D: index ↔ MediaStore reconcile (patch 8.2). */
class ReconcileIndexTest {
    private fun reconcile(
        photos: List<Photo>,
        indexed: List<IndexedPhoto>,
        access: PhotoAccess = PhotoAccess.FULL,
        mounted: Set<String> = setOf("external_primary"),
    ): Pair<ReconcileResult, FakeVectorIndex> {
        val catalog = FakePhotoCatalog(photos.toMutableList(), access)
        catalog.mounted.clear()
        catalog.mounted.addAll(mounted)
        val index = FakeVectorIndex()
        indexed.forEach { index.seed(it) }
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                clock = FakeClock(1_000),
            )
        return runBlocking { useCase() } to index
    }

    @Test
    fun aDeletedPhotoIsPruned() {
        val (result, index) = reconcile(photos = listOf(photo(1)), indexed = listOf(indexedPhoto(1), indexedPhoto(2)))

        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), result)
        assertEquals(listOf(setOf(MediaId(2))), index.deleteCalls)
    }

    @Test
    fun anAddedPhotoAsksForARun() {
        val (result, index) = reconcile(photos = listOf(photo(1), photo(2)), indexed = listOf(indexedPhoto(1)))

        assertEquals(ReconcileResult.Changed(removed = 0, purged = false, indexingNeeded = true), result)
        assertTrue(index.deleteCalls.isEmpty())
    }

    @Test
    fun anEditedPhotoAsksForARun() {
        val (result, _) =
            reconcile(
                photos = listOf(photo(1, generationModified = 2)),
                indexed = listOf(indexedPhoto(1, generationModified = 1)),
            )

        assertTrue((result as ReconcileResult.Changed).indexingNeeded)
    }

    @Test
    fun aNoChangeResumePrunesNothingAndAsksForNoRun() {
        val (result, index) = reconcile(photos = listOf(photo(1)), indexed = listOf(indexedPhoto(1)))

        assertEquals(ReconcileResult.NoChange, result)
        assertTrue(index.deleteCalls.isEmpty())
        assertTrue(index.resetCalls.isEmpty())
    }

    @Test
    fun aRevokePurgesTheIndexAndEmbeddings() {
        val (result, index) =
            reconcile(
                photos = emptyList(),
                indexed = listOf(indexedPhoto(1), indexedPhoto(2)),
                access = PhotoAccess.NONE,
            )

        assertEquals(ReconcileResult.Changed(removed = 2, purged = true, indexingNeeded = false), result)
        assertEquals(1, index.resetCalls.size)
        assertTrue(index.rows.isEmpty())
    }

    @Test
    fun aSecondRevokePassHasNothingLeftToPurge() {
        val catalog = FakePhotoCatalog(mutableListOf(), PhotoAccess.NONE)
        val index = FakeVectorIndex()
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })
        assertTrue(index.resetCalls.isEmpty())
    }

    @Test
    fun vectorsOnAnUnmountedVolumeAreKept() {
        val (result, index) =
            reconcile(
                photos = emptyList(),
                indexed = listOf(indexedPhoto(1, volume = "sdcard")),
                mounted = setOf("external_primary"),
            )

        assertEquals(ReconcileResult.NoChange, result)
        assertFalse(index.rows.isEmpty())
    }

    @Test
    fun aFailedCatalogReadDeletesNothing() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)))
        catalog.allPhotosFailure = CatalogUnavailableException("boom")
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seed(indexedPhoto(2))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.Unavailable, runBlocking { useCase() })
        assertTrue(index.deleteCalls.isEmpty())
        assertEquals(2, index.rows.size)
    }

    @Test
    fun thePlanComparesBothDirections() {
        val plan =
            reconcilePlan(
                access = PhotoAccess.FULL,
                indexed = mapOf(MediaId(1) to 1L, MediaId(2) to 1L),
                exposed = mapOf(MediaId(1) to 1L, MediaId(3) to 1L),
                indexedVolumes = mapOf(MediaId(1) to "external_primary", MediaId(2) to "external_primary"),
                mountedVolumes = setOf("external_primary"),
            )

        assertEquals(setOf(MediaId(2)), plan.removed)
        assertTrue(plan.indexingNeeded)
    }

    private fun photo(
        id: Long,
        generationModified: Long = 1,
    ) = photo(
        id = id,
        generationModified = generationModified,
        volume = "external_primary",
        dateTakenMs = id * 1000,
        bucketId = 1,
    )
}
