/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** The three timed steps of one indexed photo (`spec.md` §7, patch 5.2). */
enum class IndexStage {
    /** `MediaCatalog.readImage`: read, decode, resize and JPEG encode. */
    READ,

    /** `Embedder.embedImage`. */
    EMBED,

    /** One batch `VectorIndex.upsert`, attributed per photo. */
    UPSERT,

    /** Rev. 4.0: open + frame extraction + hash, per sampled video frame. */
    EXTRACT,
}

/**
 * Sink for the per-photo stage timings that [RunIndexing] takes with the injected clock. The
 * implementation in `:data` keeps one minute of samples for the diagnostics line; [RunIndexing]
 * only reports durations and never reads them back.
 *
 * [photosInBatch] is the number of photos covered by an [IndexStage.UPSERT] duration; the other
 * stages are always one photo.
 */
interface StageTimings {
    fun record(
        stage: IndexStage,
        durationMs: Long,
        photosInBatch: Int = 1,
    )

    /**
     * Rev. 4.0: counts one sampled video frame for the diagnostics line. A dropped near-duplicate
     * is one of these. The default keeps test sinks and the no-op sink source-compatible.
     */
    fun recordFrame(embedded: Boolean) = Unit

    /** Rev. 4.0: a later frame that failed to decode and was left out of its video. */
    fun recordFrameFailure() = Unit

    companion object {
        /** Used by tests and by the default argument; records nothing. */
        val NONE: StageTimings =
            object : StageTimings {
                override fun record(
                    stage: IndexStage,
                    durationMs: Long,
                    photosInBatch: Int,
                ) = Unit
            }
    }
}
