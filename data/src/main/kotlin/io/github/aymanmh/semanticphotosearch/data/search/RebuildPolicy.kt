/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.search

/** Decides whether a stale cache may rebuild, including the bulk-mode 20 s cooldown. */
class RebuildPolicy(
    private val bulkIntervalMs: Long = BULK_REBUILD_INTERVAL_MS,
) {
    fun shouldRebuild(
        nowMs: Long,
        lastRebuildMs: Long,
        bulk: Boolean,
        hasSnapshot: Boolean,
    ): Boolean {
        if (!hasSnapshot) return true
        if (!bulk) return true
        if (lastRebuildMs <= 0L) return true
        return nowMs - lastRebuildMs >= bulkIntervalMs
    }

    companion object {
        const val BULK_REBUILD_INTERVAL_MS = 20_000L
    }
}
