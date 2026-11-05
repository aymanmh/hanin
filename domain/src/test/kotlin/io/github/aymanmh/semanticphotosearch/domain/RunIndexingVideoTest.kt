/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVideoFrameSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-RUN 15-24: the video path of [RunIndexing]. */
class RunIndexingVideoTest {
    @Test
    fun uRun15AVideosFramesAndRowAreWrittenInOneUpsertVideoAfterItsLastFrame() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 10_000)))
            env.seedMatchingMetadata()
            env.frames.script(1, FakeVideoFrameSource.VideoScript())

            val progresses = env.runForTest()

            val written = env.index.upsertVideoCalls.single()
            assertEquals(MediaId(1), written.id)
            assertEquals(FrameSampler.times(10_000), written.frames.map { it.timeMs })
            assertEquals(2, env.frames.frameTimes.size)
            assertEquals(IndexPhase.DONE, progresses.last().phase)
            assertTrue(written.id in env.frames.closed)
        }

    @Test
    fun uRun16ANearDuplicateFrameIsNotEmbeddedAndCountsAsDone() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            val same = luma(darkLeft = true)
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(
                    frames =
                        listOf(
                            FakeVideoFrameSource.FrameSpec(luma = same),
                            FakeVideoFrameSource.FrameSpec(luma = same.copyOf()),
                            FakeVideoFrameSource.FrameSpec(luma = luma(darkLeft = false)),
                        ),
                ),
            )

            val progresses = env.runForTest()

            assertEquals(2, env.embedder.embedCalls)
            assertEquals(
                2,
                env.index.upsertVideoCalls
                    .single()
                    .frames.size,
            )
            assertTrue(progresses.any { it.kind == MediaKind.VIDEO && it.done == 2 })
            assertEquals(3, progresses.last().done)
            assertEquals(3, progresses.last().total)
        }

    @Test
    fun uRun17TheFirstFrameIsAlwaysKeptEvenWhenEveryFrameIsIdentical() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            val same = luma(darkLeft = true)
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(
                    frames = List(3) { FakeVideoFrameSource.FrameSpec(luma = same.copyOf()) },
                ),
            )

            env.runForTest()

            assertEquals(1, env.embedder.embedCalls)
            assertEquals(
                1,
                env.index.upsertVideoCalls
                    .single()
                    .frames.size,
            )
        }

    @Test
    fun uRun18APartialPhotoBatchIsUpsertedBeforeTheFirstVideo() =
        runTest {
            val env = environment(photos = listOf(photo(1), video(2, durationMs = 5_000)))
            env.seedMatchingMetadata()
            env.index.events = mutableListOf()

            env.runForTest()

            assertEquals(listOf("upsert", "upsertVideo"), env.index.events)
            assertEquals(
                listOf(1L),
                env.index.upsertCalls
                    .single()
                    .map { it.id.value },
            )
        }

    @Test
    fun uRun19CancellationInTheMiddleOfAVideoLeavesEarlierVideosAndWritesNothingForIt() =
        runTest {
            val env =
                environment(
                    photos =
                        listOf(
                            video(1, durationMs = 15_000, dateTakenMs = 2_000),
                            video(2, durationMs = 15_000, dateTakenMs = 1_000),
                        ),
                )
            env.seedMatchingMetadata()
            var cancelled = false
            env.frames.beforeFrame = { id, _, call ->
                if (id == MediaId(2) && call == 1 && !cancelled) {
                    cancelled = true
                    throw CancellationException("stop mid-video")
                }
            }

            val failure = runCatching { env.runForTest() }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            assertEquals(listOf(MediaId(1)), env.index.upsertVideoCalls.map { it.id })
            assertEquals(setOf(MediaId(1)), env.index.videoRows.keys)
            assertTrue(MediaId(2) in env.frames.closed)
        }

    @Test
    fun uRun20APauseInTheMiddleOfAVideoKeepsItsFramesAndWritesOneUpsertVideoAfterResume() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.embedder.afterEmbed = {
                if (env.embedder.embedCalls == 1) env.pauses.set(setOf(PauseReason.USER))
            }
            val paused = CompletableDeferred<Unit>()
            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                        if (progress.phase == IndexPhase.PAUSED) paused.complete(Unit)
                    }
                }

            paused.await()
            assertEquals(1, env.embedder.embedCalls)
            assertEquals(0, env.index.upsertVideoCalls.size)

            env.pauses.set(emptySet())
            job.join()

            val written = env.index.upsertVideoCalls.single()
            assertEquals(3, written.frames.size)
            assertEquals(
                3,
                written.frames
                    .map { it.timeMs }
                    .distinct()
                    .size,
            )
        }

    @Test
    fun uRun21ALaterFrameThatFailsToDecodeIsLeftOutAndTheVideoIsStillIndexed() =
        runTest {
            val stages = RecordingStageTimings()
            val env = environment(photos = listOf(video(1, durationMs = 15_000)), stageTimings = stages)
            env.seedMatchingMetadata()
            val same = luma(darkLeft = true)
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(
                    frames =
                        listOf(
                            FakeVideoFrameSource.FrameSpec(luma = same),
                            FakeVideoFrameSource.FrameSpec(failure = ImageDecodeException("bad frame")),
                            FakeVideoFrameSource.FrameSpec(luma = luma(darkLeft = false)),
                        ),
                ),
            )

            env.runForTest()

            val written = env.index.upsertVideoCalls.single()
            assertEquals(2, written.frames.size)
            assertEquals(listOf(2_500L, 12_500L), written.frames.map { it.timeMs })
            assertEquals(1, stages.framesFailed)
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun uRun21AFirstFrameThatFailsToDecodeRecordsDecodeAndDoesNotIndexTheVideo() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(
                    frames = listOf(FakeVideoFrameSource.FrameSpec(failure = ImageDecodeException("bad first frame"))),
                ),
            )

            val progresses = env.runForTest()

            assertEquals(FailureReason.DECODE, env.failureLog.entries[MediaId(1)]?.reason)
            assertTrue(env.index.upsertVideoCalls.isEmpty())
            assertTrue(env.index.videoRows.isEmpty())
            assertEquals(3, progresses.last().done)
            assertEquals(3, progresses.last().total)
            assertTrue(MediaId(1) in env.frames.closed)
        }

    @Test
    fun uRun21AnOpenDecodeFailureRecordsDecodeForTheVideo() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(openFailure = ImageDecodeException("no track")),
            )

            val progresses = env.runForTest()

            assertEquals(FailureReason.DECODE, env.failureLog.entries[MediaId(1)]?.reason)
            assertTrue(env.index.upsertVideoCalls.isEmpty())
            assertEquals(3, progresses.last().done)
            assertEquals(3, progresses.last().total)
        }

    @Test
    fun uRun25AVideoWithZeroDecodableFramesIsSkippedImmediatelyAndStoresNothing() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.frames.script(1, FakeVideoFrameSource.VideoScript(noFrames = true))

            val progresses = env.runForTest()

            // 13.4 C: one failure row at the skip threshold, visible now, not after three runs.
            assertEquals(FailureReason.DECODE, env.failureLog.entries[MediaId(1)]?.reason)
            assertEquals(FailureLog.MAX_ATTEMPTS, env.failureLog.entries[MediaId(1)]?.attempts)
            assertEquals(setOf(MediaId(1)), env.failureLog.skipped().keys)
            assertEquals(1, progresses.last().skipped)
            assertTrue(env.index.upsertVideoCalls.isEmpty())
            assertTrue(env.index.videoRows.isEmpty())
            assertTrue(MediaId(1) in env.frames.closed)
        }

    @Test
    fun uRun26APartiallyDecodableVideoKeepsTheFramesItGot() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(
                    frames =
                        listOf(
                            FakeVideoFrameSource.FrameSpec(luma = luma(darkLeft = true)),
                            FakeVideoFrameSource.FrameSpec(failure = ImageDecodeException("bad middle frame")),
                            FakeVideoFrameSource.FrameSpec(luma = luma(darkLeft = false)),
                        ),
                ),
            )

            env.runForTest()

            val written = env.index.upsertVideoCalls.single()
            assertEquals(2, written.frames.size)
            assertEquals(listOf(2_500L, 12_500L), written.frames.map { it.timeMs })
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun uRun21AnEmbedFailureRecordsEmbedAndDiscardsTheVideo() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.embedder.embedFailure = { IllegalStateException("embed failed") }

            env.runForTest()

            assertEquals(FailureReason.EMBED, env.failureLog.entries[MediaId(1)]?.reason)
            assertTrue(env.index.upsertVideoCalls.isEmpty())
            assertTrue(MediaId(1) in env.frames.closed)
        }

    @Test
    fun uRun21AFrameCancellationIsNeverRecorded() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.frames.beforeFrame = { _, _, call ->
                if (call == 1) throw CancellationException("stop")
            }

            val failure = runCatching { env.runForTest() }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            assertTrue(env.failureLog.recorded.isEmpty())
            assertTrue(env.index.upsertVideoCalls.isEmpty())
            assertTrue(MediaId(1) in env.frames.closed)
        }

    @Test
    fun uRun22AZeroDurationVideoRecordsDecodeWithoutOpeningIt() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 0)))
            env.seedMatchingMetadata()

            val progresses = env.runForTest()

            assertEquals(FailureReason.DECODE, env.failureLog.entries[MediaId(1)]?.reason)
            assertTrue(env.frames.opened.isEmpty())
            assertTrue(env.index.upsertVideoCalls.isEmpty())
            assertEquals(1, progresses.last().done)
            assertEquals(1, progresses.last().total)
        }

    @Test
    fun uRun23ProgressUsesWorkUnitsAndSwitchesKindAtTheBoundary() =
        runTest {
            val env =
                environment(
                    photos =
                        listOf(
                            photo(1),
                            photo(2),
                            video(3, durationMs = 60_000),
                        ),
                )
            env.seedMatchingMetadata()

            val progresses = env.runForTest()

            val lastPhoto =
                progresses.last { it.phase == IndexPhase.INDEXING && it.kind == MediaKind.PHOTO }
            assertEquals(2, lastPhoto.photosDone)
            assertEquals(2, lastPhoto.photosTotal)
            assertEquals(1, lastPhoto.videosTotal)

            val videoPart =
                progresses.first { it.phase == IndexPhase.INDEXING && it.kind == MediaKind.VIDEO }
            assertEquals(2, videoPart.photosDone)
            assertEquals(2, videoPart.photosTotal)
            assertEquals(0, videoPart.videosDone)
            assertEquals(1, videoPart.videosTotal)

            val last = progresses.last()
            assertEquals(IndexPhase.DONE, last.phase)
            assertEquals(null, last.kind)
            assertEquals(14, last.total)
            assertEquals(14, last.done)
            assertEquals(2, last.photosDone)
            assertEquals(1, last.videosDone)
        }

    @Test
    fun uRun24TheReaderIsClosedWhenTheVideoFails() =
        runTest {
            val env = environment(photos = listOf(video(1, durationMs = 15_000)))
            env.seedMatchingMetadata()
            env.frames.script(
                1,
                FakeVideoFrameSource.VideoScript(
                    frames = listOf(FakeVideoFrameSource.FrameSpec(failure = java.io.IOException("read failed"))),
                ),
            )

            env.runForTest()

            assertEquals(FailureReason.IO, env.failureLog.entries[MediaId(1)]?.reason)
            assertTrue(MediaId(1) in env.frames.opened)
            assertTrue(MediaId(1) in env.frames.closed)
        }

    private class RecordingStageTimings : StageTimings {
        var framesFailed: Int = 0

        override fun record(
            stage: IndexStage,
            durationMs: Long,
            photosInBatch: Int,
        ) = Unit

        override fun recordFrame(embedded: Boolean) = Unit

        override fun recordFrameFailure() {
            framesFailed++
        }
    }

    private fun luma(darkLeft: Boolean): ByteArray =
        ByteArray(72) { index ->
            val column = index % 9
            val bright = if (darkLeft) column >= 4 else column < 4
            if (bright) 200.toByte() else 20.toByte()
        }
}
