/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** The excluded-folders sheet receives every folder, not a preview (slice 9.3). */
class FoldersOfTest {
    @Test
    fun allFoldersAreExposedNotJustAPreview() {
        val photos = (1L..45L).map { photo(it) }

        val folders = foldersOf(photos)

        assertEquals(45, folders.size)
        assertEquals((1L..45L).toSet(), folders.map { it.bucketId }.toSet())
        assertEquals(45, folders.count { it.photoCount == 1 })
    }

    private fun photo(id: Long): MediaItem =
        MediaItem(
            id = MediaId(id),
            kind = MediaKind.PHOTO,
            volume = "external_primary",
            displayName = "photo-$id.jpg",
            bucketId = id,
            bucketName = "Folder $id",
            dateTakenMs = id * 1_000,
            generationModified = 1,
            mimeType = "image/jpeg",
            sizeBytes = 1_000,
            width = 100,
            height = 100,
            durationMs = 0,
        )
}
