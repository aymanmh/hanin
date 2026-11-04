/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaEstimatorTest {
    @Test
    fun fewerThanTwentyPhotosMeasuredIsUnknownInBothPhases() {
        val samples =
            listOf(
                RateSample(atMs = 0, photosDone = 0),
                RateSample(atMs = 60_000, photosDone = 19),
            )

        assertEquals(
            Eta.Unknown,
            EtaEstimator.estimate(remaining = 100, samples = samples, elapsedMs = 60_000),
        )
        assertEquals(
            Eta.Unknown,
            EtaEstimator.estimate(remaining = 100, samples = samples, elapsedMs = 900_000),
        )
    }

    @Test
    fun beforeTenMinutesTheEstimateIsARange() {
        val samples =
            listOf(
                RateSample(atMs = 0, photosDone = 0),
                RateSample(atMs = 60_000, photosDone = 30),
            )

        assertEquals(
            Eta.Range(minMs = 60_000, maxMs = 120_000),
            EtaEstimator.estimate(remaining = 30, samples = samples, elapsedMs = 60_000),
        )
    }

    @Test
    fun afterTenMinutesOnlyTheLastFiveMinutesAreUsed() {
        val samples =
            listOf(
                RateSample(atMs = 0, photosDone = 0),
                RateSample(atMs = 60_000, photosDone = 1_000), // old, fast
                RateSample(atMs = 600_000, photosDone = 1_100),
                RateSample(atMs = 900_000, photosDone = 1_200),
            )

        assertEquals(
            Eta.Single(ms = 300_000),
            EtaEstimator.estimate(remaining = 100, samples = samples, elapsedMs = 900_000),
        )
    }

    @Test
    fun zeroRemainingIsAFinalZero() {
        assertEquals(
            Eta.Single(ms = 0),
            EtaEstimator.estimate(remaining = 0, samples = emptyList(), elapsedMs = 0),
        )
    }

    @Test
    fun afterTenMinutesWithNoRecentSampleUsesTheTwoMostRecent() {
        val samples =
            listOf(
                RateSample(atMs = 0, photosDone = 0),
                RateSample(atMs = 60_000, photosDone = 100),
                RateSample(atMs = 120_000, photosDone = 200),
            )

        val eta = EtaEstimator.estimate(remaining = 100, samples = samples, elapsedMs = 900_000)

        assertEquals(Eta.Single(ms = 60_000), eta)
        assertTrue(eta is Eta.Single)
    }

    @Test
    fun zeroProgressInTheWindowUsesTheOverallRate() {
        val samples =
            listOf(
                RateSample(atMs = 0, photosDone = 0),
                RateSample(atMs = 60_000, photosDone = 100),
                RateSample(atMs = 600_000, photosDone = 100),
                RateSample(atMs = 900_000, photosDone = 100),
            )

        assertEquals(
            Eta.Single(ms = 900_000),
            EtaEstimator.estimate(remaining = 100, samples = samples, elapsedMs = 900_000),
        )
    }

    @Test
    fun uEta8TheVideoEstimateIsWorkUnitsTimesPointNineSecondsAsARange() {
        // 100 one-minute videos = 12 frames each = 1,200 work units. 1,200 × 0.9 s = 18 min;
        // the range goes up to 2x, i.e. 36 min.
        val videos =
            List(100) { index ->
                MediaItem(
                    id = MediaId(index + 1L),
                    kind = MediaKind.VIDEO,
                    volume = "external_primary",
                    displayName = "video_$index.mp4",
                    bucketId = 1L,
                    bucketName = "Camera",
                    dateTakenMs = index.toLong(),
                    generationModified = 1L,
                    mimeType = "video/mp4",
                    sizeBytes = 1_000L,
                    width = 1920,
                    height = 1080,
                    durationMs = 60_000L,
                )
            }

        assertEquals(
            Eta.Range(minMs = 1_080_000L, maxMs = 2_160_000L),
            VideoIndexEstimate.range(videos),
        )
        assertEquals(Eta.Range(minMs = 0L, maxMs = 0L), VideoIndexEstimate.range(emptyList()))
    }

    @Test
    fun latestAtZeroIsUnknownWhenEnoughPhotosAreMeasured() {
        val samples =
            listOf(
                RateSample(atMs = 0, photosDone = 0),
                RateSample(atMs = 0, photosDone = 30),
            )

        assertEquals(
            Eta.Unknown,
            EtaEstimator.estimate(remaining = 100, samples = samples, elapsedMs = 900_000),
        )
    }
}
