/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem

/** Read-only content URI for a photo, on the given volume when it is known. */
internal fun photoUri(
    volume: String?,
    id: MediaId,
): Uri {
    val base =
        volume?.takeIf { it.isNotBlank() }?.let { MediaStore.Images.Media.getContentUri(it) }
            ?: MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    return ContentUris.withAppendedId(base, id.value)
}

/** Read-only content URI for a photo, on its own volume when the catalog knows it. */
internal fun photoUri(
    photo: MediaItem?,
    id: MediaId,
): Uri = photoUri(photo?.volume, id)
