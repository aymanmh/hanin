/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexingControl
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorIndex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-VSET: the on/off rules of `SetVideoIndexing` (`code-contracts.md` §1.9). */
class SetVideoIndexingTest {
    private val events = mutableListOf<String>()
    private val vectorIndex = FakeVectorIndex()
    private val settings = FakeSettingsRepository()
    private val indexing = FakeIndexingControl(events)
    private val setVideoIndexing = SetVideoIndexing(vectorIndex, settings, indexing)

    init {
        vectorIndex.events = events
        settings.events = events
    }

    @Test
    fun uVset1TurningOffDeletesInsideWithIndexingStoppedAndRequestsNothing() =
        runTest {
            settings.set(AppSettings(indexVideos = true))
            vectorIndex.seedVideo(video(1))

            setVideoIndexing(false)

            assertEquals(
                listOf("stop:start", "deleteAllVideos", "settings", "stop:end"),
                events,
            )
            assertEquals(1, vectorIndex.deleteAllVideosCalls)
            assertTrue(vectorIndex.videoRows.isEmpty())
            assertFalse(settings.settings.first().indexVideos)
            assertEquals(0, indexing.stopDepth)
            assertTrue(indexing.requests.isEmpty())
        }

    @Test
    fun uVset2TurningOnWritesTheSettingThenRequestsAnAppOpen() =
        runTest {
            setVideoIndexing(true)

            assertTrue(settings.settings.first().indexVideos)
            assertEquals(listOf(IndexTrigger.APP_OPEN), indexing.requests)
            assertEquals(listOf("settings", "request:APP_OPEN"), events)
            assertEquals(0, vectorIndex.deleteAllVideosCalls)
        }

    @Test
    fun uVset3TheRunStopsBeforeTheVideoIndexIsDeletedAndNoUpsertFollows() =
        runTest {
            settings.set(AppSettings(indexVideos = true))
            vectorIndex.seedVideo(video(1))
            var stoppedWhenDeleted = false
            vectorIndex.onDeleteAllVideos = {
                stoppedWhenDeleted = indexing.stopDepth == 1
                // A run that was still active would write here; the use case must have stopped it.
                assertTrue(vectorIndex.upsertVideoCalls.isEmpty())
            }

            setVideoIndexing(false)

            assertTrue(stoppedWhenDeleted)
            assertTrue(vectorIndex.upsertVideoCalls.isEmpty())
            assertTrue(vectorIndex.videoRows.isEmpty())
            assertTrue(events.indexOf("deleteAllVideos") > events.indexOf("stop:start"))
            assertTrue(events.indexOf("stop:end") > events.indexOf("deleteAllVideos"))
        }

    @Test
    fun uVset4OffAfterCompleteIndexingLeavesNoVideoPending() =
        runTest {
            settings.set(AppSettings(indexVideos = true))
            vectorIndex.seedVideo(video(1))
            // Complete indexing with both kinds eligible and every item indexed.
            val counts = EligibleCounts(photos = 10, videos = 2)
            assertEquals(2, counts.pending(indexVideos = true, indexed = 10, skipped = 0))

            setVideoIndexing(false)

            assertTrue(vectorIndex.videoRows.isEmpty())
            // The videos are gone and the off scope counts photos only, so nothing is pending —
            // no indexing run is needed to correct the badge.
            assertEquals(0, counts.pending(indexVideos = false, indexed = 10, skipped = 0))
        }

    private fun video(id: Long): IndexedVideo =
        IndexedVideo(
            id = MediaId(id),
            volume = "external_primary",
            generationModified = 1L,
            dateTakenMs = id * 1_000L,
            bucketId = 1L,
            displayName = "video_$id.mp4",
            durationMs = 60_000L,
            frames =
                listOf(
                    IndexedFrame(
                        timeMs = 2_500L,
                        embedding = Embedding.of(FloatArray(768) { 0.1f }),
                        backend = BackendKind.CPU,
                    ),
                ),
        )
}
