/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.SkippedPhoto

/** One row on the Skipped screen; the kind drives the tile badge and the wording. */
data class SkippedMediaRow(
    val id: MediaId,
    val kind: MediaKind,
    val displayName: String,
    val volume: String,
    val durationMs: Long,
)

/**
 * The one rule behind the Home skipped count and the Skipped screen rows (13.4 C): a failure row
 * is shown only while its item is still exposed by the catalog, and videos are shown only while
 * video indexing is on and the catalog exposes them. Both surfaces therefore always agree.
 */
internal fun skippedMediaRows(
    skipped: Map<MediaId, SkippedPhoto>,
    media: Collection<MediaItem>,
    videoAware: Boolean,
): List<SkippedMediaRow> {
    if (skipped.isEmpty()) return emptyList()
    val byId = media.associateBy { it.id }
    return skipped.keys
        .mapNotNull { id ->
            val item = byId[id] ?: return@mapNotNull null
            if (item.kind == MediaKind.VIDEO && !videoAware) return@mapNotNull null
            SkippedMediaRow(
                id = item.id,
                kind = item.kind,
                displayName = item.displayName,
                volume = item.volume,
                durationMs = item.durationMs,
            )
        }.sortedWith(
            compareBy<SkippedMediaRow> { if (it.kind == MediaKind.PHOTO) 0 else 1 }
                .thenBy { it.displayName.lowercase() }
                .thenBy { it.id.value },
        )
}

internal fun skippedMediaCount(
    skipped: Map<MediaId, SkippedPhoto>,
    media: Collection<MediaItem>,
    videoAware: Boolean,
): Int = skippedMediaRows(skipped, media, videoAware).size
