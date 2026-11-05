/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeClock
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeDescriptors
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVideoFrameSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunIndexingGuardTest {
    @Test
    fun catalogFailureAbortsAndDeletesNothing() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.seedIndexed(indexedPhoto(1))
            env.seedMatchingMetadata()
            env.catalog.allMediaFailure = CatalogUnavailableException("catalog failed")

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.CATALOG_FAILED, last.abort)
            assertTrue(env.index.deleteCalls.isEmpty())
            assertEquals(1, env.index.count())
        }

    @Test
    fun emptyGalleryWithFullAccessAbortsAndDeletesNothing() =
        runTest {
            val env = environment(photos = emptyList(), access = PhotoAccess.FULL)
            env.seedIndexed(indexedPhoto(1))
            env.seedMatchingMetadata()

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.EMPTY_GALLERY, last.abort)
            assertTrue(env.index.deleteCalls.isEmpty())
            assertTrue(env.index.resetCalls.isEmpty())
            assertEquals(1, env.index.count())
        }

    @Test
    fun emptyGalleryWithPartialAccessAppliesEveryRemoval() =
        runTest {
            val env = environment(photos = emptyList(), access = PhotoAccess.PARTIAL)
            env.seedIndexed(indexedPhoto(1))
            env.seedIndexed(indexedPhoto(2))
            env.seedMatchingMetadata()

            val last = env.runForTest().last()

            assertEquals(IndexPhase.DONE, last.phase)
            assertEquals(setOf(MediaId(1), MediaId(2)), env.index.deleteCalls.single())
            assertEquals(0, env.index.count())
        }

    @Test
    fun rowsOnAnUnmountedVolumeAreNeverRemoved() =
        runTest {
            val env = environment(photos = listOf(photo(10, bucketId = 99)))
            env.settings.set(AppSettings(excludedBucketIds = setOf(99)))
            env.seedIndexed(indexedPhoto(1, volume = "external_primary"))
            env.seedIndexed(indexedPhoto(2, volume = "sd_card"))
            env.seedMatchingMetadata()
            env.catalog.mounted.clear()
            env.catalog.mounted += "external_primary"

            env.runForTest()

            assertEquals(setOf(MediaId(1)), env.index.deleteCalls.single())
            assertNull(env.row(1))
            assertNotNull(env.row(2))
            assertEquals(EligibleCounts(), env.runStore.eligible)
        }

    @Test
    fun massRemovalIsDeferredUntilASecondRunAfterTenMinutes() =
        runTest {
            val env = environment(photos = (1L..100L).map { photo(it) })
            for (id in 1L..1_000L) env.seedIndexed(indexedPhoto(id))
            env.seedMatchingMetadata()

            env.runForTest()
            assertEquals(900, env.runStore.pending?.count)
            assertEquals(env.clock.nowMs(), env.runStore.pending?.firstSeenMs)
            assertTrue(env.index.deleteCalls.isEmpty())

            val firstSeen = env.clock.nowMs()
            env.clock.advanceBy(5 * 60 * 1000L)
            env.runForTest()
            assertEquals(900, env.runStore.pending?.count)
            assertEquals(firstSeen, env.runStore.pending?.firstSeenMs)
            assertTrue(env.index.deleteCalls.isEmpty())

            env.catalog.photos.clear()
            env.catalog.photos += (1L..300L).map { photo(it) }
            env.clock.advanceBy(60_000L)
            env.runForTest()
            assertEquals(700, env.runStore.pending?.count)
            assertEquals(env.clock.nowMs(), env.runStore.pending?.firstSeenMs)
            assertTrue(env.index.deleteCalls.isEmpty())

            env.clock.advanceBy(10 * 60 * 1000L)
            env.runForTest()
            assertNull(env.runStore.pending)
            assertEquals(
                (301L..1_000L).toSet(),
                env.index.deleteCalls
                    .single()
                    .map { it.value }
                    .toSet(),
            )
            assertEquals(300, env.index.count())
        }

    @Test
    fun aRemovalBelowTheThresholdClearsAPendingValueAndApplies() =
        runTest {
            val env = environment(photos = (1L..950L).map { photo(it) })
            for (id in 1L..1_000L) env.seedIndexed(indexedPhoto(id))
            env.seedMatchingMetadata()
            env.runStore.pending =
                PendingMassRemoval(
                    count = 900,
                    firstSeenMs = env.clock.nowMs() - 20 * 60 * 1000L,
                )

            env.runForTest()

            assertNull(env.runStore.pending)
            assertEquals(
                (951L..1_000L).toSet(),
                env.index.deleteCalls
                    .single()
                    .map { it.value }
                    .toSet(),
            )
            assertEquals(950, env.index.count())
        }

    @Test
    fun partialAccessAppliesAMassRemovalImmediately() =
        runTest {
            val env = environment(photos = emptyList(), access = PhotoAccess.PARTIAL)
            for (id in 1L..1_000L) env.seedIndexed(indexedPhoto(id))
            env.seedMatchingMetadata()

            env.runForTest()

            assertEquals(
                1_000,
                env.index.deleteCalls
                    .single()
                    .size,
            )
            assertNull(env.runStore.pending)
            assertEquals(0, env.index.count())
        }

    @Test
    fun aRebuiltVolumeComparesGenerationsWithNotEquals() =
        runTest {
            val clock = FakeClock(1_000)
            val env =
                environment(
                    clock = clock,
                    photos =
                        listOf(
                            photo(1, generationModified = 3, volume = "v1"),
                            photo(2, generationModified = 3, volume = "v2"),
                        ),
                )
            env.seedIndexed(indexedPhoto(1, generationModified = 5, volume = "v1"))
            env.seedIndexed(indexedPhoto(2, generationModified = 5, volume = "v2"))
            env.seedMatchingMetadata()
            env.catalog.versions.clear()
            env.catalog.versions["v1"] = "20"
            env.catalog.versions["v2"] = "10"
            env.runStore.versions = mapOf("v1" to "10", "v2" to "10")
            env.catalog.mounted.clear()
            env.catalog.mounted += setOf("v1", "v2")

            env.runForTest()

            assertEquals(1, env.embedder.embedCalls)
            assertEquals(
                "1",
                env.embedder.images
                    .single()
                    .bytes
                    .decodeToString(),
            )
            assertEquals(3L, env.row(1)?.generationModified)
            assertEquals(5L, env.row(2)?.generationModified)
        }

    @Test
    fun nullIndexMetadataIsInitialisedFromTheCurrentDescriptor() =
        runTest {
            val env =
                environment(
                    visionTokens = 140,
                    clock = FakeClock(1_234),
                    photos = listOf(photo(1)),
                )

            env.runForTest()

            assertEquals(1, env.index.resetCalls.size)
            assertEquals(
                FakeDescriptors.forTokens(140).indexKey,
                env.index.resetCalls
                    .single()
                    .indexKey,
            )
            assertEquals(
                1_234L,
                env.index.resetCalls
                    .single()
                    .createdAtMs,
            )
            assertEquals(1, env.embedder.embedCalls)
        }

    @Test
    fun aDifferentIndexKeyAbortsWithoutWrites() =
        runTest {
            val env =
                environment(
                    visionTokens = 140,
                    photos = listOf(photo(1)),
                )
            env.index.metadataValue = IndexMetadata.from(FakeDescriptors.forTokens(70), 0L)
            val before = env.index.metadataValue

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.INDEX_MISMATCH, last.abort)
            assertTrue(env.index.resetCalls.isEmpty())
            assertTrue(env.index.deleteCalls.isEmpty())
            assertTrue(env.index.upsertCalls.isEmpty())
            assertEquals(before, env.index.metadataValue)
            assertEquals(0, env.runStore.writeCount)
        }

    @Test
    fun uGuard11AVideoOnlyGalleryIsNotEmpty() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 10_000)))
            env.seedMatchingMetadata()
            env.frames.script(1, FakeVideoFrameSource.VideoScript(frames = listOf(FakeVideoFrameSource.FrameSpec())))

            val progresses = env.runForTest()

            assertEquals(IndexPhase.DONE, progresses.last().phase)
            assertEquals(1, env.index.videoRows.size)
            assertEquals(0, env.index.rows.size)
        }

    @Test
    fun uGuard11AnEmptyCatalogUnderFullAccessAborts() =
        runTest {
            val env = environment(photos = emptyList(), access = PhotoAccess.FULL)
            env.seedMatchingMetadata()

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.EMPTY_GALLERY, last.abort)
        }

    @Test
    fun uGuard12TheLargeDropCheckCountsPhotosAndVideosTogether() =
        runTest {
            val photos = (1L..100L).map { photo(it) } + (1L..40L).map { video(10_000L + it) }
            val env = environment(photos = photos)
            for (id in 1L..600L) env.seedIndexed(indexedPhoto(id))
            for (id in 1_001L..1_400L) env.index.seedVideo(indexedVideo(id))
            env.seedMatchingMetadata()
            env.catalog.photos.clear()
            env.catalog.photos += (1L..100L).map { photo(it) } + (1L..40L).map { video(10_000L + it) }

            env.runForTest()

            // 900 of 1,000 items (photos + videos) would be removed: over 30% and over 500 items.
            assertEquals(900, env.runStore.pending?.count)
            assertTrue(env.index.deleteCalls.isEmpty())
        }

    @Test
    fun uGuard13WithoutVideoAccessVideosAreNotEmbeddedOrRemoved() =
        runTest {
            val env =
                environment(
                    photos =
                        listOf(
                            photo(1),
                            video(2, durationMs = 10_000),
                        ),
                )
            env.settings.set(AppSettings(indexVideos = true))
            env.catalog.videoAccessValue = false
            env.index.seedVideo(indexedVideo(2))
            env.seedMatchingMetadata()

            val progresses = env.runForTest()

            assertEquals(IndexPhase.DONE, progresses.last().phase)
            assertEquals(listOf("1"), env.embedder.images.map { it.bytes.decodeToString() })
            assertTrue(env.frames.opened.isEmpty())
            assertTrue(env.index.deleteCalls.isEmpty())
            assertNotNull(env.index.videoRows[MediaId(2)])
            assertEquals(
                listOf("1"),
                env.index.rows.keys
                    .map { it.value.toString() },
            )
        }

    @Test
    fun mediaStoreVersionsAreStoredOnlyAtDone() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })
            val progresses = mutableListOf<IndexProgress>()

            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                        progresses += progress
                        if (progress.phase == IndexPhase.INDEXING && progress.done == 5) {
                            throw CancellationException("stop the run")
                        }
                    }
                }
            job.join()

            assertTrue(env.runStore.versionWrites.isEmpty())
            assertEquals(emptyMap<String, String>(), env.runStore.mediaStoreVersions())
            assertTrue(progresses.none { it.phase == IndexPhase.DONE })
        }
}
