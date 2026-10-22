/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlin.math.roundToLong

object EtaEstimator {
    private const val MIN_SAMPLES_PHOTOS = 20
    private const val RANGE_PHASE_MS = 10 * 60 * 1000L
    private const val ROLLING_WINDOW_MS = 5 * 60 * 1000L
    private const val RANGE_FACTOR = 2.0

    /**
     * All times are ACTIVE indexing time since the run started (paused time excluded);
     * RunIndexing keeps that clock. An implicit RateSample(0, 0) at run start always exists.
     * Rules, applied in this order (the first that matches wins):
     * 1. remaining == 0 -> Single(0).
     * 2. latest photosDone < MIN_SAMPLES_PHOTOS -> Unknown (in either phase).
     * 3. no rate can be computed (latest atMs == 0) -> Unknown.
     * 4. elapsedMs < RANGE_PHASE_MS -> rate over all samples; Range(t, t * RANGE_FACTOR).
     * 5. otherwise -> rate over the samples inside the last ROLLING_WINDOW_MS; if fewer than two
     *    samples fall inside it, the two most recent samples; Single(t). A sparse window falls
     *    back as stated and never produces Unknown on its own.
     * Rate between two samples = Δphotos / Δms. If Δms == 0 or Δphotos == 0 over the chosen
     * samples, use the overall rate (latest photosDone / latest atMs), which rules 2–3 guarantee
     * is defined and positive. t = remaining / rate, rounded to whole ms.
     * The estimator never reads a clock; pause handling is RunIndexing's (tested in U-RUN 9).
     */
    fun estimate(
        remaining: Int,
        samples: List<RateSample>,
        elapsedMs: Long,
    ): Eta {
        if (remaining <= 0) return Eta.Single(0)

        val allSamples = withImplicitStart(samples)
        val latest = allSamples.last()
        if (latest.photosDone < MIN_SAMPLES_PHOTOS) return Eta.Unknown
        if (latest.atMs <= 0) return Eta.Unknown

        if (elapsedMs < RANGE_PHASE_MS) {
            val rate = rate(allSamples) ?: overallRate(allSamples) ?: return Eta.Unknown
            val minMs = (remaining / rate).roundToLong()
            val maxMs = (minMs * RANGE_FACTOR).roundToLong()
            return Eta.Range(minMs = minMs, maxMs = maxMs)
        }

        val windowStart = elapsedMs - ROLLING_WINDOW_MS
        val inWindow = allSamples.filter { it.atMs >= windowStart }
        val chosen = if (inWindow.size >= 2) inWindow else allSamples.takeLast(2)
        val rate = rate(chosen) ?: overallRate(allSamples) ?: return Eta.Unknown
        return Eta.Single((remaining / rate).roundToLong())
    }

    private fun withImplicitStart(samples: List<RateSample>): List<RateSample> {
        val start = RateSample(atMs = 0, photosDone = 0)
        return if (samples.firstOrNull() == start) samples else listOf(start) + samples
    }

    private fun rate(samples: List<RateSample>): Double? {
        if (samples.size < 2) return null
        val first = samples.first()
        val last = samples.last()
        val durationMs = last.atMs - first.atMs
        val photosDone = last.photosDone - first.photosDone
        if (durationMs <= 0 || photosDone <= 0) return null
        return photosDone.toDouble() / durationMs.toDouble()
    }

    private fun overallRate(samples: List<RateSample>): Double? {
        val latest = samples.lastOrNull() ?: return null
        if (latest.atMs <= 0 || latest.photosDone <= 0) return null
        return latest.photosDone.toDouble() / latest.atMs.toDouble()
    }
}

data class RateSample(
    val atMs: Long,
    val photosDone: Int,
)

sealed interface Eta {
    data object Unknown : Eta

    data class Range(
        val minMs: Long,
        val maxMs: Long,
    ) : Eta

    data class Single(
        val ms: Long,
    ) : Eta
}
