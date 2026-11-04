/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

/** U-VIEW 1–8: the Viewer's pure paging, formatting and logging helpers. */
class ViewerHelpersTest {
    @Test
    fun uView1VisibleKeepsSnapshotOrderAndRemovesMissingIds() {
        val snapshot = listOf(id(1), id(2), id(3), id(4))

        assertEquals(snapshot, ViewerPaging.visible(snapshot, missing = emptySet(), keep = null))
        assertEquals(
            listOf(id(1), id(3), id(4)),
            ViewerPaging.visible(snapshot, missing = setOf(id(2)), keep = null),
        )
        assertEquals(
            listOf(id(1), id(4)),
            ViewerPaging.visible(snapshot, missing = setOf(id(2), id(3)), keep = null),
        )
    }

    @Test
    fun duplicateSnapshotIdsAreCollapsedSoPagerKeysStayUnique() {
        val snapshot = listOf(id(1), id(2), id(1), id(3), id(2))

        assertEquals(
            listOf(id(1), id(2), id(3)),
            ViewerPaging.visible(snapshot, missing = emptySet(), keep = null),
        )
        assertEquals(
            listOf(id(1), id(2)),
            ViewerPaging.visible(listOf(id(1), id(1), id(2)), missing = setOf(id(1)), keep = id(1)),
        )
    }

    @Test
    fun uView2VisibleKeepsTheCurrentPhotoAndDropsItWhenNoKeepIsGiven() {
        val snapshot = listOf(id(1), id(2), id(3))
        val missing = setOf(id(2), id(3))

        assertEquals(
            listOf(id(1), id(2)),
            ViewerPaging.visible(snapshot, missing, keep = id(2)),
        )
        assertEquals(
            listOf(id(1), id(3)),
            ViewerPaging.visible(snapshot, missing, keep = id(3)),
        )
        assertEquals(
            listOf(id(1)),
            ViewerPaging.visible(snapshot, missing, keep = null),
        )
    }

    @Test
    fun uView3IndexForFallsForwardThenBackward() {
        val snapshot = listOf(id(1), id(2), id(3), id(4))
        val visibleWithoutTwo = listOf(id(1), id(3), id(4))

        assertEquals(1, ViewerPaging.indexFor(snapshot, visibleWithoutTwo, id(3)))
        assertEquals(1, ViewerPaging.indexFor(snapshot, visibleWithoutTwo, id(2)))
        assertEquals(2, ViewerPaging.indexFor(snapshot, listOf(id(1), id(2), id(3)), id(4)))
        assertEquals(0, ViewerPaging.indexFor(snapshot, listOf(id(2), id(3)), id(1)))
    }

    @Test
    fun uView4IndexForEmptyListsIsNull() {
        val snapshot = listOf(id(1), id(2))

        assertNull(ViewerPaging.indexFor(snapshot, visible = emptyList(), target = id(1)))
        assertNull(ViewerPaging.indexFor(emptyList(), visible = emptyList(), target = id(1)))
    }

    @Test
    fun uView5SingleIdFallback() {
        val snapshot = listOf(id(7))

        assertEquals(0, ViewerPaging.indexFor(snapshot, visible = snapshot, target = id(7)))
        assertNull(ViewerPaging.indexFor(snapshot, visible = emptyList(), target = id(7)))
    }

    @Test
    fun uView6DimensionsApplyOrientation() {
        assertEquals(ViewerDimensions(4000, 3000), viewerDimensions(4000, 3000, orientation = 0))
        assertEquals(ViewerDimensions(4000, 3000), viewerDimensions(4000, 3000, orientation = 180))
        assertEquals(ViewerDimensions(3000, 4000), viewerDimensions(4000, 3000, orientation = 90))
        assertEquals(ViewerDimensions(3000, 4000), viewerDimensions(4000, 3000, orientation = 270))
    }

    @Test
    fun uView7PathUsesRelativePathAndVolume() {
        assertEquals(
            "DCIM/Camera/IMG_1.jpg",
            viewerPath("DCIM/Camera/", "IMG_1.jpg", volume = PRIMARY_VOLUME),
        )
        assertEquals(
            "IMG_1.jpg",
            viewerPath(relativePath = null, displayName = "IMG_1.jpg", volume = PRIMARY_VOLUME),
        )
        assertEquals(
            "DCIM/IMG_1.jpg",
            viewerPath("DCIM", "IMG_1.jpg", volume = PRIMARY_VOLUME),
        )
        assertEquals(
            "sdcard/DCIM/Camera/IMG_1.jpg",
            viewerPath("DCIM/Camera/", "IMG_1.jpg", volume = "sdcard"),
        )
    }

    @Test
    fun uView8ErrorLineHasOnlyTheClassAndMediaId() {
        val path = "/storage/emulated/0/DCIM/Camera/IMG_1.jpg"
        val direct = FileNotFoundException("$path: open failed")

        assertViewerErrorSafe(viewerErrorLine(ViewerErrorKind.LOAD, id(42), direct), "FileNotFoundException", 42)
        assertFalse(viewerErrorLine(ViewerErrorKind.LOAD, id(42), direct).contains(path))

        val nested = RuntimeException("could not display IMG_1.jpg", direct)
        val line = viewerErrorLine(ViewerErrorKind.LOAD, id(43), nested)
        assertViewerErrorSafe(line, "RuntimeException", 43)
        assertFalse(line.contains("/storage/"))
        assertFalse(line.contains("IMG_1.jpg"))
        assertFalse(line.contains("open failed"))
        assertFalse(line.contains("could not display"))
    }

    @Test
    fun uView11FormatMediaTimeUsesMinutesAndHours() {
        assertEquals("0:00", formatMediaTime(0))
        assertEquals("1:23", formatMediaTime(83_000))
        assertEquals("1:02:03", formatMediaTime(3_723_000))
    }

    private fun assertViewerErrorSafe(
        line: String,
        className: String,
        mediaId: Long,
    ) {
        assertTrue(line.contains(className))
        assertTrue(line.contains(mediaId.toString()))
        assertFalse(line.contains("/storage/"))
        assertFalse(line.contains("IMG_1.jpg"))
    }

    private fun id(value: Long) = MediaId(value)

    private companion object {
        const val PRIMARY_VOLUME = "external_primary"
    }
}
