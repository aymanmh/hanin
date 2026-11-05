/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.FailureReason
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.SkippedPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-SKIP (13.4 C): the Home count and the Skipped screen use the same row rule. */
class SkippedMediaRowsTest {
    @Test
    fun uSkip1RowsCarryBothKindsAndVideosOnlyWhenVideoAware() {
        val media =
            listOf(
                media(1, MediaKind.PHOTO, "b.jpg"),
                media(2, MediaKind.VIDEO, "a.mp4", durationMs = 83_000),
            )
        val skipped = mapOf(MediaId(1) to skipped(1), MediaId(2) to skipped(2))

        val rows = skippedMediaRows(skipped, media, videoAware = true)
        assertEquals(listOf(MediaId(1), MediaId(2)), rows.map { it.id })
        assertEquals(MediaKind.VIDEO, rows[1].kind)
        assertEquals(83_000L, rows[1].durationMs)

        val photosOnly = skippedMediaRows(skipped, media, videoAware = false)
        assertEquals(listOf(MediaId(1)), photosOnly.map { it.id })
    }

    @Test
    fun uSkip2AnItemNoLongerInTheCatalogIsNotARow() {
        val media = listOf(media(1, MediaKind.PHOTO, "kept.jpg"))
        val skipped = mapOf(MediaId(1) to skipped(1), MediaId(9) to skipped(9))

        val rows = skippedMediaRows(skipped, media, videoAware = true)

        assertEquals(listOf(MediaId(1)), rows.map { it.id })
    }

    @Test
    fun uSkip3TheHomeCountEqualsTheSkippedScreenRows() {
        val media =
            listOf(
                media(1, MediaKind.PHOTO, "one.jpg"),
                media(2, MediaKind.VIDEO, "two.mp4"),
                media(3, MediaKind.PHOTO, "three.jpg"),
            )
        val skipped =
            mapOf(
                MediaId(1) to skipped(1),
                MediaId(2) to skipped(2),
                MediaId(3) to skipped(3),
            )

        val rows = skippedMediaRows(skipped, media, videoAware = true)
        assertEquals(rows.size, skippedMediaCount(skipped, media, videoAware = true))
        // The banner's skipped field is fed the same number, so the link and the screen agree.
        val banner =
            BannerCountsRule.derive(
                active = false,
                progress = null,
                indexed = 0,
                eligible = 0,
                skipped = skippedMediaCount(skipped, media, videoAware = true),
                excluded = 0,
            )
        assertEquals(rows.size, banner.skipped)
        assertTrue(rows.any { it.kind == MediaKind.VIDEO })
    }

    private fun skipped(id: Long) = SkippedPhoto(MediaId(id), attempts = 3, reason = FailureReason.DECODE, generationModified = 1)

    private fun media(
        id: Long,
        kind: MediaKind,
        name: String,
        durationMs: Long = 0,
    ) = MediaItem(
        id = MediaId(id),
        kind = kind,
        volume = "external_primary",
        displayName = name,
        bucketId = 1,
        bucketName = "Camera",
        dateTakenMs = id * 1_000,
        generationModified = 1,
        mimeType = if (kind == MediaKind.VIDEO) "video/mp4" else "image/jpeg",
        sizeBytes = 100,
        width = 100,
        height = 100,
        durationMs = durationMs,
    )
}
