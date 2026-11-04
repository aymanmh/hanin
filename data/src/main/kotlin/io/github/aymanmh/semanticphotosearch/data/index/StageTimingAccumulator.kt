/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexStage

/** One minute of stage timings; a null median means no sample for that stage. */
data class StageTimingSnapshot(
    val readMedianMs: Double? = null,
    val embedMedianMs: Double? = null,
    val upsertMedianMs: Double? = null,
    val extractMedianMs: Double? = null,
    val framesEmbedded: Int = 0,
    val framesDropped: Int = 0,
    val framesFailed: Int = 0,
    val photos: Int = 0,
) {
    companion object {
        val EMPTY = StageTimingSnapshot()
    }
}

/**
 * Pure accumulator behind the per-stage part of the diagnostics line (patch 5.2). Durations are
 * recorded per photo; an upsert duration is divided by the batch size before it is kept, so every
 * sample is a per-photo value and the median is directly comparable with `msPerPhoto`.
 *
 * Not thread-safe: [IndexStageStats] adds the lock.
 */
class StageTimingAccumulator {
    private val readMs = ArrayList<Long>()
    private val embedMs = ArrayList<Long>()
    private val upsertMs = ArrayList<Double>()
    private val extractMs = ArrayList<Long>()
    private var framesEmbedded = 0
    private var framesDropped = 0
    private var framesFailed = 0

    fun record(
        stage: IndexStage,
        durationMs: Long,
        photosInBatch: Int = 1,
    ) {
        val duration = durationMs.coerceAtLeast(0L)
        when (stage) {
            IndexStage.READ -> {
                readMs += duration
            }

            IndexStage.EMBED -> {
                embedMs += duration
            }

            IndexStage.UPSERT -> {
                if (photosInBatch > 0) {
                    upsertMs += duration.toDouble() / photosInBatch
                }
            }

            IndexStage.EXTRACT -> {
                extractMs += duration
            }
        }
    }

    /** Rev. 4.0: counts one sampled video frame for the diagnostics line. */
    fun recordFrame(embedded: Boolean) {
        if (embedded) {
            framesEmbedded++
        } else {
            framesDropped++
        }
    }

    /** Rev. 4.0: a later frame that failed to decode. */
    fun recordFrameFailure() {
        framesFailed++
    }

    fun snapshot(): StageTimingSnapshot =
        StageTimingSnapshot(
            readMedianMs = medianOfLongs(readMs),
            embedMedianMs = medianOfLongs(embedMs),
            upsertMedianMs = median(upsertMs),
            extractMedianMs = medianOfLongs(extractMs),
            framesEmbedded = framesEmbedded,
            framesDropped = framesDropped,
            framesFailed = framesFailed,
            photos = maxOf(readMs.size, embedMs.size),
        )

    /** Returns the samples of the minute that just ended and starts a new minute. */
    fun snapshotAndReset(): StageTimingSnapshot {
        val snapshot = snapshot()
        readMs.clear()
        embedMs.clear()
        upsertMs.clear()
        extractMs.clear()
        framesEmbedded = 0
        framesDropped = 0
        framesFailed = 0
        return snapshot
    }

    private fun medianOfLongs(values: List<Long>): Double? = median(values.map { it.toDouble() })

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        } else {
            sorted[middle]
        }
    }
}
