/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexStage
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexDiagnosticsTest {
    @Test
    fun anEmptyMinuteReportsDashesForEveryStage() {
        val line =
            IndexDiagnosticsFormat.minuteLine(
                progress = progress(),
                stages = StageTimingSnapshot.EMPTY,
                thermalStatus = 0,
                thermalHeadroom = 0.83f,
                nowMs = 1_000,
            )

        assertTrue(line.contains("readMs=- embedMs=- upsertMs=- extractMs=- framesEmbedded=0 framesDropped=0 framesFailed=0 n=0"))
        assertTrue(line.contains("msPerPhoto=651.0"))
        assertTrue(line.contains("thermal=0 headroom=0.83"))
    }

    @Test
    fun mediansAreReportedPerStage() {
        val accumulator = StageTimingAccumulator()
        listOf(200L, 240L, 400L).forEach { accumulator.record(IndexStage.READ, it) }
        listOf(400L, 402L, 500L).forEach { accumulator.record(IndexStage.EMBED, it) }
        accumulator.record(IndexStage.UPSERT, durationMs = 48, photosInBatch = 16)

        val snapshot = accumulator.snapshot()

        assertEquals(240.0, snapshot.readMedianMs!!, 0.001)
        assertEquals(402.0, snapshot.embedMedianMs!!, 0.001)
        assertEquals(3.0, snapshot.upsertMedianMs!!, 0.001)
        assertEquals(3, snapshot.photos)

        val line =
            IndexDiagnosticsFormat.minuteLine(
                progress = progress(),
                stages = snapshot,
                thermalStatus = 1,
                thermalHeadroom = 0.91f,
                nowMs = 2_000,
            )
        assertTrue(line.contains("readMs=240.0 embedMs=402.0 upsertMs=3.0 extractMs=- framesEmbedded=0 framesDropped=0 framesFailed=0 n=3"))
    }

    @Test
    fun upsertTimeIsAttributedPerPhotoAndBelongsToOneMinute() {
        val accumulator = StageTimingAccumulator()
        accumulator.record(IndexStage.UPSERT, durationMs = 160, photosInBatch = 16)
        accumulator.record(IndexStage.UPSERT, durationMs = 64, photosInBatch = 16)

        assertEquals(7.0, accumulator.snapshot().upsertMedianMs!!, 0.001)

        val firstMinute = accumulator.snapshotAndReset()
        assertEquals(7.0, firstMinute.upsertMedianMs!!, 0.001)
        assertEquals(0, firstMinute.photos)

        val nextMinute = accumulator.snapshot()
        assertNull(nextMinute.upsertMedianMs)
        assertNull(nextMinute.readMedianMs)
        assertEquals(0, nextMinute.photos)
    }

    @Test
    fun uDiagFramesEmbeddedDroppedAndTheExtractMedianAppearInTheMinuteLine() {
        val accumulator = StageTimingAccumulator()
        listOf(70L, 90L, 110L).forEach { accumulator.record(IndexStage.EXTRACT, it) }
        accumulator.recordFrame(embedded = true)
        accumulator.recordFrame(embedded = true)
        accumulator.recordFrame(embedded = false)
        accumulator.recordFrameFailure()

        val snapshot = accumulator.snapshot()

        assertEquals(90.0, snapshot.extractMedianMs!!, 0.001)
        assertEquals(2, snapshot.framesEmbedded)
        assertEquals(1, snapshot.framesDropped)
        assertEquals(1, snapshot.framesFailed)
        val line =
            IndexDiagnosticsFormat.minuteLine(
                progress = progress(),
                stages = snapshot,
                thermalStatus = 0,
                thermalHeadroom = 0.8f,
                nowMs = 3_000,
            )
        assertTrue(line.contains("extractMs=90.0 framesEmbedded=2 framesDropped=1 framesFailed=1"))
    }

    @Test
    fun aPauseOrResumeWritesExactlyOneLinePerChange() {
        val log = PauseTransitionLog()

        assertTrue(log.changed(emptySet()))
        assertEquals(
            "t=1000 phase=INDEXING reasons=- done=0/10 restart=true",
            IndexDiagnosticsFormat.pauseLine(
                reasons = emptySet(),
                done = 0,
                total = 10,
                nowMs = 1_000,
                restart = true,
            ),
        )

        assertFalse(log.changed(emptySet()))

        assertTrue(log.changed(setOf(PauseReason.THERMAL)))
        assertEquals(
            "t=2000 phase=PAUSED reasons=THERMAL done=7/10",
            IndexDiagnosticsFormat.pauseLine(
                reasons = setOf(PauseReason.THERMAL),
                done = 7,
                total = 10,
                nowMs = 2_000,
            ),
        )

        assertFalse(log.changed(setOf(PauseReason.THERMAL)))

        assertTrue(log.changed(setOf(PauseReason.THERMAL, PauseReason.USER)))
        assertEquals(
            "t=3000 phase=PAUSED reasons=USER,THERMAL done=7/10",
            IndexDiagnosticsFormat.pauseLine(
                reasons = setOf(PauseReason.THERMAL, PauseReason.USER),
                done = 7,
                total = 10,
                nowMs = 3_000,
            ),
        )

        assertTrue(log.changed(emptySet()))
        assertEquals(
            "t=4000 phase=INDEXING reasons=- done=7/10",
            IndexDiagnosticsFormat.pauseLine(
                reasons = emptySet(),
                done = 7,
                total = 10,
                nowMs = 4_000,
            ),
        )
    }

    @Test
    fun linesCarryOnlyCountsStageTimesThermalValuesAndReasons() {
        val minute =
            IndexDiagnosticsFormat.minuteLine(
                progress = progress(),
                stages = StageTimingSnapshot(readMedianMs = 240.0, embedMedianMs = 402.0, upsertMedianMs = 4.0, photos = 103),
                thermalStatus = 1,
                thermalHeadroom = 0.88f,
                nowMs = 1_700_000_000_000,
            )
        val pause =
            IndexDiagnosticsFormat.pauseLine(
                reasons = setOf(PauseReason.LOW_BATTERY),
                done = 42,
                total = 100,
                nowMs = 1_700_000_000_000,
            )

        assertEquals(
            setOf(
                "t",
                "phase",
                "backend",
                "done",
                "skipped",
                "msPerPhoto",
                "readMs",
                "embedMs",
                "upsertMs",
                "extractMs",
                "framesEmbedded",
                "framesDropped",
                "framesFailed",
                "n",
                "thermal",
                "headroom",
            ),
            minute.keys(),
        )
        assertEquals(setOf("t", "phase", "reasons", "done"), pause.keys())

        for (line in listOf(minute, pause)) {
            assertFalse(line.contains("/storage"))
            assertFalse(line.contains("content://"))
            assertFalse(line.contains(".jpg"))
            assertFalse(line.contains("IMG"))
            assertFalse(line.contains("DCIM"))
        }
    }

    private fun String.keys(): Set<String> = split(' ').map { it.substringBefore('=') }.toSet()

    private fun progress(
        phase: IndexPhase = IndexPhase.INDEXING,
        done: Int = 42,
        total: Int = 100,
        skipped: Int = 3,
    ): IndexProgress =
        IndexProgress(
            phase = phase,
            done = done,
            total = total,
            skipped = skipped,
            backend = BackendKind.GPU,
            msPerPhoto = 651.0f,
            eta = Eta.Unknown,
            pause = null,
            abort = null,
        )
}
