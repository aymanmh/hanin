/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.domain.MediaId

/**
 * The Viewer's pure paging rules (U-VIEW 1–5, 9, 10). The pager works on a snapshot of the result
 * list taken when the Viewer opened; the items known to be missing are removed from what it shows.
 */
object ViewerPaging {
    /**
     * Snapshot order, without missing ids; [keep] stays in the list even if missing (it is on screen).
     * Duplicate ids are collapsed: they come from a deduplicated search result, and the pager's keys
     * must be unique.
     */
    fun visible(
        snapshot: List<ViewerItem>,
        missing: Set<MediaId>,
        keep: MediaId?,
    ): List<ViewerItem> = snapshot.filter { it.id !in missing || it.id == keep }.distinctBy { it.id }

    /**
     * Index in [visible] to show: [target] if present, else the next id after it in snapshot order,
     * else the previous one; null if [visible] is empty.
     */
    fun indexFor(
        snapshot: List<ViewerItem>,
        visible: List<ViewerItem>,
        target: MediaId,
    ): Int? {
        if (visible.isEmpty()) return null

        val direct = visible.indexOfFirst { it.id == target }
        if (direct >= 0) return direct

        val targetPosition = snapshot.indexOfFirst { it.id == target }
        if (targetPosition < 0) return null

        val visibleIds = visible.mapTo(HashSet()) { it.id }
        val next =
            snapshot
                .subList(targetPosition + 1, snapshot.size)
                .firstOrNull { it.id in visibleIds }
        if (next != null) return visible.indexOfFirst { it.id == next.id }

        val previous =
            snapshot
                .subList(0, targetPosition)
                .lastOrNull { it.id in visibleIds }
        return previous?.let { item -> visible.indexOfFirst { it.id == item.id } }
    }
}
