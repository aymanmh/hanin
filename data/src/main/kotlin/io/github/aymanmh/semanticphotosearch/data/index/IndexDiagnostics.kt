/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import java.io.File

/**
 * Per-minute bulk-index diagnostics (`:data`). The Android implementation appends one line a
 * minute with the per-stage medians, ms/photo, thermal status and headroom, plus one line per
 * pause/resume transition; the dev tools show and export the tail.
 */
interface IndexDiagnostics {
    suspend fun record(progress: IndexProgress)

    /** One line when the active pause set changes; counts come from the latest progress. */
    suspend fun recordPause(
        reasons: Set<PauseReason>,
        done: Int,
        total: Int,
    )

    suspend fun recentLines(limit: Int = 20): List<String>

    /** Snapshot of the current log, ready to share. Null when there is nothing to export. */
    suspend fun exportFile(): File?
}
