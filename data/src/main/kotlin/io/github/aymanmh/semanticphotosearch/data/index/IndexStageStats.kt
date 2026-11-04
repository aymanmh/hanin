/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexStage
import io.github.aymanmh.semanticphotosearch.domain.StageTimings
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The run's stage timings, shared by `RunIndexing` (writer) and the diagnostics line (reader).
 * The accumulator is reset whenever a minute line is written.
 */
@Singleton
class IndexStageStats
    @Inject
    constructor() : StageTimings {
        private val lock = Any()
        private val accumulator = StageTimingAccumulator()

        override fun record(
            stage: IndexStage,
            durationMs: Long,
            photosInBatch: Int,
        ) {
            synchronized(lock) {
                accumulator.record(stage, durationMs, photosInBatch)
            }
        }

        override fun recordFrame(embedded: Boolean) {
            synchronized(lock) {
                accumulator.recordFrame(embedded)
            }
        }

        override fun recordFrameFailure() {
            synchronized(lock) {
                accumulator.recordFrameFailure()
            }
        }

        fun snapshotAndReset(): StageTimingSnapshot =
            synchronized(lock) {
                accumulator.snapshotAndReset()
            }
    }
