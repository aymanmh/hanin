/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.PAUSE_PRIORITY
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import java.util.Locale

/**
 * The diagnostics lines (patch 5.2), kept pure so their format and privacy rules are unit-tested.
 *
 * Per-minute line: counts, stage medians and thermal values only. Pause/resume line: the pause
 * reason names, the counts and (on the first line after a process restart) `restart=true`.
 * Neither line ever receives or prints a media ID, name or path.
 */
object IndexDiagnosticsFormat {
    fun minuteLine(
        progress: IndexProgress,
        stages: StageTimingSnapshot,
        thermalStatus: Int,
        thermalHeadroom: Float,
        nowMs: Long,
        restart: Boolean = false,
    ): String =
        buildString {
            append("t=").append(nowMs)
            append(" phase=").append(progress.phase.name)
            append(" backend=").append(progress.backend?.name ?: "-")
            append(" done=").append(progress.done).append('/').append(progress.total)
            append(" skipped=").append(progress.skipped)
            append(" msPerPhoto=").append(progress.msPerPhoto?.let { millis(it) } ?: "-")
            append(" readMs=").append(stages.readMedianMs?.let { millis(it) } ?: "-")
            append(" embedMs=").append(stages.embedMedianMs?.let { millis(it) } ?: "-")
            append(" upsertMs=").append(stages.upsertMedianMs?.let { millis(it) } ?: "-")
            append(" extractMs=").append(stages.extractMedianMs?.let { millis(it) } ?: "-")
            append(" framesEmbedded=").append(stages.framesEmbedded)
            append(" framesDropped=").append(stages.framesDropped)
            append(" framesFailed=").append(stages.framesFailed)
            append(" n=").append(stages.photos)
            append(" thermal=").append(thermalStatus)
            append(" headroom=").append(if (thermalHeadroom.isNaN()) "-" else decimal(thermalHeadroom))
            if (restart) append(" restart=true")
        }

    fun pauseLine(
        reasons: Set<PauseReason>,
        done: Int,
        total: Int,
        nowMs: Long,
        restart: Boolean = false,
    ): String =
        buildString {
            append("t=").append(nowMs)
            append(" phase=").append(if (reasons.isEmpty()) IndexPhase.INDEXING.name else IndexPhase.PAUSED.name)
            append(" reasons=").append(reasonList(reasons))
            append(" done=").append(done).append('/').append(total)
            if (restart) append(" restart=true")
        }

    /** Enum names in display order; `-` when nothing is paused. */
    fun reasonList(reasons: Set<PauseReason>): String {
        if (reasons.isEmpty()) return "-"
        return PAUSE_PRIORITY
            .filter { it in reasons }
            .joinToString(",") { it.name }
    }

    private fun millis(value: Number): String = String.format(Locale.US, "%.1f", value.toDouble())

    private fun decimal(value: Float): String = String.format(Locale.US, "%.2f", value)
}

/**
 * Decides whether a set of active [PauseReason]s is new. The coordinator keeps one instance per
 * index run, so the first observation of a run is a change (the run-start line) and a repeated
 * set produces nothing.
 */
class PauseTransitionLog {
    private var last: Set<PauseReason>? = null

    fun changed(reasons: Set<PauseReason>): Boolean {
        if (last == reasons) return false
        last = reasons.toSet()
        return true
    }
}
