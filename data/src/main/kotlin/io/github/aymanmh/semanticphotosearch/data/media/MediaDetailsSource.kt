/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.media

import io.github.aymanmh.semanticphotosearch.domain.MediaId

/** The details the Viewer info panel shows for one photo. */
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
)

/**
 * Per-photo MediaStore lookups for the Viewer. This is a `:data`-only API: it is not a domain
 * port and [io.github.aymanmh.semanticphotosearch.domain.PhotoCatalog] is unchanged.
 */
interface MediaDetailsSource {
    /** One photo's details, or null if MediaStore no longer returns it (deleted, trashed, unmounted, no longer shared). */
    suspend fun details(id: MediaId): MediaDetails?

    /** The subset of [ids] that MediaStore still returns. Order is not preserved. */
    suspend fun existing(ids: Collection<MediaId>): Set<MediaId>
}
