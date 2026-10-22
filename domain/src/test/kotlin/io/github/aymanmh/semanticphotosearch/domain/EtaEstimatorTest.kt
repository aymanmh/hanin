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
