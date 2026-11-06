/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeClock
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeEmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeFailureLog
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexRunStore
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
        photos: List<MediaItem>,
        indexed: List<IndexedPhoto>,
        access: PhotoAccess = PhotoAccess.FULL,
        mounted: Set<String> = setOf("external_primary"),
        failures: FakeFailureLog = FakeFailureLog(),
        settings: AppSettings = AppSettings(visionTokens = 70),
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
                failureLog = failures,
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(settings),
                runStore = FakeIndexRunStore(),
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
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })
        assertTrue(index.resetCalls.isEmpty())
    }

    @Test
    fun vectorsOnAnUnmountedVolumeAreKept() {
        // MediaItem 1 is exposed and mounted; photo 2 lives on an SD card that is out.
        val (result, index) =
            reconcile(
                photos = listOf(photo(1)),
                indexed = listOf(indexedPhoto(1), indexedPhoto(2, volume = "sdcard")),
                mounted = setOf("external_primary"),
            )

        assertEquals(ReconcileResult.NoChange, result)
        assertFalse(index.rows.isEmpty())
        assertTrue(index.deleteCalls.isEmpty())
    }

    @Test
    fun aFirstSuspiciousExposureDefersThePruneAndRecheckingAfterTheWindowPrunes() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1), photo(2)), PhotoAccess.FULL)
        catalog.mounted.add("external_primary")
        val index = FakeVectorIndex()
        (1L..12L).forEach { index.seed(indexedPhoto(it)) }
        val clock = FakeClock(1_000)
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                runStore = FakeIndexRunStore(),
                clock = clock,
            )

        assertEquals(ReconcileResult.PruneDeferred(wouldRemove = 10), runBlocking { useCase() })
        assertTrue(index.deleteCalls.isEmpty())

        clock.advanceBy(ReconcileIndex.PRUNE_CONFIRM_MS - 1)
        assertTrue(runBlocking { useCase() } is ReconcileResult.PruneDeferred)
        assertTrue(index.deleteCalls.isEmpty())

        clock.advanceBy(1)
        val after = runBlocking { useCase() }
        assertEquals(ReconcileResult.Changed(removed = 10, purged = false, indexingNeeded = false), after)
        assertEquals(1, index.deleteCalls.size)
    }

    @Test
    fun aNormalExposureClearsTheSuspiciousArm() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        val index = FakeVectorIndex()
        (1L..11L).forEach { index.seed(indexedPhoto(it)) }
        val clock = FakeClock(1_000)
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                runStore = FakeIndexRunStore(),
                clock = clock,
            )

        // First pass: 1 exposed against 11 indexed → suspicious, deferred.
        assertTrue(runBlocking { useCase() } is ReconcileResult.PruneDeferred)

        // The rescan settles: the same index now sees all photos.
        catalog.photos.clear()
        (1L..11L).forEach { catalog.photos.add(photo(it)) }
        clock.advanceBy(ReconcileIndex.PRUNE_CONFIRM_MS + 1)
        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })
        assertTrue(index.deleteCalls.isEmpty())

        // Another suspicious pass must start a new confirmation window, not prune at once.
        catalog.photos.clear()
        catalog.photos.add(photo(1))
        val again = runBlocking { useCase() }
        assertTrue(again is ReconcileResult.PruneDeferred)
        assertTrue(index.deleteCalls.isEmpty())
    }

    @Test
    fun anEmptyFullAccessCatalogNeverPrunes() {
        val (result, index) =
            reconcile(
                photos = emptyList(),
                indexed = listOf(indexedPhoto(1)),
                access = PhotoAccess.FULL,
            )

        assertEquals(ReconcileResult.Unavailable, result)
        assertTrue(index.deleteCalls.isEmpty())
        assertFalse(index.rows.isEmpty())
    }

    @Test
    fun anEmptyPartialSelectionPrunesOnlyAfterTheWindow() {
        val catalog = FakePhotoCatalog(mutableListOf(), PhotoAccess.PARTIAL)
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        val clock = FakeClock(1_000)
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                runStore = FakeIndexRunStore(),
                clock = clock,
            )

        assertTrue(runBlocking { useCase() } is ReconcileResult.PruneDeferred)
        clock.advanceBy(ReconcileIndex.PRUNE_CONFIRM_MS)
        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), runBlocking { useCase() })
    }

    @Test
    fun theRescanGuardIsPure() {
        assertTrue(exposureLooksRescanned(indexedCount = 10, exposedCount = 0))
        assertTrue(exposureLooksRescanned(indexedCount = 10, exposedCount = 4))
        assertFalse(exposureLooksRescanned(indexedCount = 10, exposedCount = 5))
        assertFalse(exposureLooksRescanned(indexedCount = 0, exposedCount = 0))

        assertTrue(deferPrune(10, 2, firstSuspiciousAtMs = null, nowMs = 0, confirmMs = 1_000))
        assertTrue(deferPrune(10, 2, firstSuspiciousAtMs = 0, nowMs = 500, confirmMs = 1_000))
        assertFalse(deferPrune(10, 2, firstSuspiciousAtMs = 0, nowMs = 1_000, confirmMs = 1_000))
        assertFalse(deferPrune(10, 10, firstSuspiciousAtMs = null, nowMs = 0, confirmMs = 1_000))
    }

    @Test
    fun aFailedCatalogReadDeletesNothing() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)))
        catalog.allMediaFailure = CatalogUnavailableException("boom")
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seed(indexedPhoto(2))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(visionTokens = 70)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.Unavailable, runBlocking { useCase() })
        assertTrue(index.deleteCalls.isEmpty())
        assertEquals(2, index.rows.size)
    }

    @Test
    fun uRec7WithVideoAccessARemovedVideoIsPrunedAndANewOneAsksForARun() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        catalog.videoAccessValue = true
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seedVideo(indexedVideo(2))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        val removed = runBlocking { useCase() }
        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), removed)
        assertEquals(listOf(setOf(MediaId(2))), index.deleteCalls)

        catalog.photos += video(3)
        val added = runBlocking { useCase() }
        assertEquals(ReconcileResult.Changed(removed = 0, purged = false, indexingNeeded = true), added)
    }

    @Test
    fun uRec8WithoutVideoAccessNoVideoRowIsPrunedOrRequestsARun() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        catalog.videoAccessValue = false
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seedVideo(indexedVideo(2))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })
        assertTrue(index.deleteCalls.isEmpty())
        assertEquals(setOf(MediaId(2)), index.videoRows.keys)
    }

    @Test
    fun uRec9WithVideoIndexingOffLeftoverVideoRowsArePruned() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        catalog.videoAccessValue = true
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seedVideo(indexedVideo(2))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = false)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        val result = runBlocking { useCase() }

        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), result)
        assertTrue(index.videoRows.isEmpty())
        assertFalse(index.rows.isEmpty())
    }

    @Test
    fun uRec10NoAccessPurgesPhotosAndVideos() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.NONE)
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seedVideo(indexedVideo(2))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        val result = runBlocking { useCase() }

        assertEquals(ReconcileResult.Changed(removed = 2, purged = true, indexingNeeded = false), result)
        assertTrue(index.rows.isEmpty())
        assertTrue(index.videoRows.isEmpty())
    }

    @Test
    fun uRec11AFailureOnlyIdMissingFromMediaStoreIsPrunedByReconcile() {
        val failures = FakeFailureLog()
        failures.entries[MediaId(2)] =
            FakeFailureLog.Entry(
                attempts = 2,
                kind = MediaKind.PHOTO,
                reason = FailureReason.DECODE,
                generationModified = 5,
            )

        val (result, index) =
            reconcile(
                photos = listOf(photo(1)),
                indexed = listOf(indexedPhoto(1)),
                failures = failures,
            )

        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), result)
        assertEquals(listOf(setOf(MediaId(2))), index.deleteCalls)
    }

    @Test
    fun uRec12WithoutVideoAccessAVideoFailureOnlyIdIsKept() {
        val failures = FakeFailureLog()
        failures.entries[MediaId(2)] =
            FakeFailureLog.Entry(
                attempts = 3,
                kind = MediaKind.VIDEO,
                reason = FailureReason.EMBED,
                generationModified = 20,
            )
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        catalog.videoAccessValue = false
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = failures,
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = FakeIndexRunStore(),
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })
        assertTrue(index.deleteCalls.isEmpty())
    }

    // ---- Patch 13.4 A: the stored eligible scope follows the catalog, so pending returns to 0 ----

    @Test
    fun uRec13DeletingAnIndexedVideoRefreshesTheScopePrunesTheRowAndLeavesPendingZero() {
        val catalog = FakePhotoCatalog(mutableListOf(video(1)), PhotoAccess.FULL)
        catalog.videoAccessValue = true
        val index = FakeVectorIndex()
        index.seedVideo(indexedVideo(1))
        index.seedVideo(indexedVideo(2))
        val runStore = FakeIndexRunStore().apply { eligible = EligibleCounts(videos = 2) }
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = runStore,
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), runBlocking { useCase() })

        assertEquals(EligibleCounts(videos = 1), runStore.eligible)
        assertEquals(setOf(MediaId(2)), index.deleteCalls.single())
        assertEquals(setOf(MediaId(1)), index.videoRows.keys)
        assertEquals(0, pending(runStore, index, catalog, indexVideos = true))
    }

    @Test
    fun uRec14RevokingVideoAccessDropsTheEligibleVideosAndLeavesPendingZeroWhileRowsAreKept() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1), video(2)), PhotoAccess.PARTIAL)
        catalog.videoAccessValue = false
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seedVideo(indexedVideo(2))
        val runStore = FakeIndexRunStore().apply { eligible = EligibleCounts(photos = 1, videos = 1) }
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = runStore,
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })

        assertEquals(EligibleCounts(photos = 1, videos = 0), runStore.eligible)
        assertTrue(index.deleteCalls.isEmpty())
        assertEquals(setOf(MediaId(2)), index.videoRows.keys)
        assertEquals(0, pending(runStore, index, catalog, indexVideos = true))
    }

    @Test
    fun uRec15DeletingAnIndexedPhotoRefreshesTheScopePrunesTheRowAndLeavesPendingZero() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(2)), PhotoAccess.FULL)
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seed(indexedPhoto(2))
        val runStore = FakeIndexRunStore().apply { eligible = EligibleCounts(photos = 2) }
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings()),
                runStore = runStore,
                clock = FakeClock(1_000),
            )

        assertEquals(ReconcileResult.Changed(removed = 1, purged = false, indexingNeeded = false), runBlocking { useCase() })

        assertEquals(EligibleCounts(photos = 1), runStore.eligible)
        assertEquals(setOf(MediaId(1)), index.deleteCalls.single())
        assertEquals(setOf(MediaId(2)), index.rows.keys)
        assertEquals(0, pending(runStore, index, catalog, indexVideos = false))
    }

    @Test
    fun uRec16OneOrMoreRevokedVideosLeaveNoOrphanRowsOrPending() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1), video(2)), PhotoAccess.PARTIAL)
        catalog.videoAccessValue = true
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seedVideo(indexedVideo(2))
        index.seedVideo(indexedVideo(3))
        val runStore = FakeIndexRunStore().apply { eligible = EligibleCounts(photos = 1, videos = 2) }
        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings(indexVideos = true)),
                runStore = runStore,
                clock = FakeClock(1_000),
            )

        runBlocking { useCase() }

        assertEquals(EligibleCounts(photos = 1, videos = 1), runStore.eligible)
        assertEquals(null, runBlocking { index.getVideo(MediaId(3)) })
        assertEquals(setOf(MediaId(2)), index.videoRows.keys)
        assertEquals(0, pending(runStore, index, catalog, indexVideos = true))
    }

    @Test
    fun uRec17APruneThroughTheSharedHelperRemovesTheRowAndLeavesPendingZero() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seed(indexedPhoto(2))
        val runStore = FakeIndexRunStore().apply { eligible = EligibleCounts(photos = 2) }
        val eligibility = catalogEligibility(catalog.photos, AppSettings(), PhotoAccess.FULL)

        runBlocking {
            pruneAndWriteEligibility(index, runStore, setOf(MediaId(2)), eligibility)
        }

        assertEquals(setOf(MediaId(1)), index.rows.keys)
        assertEquals(EligibleCounts(photos = 1), runStore.eligible)
        assertEquals(0, pending(runStore, index, catalog, indexVideos = false))
    }

    @Test
    fun uRec18ARowPrunedOutsideAReconcileStillLeavesPendingZeroAfterIt() {
        val catalog = FakePhotoCatalog(mutableListOf(photo(1)), PhotoAccess.FULL)
        val index = FakeVectorIndex()
        index.seed(indexedPhoto(1))
        index.seed(indexedPhoto(2))
        val runStore = FakeIndexRunStore().apply { eligible = EligibleCounts(photos = 2) }
        // A search/viewer path drops the row without touching the stored scope: the stale
        // eligible count would show pending 1 until reconcile refreshes it.
        runBlocking { index.delete(setOf(MediaId(2))) }
        assertEquals(1, pending(runStore, index, catalog, indexVideos = false))

        val useCase =
            ReconcileIndex(
                catalog = catalog,
                vectorIndex = index,
                failureLog = FakeFailureLog(),
                embedderFactory = FakeEmbedderFactory(),
                settings = FakeSettingsRepository(AppSettings()),
                runStore = runStore,
                clock = FakeClock(1_000),
            )
        assertEquals(ReconcileResult.NoChange, runBlocking { useCase() })

        assertEquals(EligibleCounts(photos = 1), runStore.eligible)
        assertEquals(0, pending(runStore, index, catalog, indexVideos = false))
    }

    private fun pending(
        runStore: FakeIndexRunStore,
        index: FakeVectorIndex,
        catalog: FakePhotoCatalog,
        indexVideos: Boolean,
    ): Int {
        val exposed = catalog.photos.filter { indexVideos || it.kind == MediaKind.PHOTO }
        val indexed = searchableCount(index.videoRows.keys + index.rows.keys, exposed, emptySet(), catalog.access)
        return runStore.eligible.pending(indexVideos, indexed, skipped = 0)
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

    @Test
    fun excludedPhotosNeverAskForAnIndexingRun() {
        val excluded = setOf(MediaId(1), MediaId(2))
        val unindexedExcluded =
            reconcilePlan(
                access = PhotoAccess.FULL,
                indexed = emptyMap(),
                exposed = mapOf(MediaId(1) to 1L, MediaId(2) to 2L),
                indexedVolumes = emptyMap(),
                mountedVolumes = setOf("external_primary"),
                excludedIds = excluded,
            )
        assertFalse(unindexedExcluded.indexingNeeded)

        val changedExcludedOnly =
            reconcilePlan(
                access = PhotoAccess.FULL,
                indexed = mapOf(MediaId(1) to 9L),
                exposed = mapOf(MediaId(1) to 1L),
                indexedVolumes = emptyMap(),
                mountedVolumes = setOf("external_primary"),
                excludedIds = excluded,
            )
        assertFalse(changedExcludedOnly.indexingNeeded)

        val changedEligible =
            reconcilePlan(
                access = PhotoAccess.FULL,
                indexed = mapOf(MediaId(3) to 9L),
                exposed = mapOf(MediaId(3) to 1L),
                indexedVolumes = emptyMap(),
                mountedVolumes = setOf("external_primary"),
                excludedIds = excluded,
            )
        assertTrue(changedEligible.indexingNeeded)
    }

    private fun video(
        id: Long,
        generationModified: Long = 1,
    ) = MediaItem(
        id = MediaId(id),
        kind = MediaKind.VIDEO,
        volume = "external_primary",
        displayName = "video-$id.mp4",
        bucketId = 1,
        bucketName = "Camera",
        dateTakenMs = id * 1000,
        generationModified = generationModified,
        mimeType = "video/mp4",
        sizeBytes = 1_000,
        width = 1920,
        height = 1080,
        durationMs = 10_000,
    )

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
