/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** The three timed steps of one indexed photo (`spec.md` §7, patch 5.2). */
enum class IndexStage {
    /** `PhotoCatalog.readImage`: read, decode, resize and JPEG encode. */
    READ,

    /** `Embedder.embedImage`. */
    EMBED,

    /** One batch `VectorIndex.upsert`, attributed per photo. */
    UPSERT,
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
