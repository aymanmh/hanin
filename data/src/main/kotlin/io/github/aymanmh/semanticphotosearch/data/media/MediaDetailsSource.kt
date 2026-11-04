/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.media

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind

/** The details the Viewer info panel shows for one photo or video. */
data class MediaDetails(
    val id: MediaId,
    val displayName: String,
    val relativePath: String?,
    val volume: String,
    val dateTakenMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val orientation: Int,
    val mimeType: String,
    /** Rev. 4.0: photo or video; the Viewer uses it for the single-item process-death fallback. */
    val kind: MediaKind,
    /** Video duration in ms; 0 for photos. */
    val durationMs: Long,
)

/**
 * Per-item MediaStore lookups for the Viewer, photos and videos. This is a `:data`-only API: it is
 * not a domain port and [io.github.aymanmh.semanticphotosearch.domain.MediaCatalog] is unchanged.
 */
interface MediaDetailsSource {
    /** One item's details, or null if MediaStore no longer returns it (deleted, trashed, unmounted, no longer shared). */
    suspend fun details(id: MediaId): MediaDetails?

    /** The subset of [ids] that MediaStore still returns. Order is not preserved. */
    suspend fun existing(ids: Collection<MediaId>): Set<MediaId>
}
