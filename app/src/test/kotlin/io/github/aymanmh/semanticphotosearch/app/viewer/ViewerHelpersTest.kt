/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.app.search.findSimilarInput
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.SearchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

/** U-VIEW 1–13: the Viewer's pure paging, formatting, logging and enablement helpers. */
class ViewerHelpersTest {
    @Test
    fun uView1VisibleKeepsSnapshotOrderAndRemovesMissingIds() {
        val snapshot = items(1, 2, 3, 4)

        assertEquals(snapshot, ViewerPaging.visible(snapshot, missing = emptySet(), keep = null))
        assertEquals(
            items(1, 3, 4),
            ViewerPaging.visible(snapshot, missing = setOf(id(2)), keep = null),
        )
        assertEquals(
            items(1, 4),
            ViewerPaging.visible(snapshot, missing = setOf(id(2), id(3)), keep = null),
        )
    }

    @Test
    fun duplicateSnapshotIdsAreCollapsedSoPagerKeysStayUnique() {
        val snapshot = items(1, 2, 1, 3, 2)

        assertEquals(
            items(1, 2, 3),
            ViewerPaging.visible(snapshot, missing = emptySet(), keep = null),
        )
        assertEquals(
            items(1, 2),
            ViewerPaging.visible(items(1, 1, 2), missing = setOf(id(1)), keep = id(1)),
        )
    }

    @Test
    fun uView2VisibleKeepsTheCurrentPhotoAndDropsItWhenNoKeepIsGiven() {
        val snapshot = items(1, 2, 3)
        val missing = setOf(id(2), id(3))

        assertEquals(
            items(1, 2),
            ViewerPaging.visible(snapshot, missing, keep = id(2)),
        )
        assertEquals(
            items(1, 3),
            ViewerPaging.visible(snapshot, missing, keep = id(3)),
        )
        assertEquals(
            items(1),
            ViewerPaging.visible(snapshot, missing, keep = null),
        )
    }

    @Test
    fun uView3IndexForFallsForwardThenBackward() {
        val snapshot = items(1, 2, 3, 4)
        val visibleWithoutTwo = items(1, 3, 4)

        assertEquals(1, ViewerPaging.indexFor(snapshot, visibleWithoutTwo, id(3)))
        assertEquals(1, ViewerPaging.indexFor(snapshot, visibleWithoutTwo, id(2)))
        assertEquals(2, ViewerPaging.indexFor(snapshot, items(1, 2, 3), id(4)))
        assertEquals(0, ViewerPaging.indexFor(snapshot, items(2, 3), id(1)))
    }

    @Test
    fun uView4IndexForEmptyListsIsNull() {
        val snapshot = items(1, 2)

        assertNull(ViewerPaging.indexFor(snapshot, visible = emptyList(), target = id(1)))
        assertNull(ViewerPaging.indexFor(emptyList(), visible = emptyList(), target = id(1)))
    }

    @Test
    fun uView5SingleIdFallback() {
        val snapshot = items(7)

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
    fun uView10TheSnapshotCarriesKindAndFrameTimeAndACollapsedDuplicate() {
        val photo = ViewerItem(id(1), MediaKind.PHOTO, frameMs = null)
        val video = ViewerItem(id(2), MediaKind.VIDEO, frameMs = 5_000)
        val nameMatchVideo = ViewerItem(id(3), MediaKind.VIDEO, frameMs = null)
        val duplicate = ViewerItem(id(2), MediaKind.VIDEO, frameMs = 9_000)

        val visible = ViewerPaging.visible(listOf(photo, video, nameMatchVideo, duplicate), emptySet(), keep = null)

        assertEquals(listOf(photo, video, nameMatchVideo), visible)
        assertEquals(MediaKind.PHOTO, visible[0].kind)
        assertNull(visible[0].frameMs)
        assertEquals(MediaKind.VIDEO, visible[1].kind)
        assertEquals(5_000L, visible[1].frameMs)
        assertNull(visible[2].frameMs)
    }

    @Test
    fun uView11FormatMediaTimeUsesMinutesAndHours() {
        assertEquals("0:00", formatMediaTime(0))
        assertEquals("1:23", formatMediaTime(83_000))
        assertEquals("1:02:03", formatMediaTime(3_723_000))
    }

    @Test
    fun uView12APlayerErrorLineNeverCarriesThePathOrMessage() {
        val path = "/storage/emulated/0/DCIM/Camera/VID_1.mp4"
        val error = IllegalStateException("Source error: $path: open failed")

        val line = viewerErrorLine(ViewerErrorKind.PLAYER, id(44), error)

        assertViewerErrorSafe(line, "IllegalStateException", 44)
        assertFalse(line.contains(path))
        assertFalse(line.contains("VID_1.mp4"))
        assertFalse(line.contains("Source error"))
        assertFalse(line.contains("open failed"))
    }

    @Test
    fun uView13FindSimilarOnAVideoUsesItsOpenedOrEarliestFrame() {
        assertEquals(
            SearchInput.Similar(id(10), 5_000),
            findSimilarInput(MediaKind.VIDEO, id(10), frameMs = 5_000, indexed = true),
        )
        // A name match with at least one indexed frame uses its earliest frame (B4).
        assertEquals(
            SearchInput.Similar(id(11), 2_500),
            findSimilarInput(MediaKind.VIDEO, id(11), frameMs = null, indexed = true, firstFrameMs = 2_500),
        )
        // No frame at all: disabled, and Similar(video, null) is never built.
        assertNull(findSimilarInput(MediaKind.VIDEO, id(10), frameMs = null, indexed = true))
        assertNull(findSimilarInput(MediaKind.VIDEO, id(10), frameMs = 5_000, indexed = false))
        assertNotNull(findSimilarInput(MediaKind.PHOTO, id(1), frameMs = null, indexed = true))
        assertNull(findSimilarInput(MediaKind.PHOTO, id(1), frameMs = null, indexed = false))
    }

    @Test
    fun uView14VideoInfoWithoutAnOpenedFrameHidesTheFrameRows() {
        // A video opened from a name match has no opened frame: only "Frames indexed" remains.
        assertEquals(
            ViewerInfoRows(showOpenedAt = false, showBackend = false, showFramesIndexed = true),
            viewerInfoRows(MediaKind.VIDEO, openedAtMs = null, framesIndexed = 12),
        )
        // With an opened frame, the backend of that frame is the informative one.
        assertEquals(
            ViewerInfoRows(showOpenedAt = true, showBackend = true, showFramesIndexed = true),
            viewerInfoRows(MediaKind.VIDEO, openedAtMs = 83_000, framesIndexed = 12),
        )
        // A not-yet-indexed video name match still shows only the frame count row when it has one.
        assertEquals(
            ViewerInfoRows(showOpenedAt = false, showBackend = false, showFramesIndexed = false),
            viewerInfoRows(MediaKind.VIDEO, openedAtMs = null, framesIndexed = null),
        )
        // Photos keep their index/backend row and never show the video rows.
        assertEquals(
            ViewerInfoRows(showOpenedAt = false, showBackend = true, showFramesIndexed = false),
            viewerInfoRows(MediaKind.PHOTO, openedAtMs = null, framesIndexed = null),
        )
    }

    @Test
    fun uView15TheUnavailablePlaceholderIsKindAware() {
        assertEquals(MediaKind.VIDEO, viewerMissingKind(listOf(MediaKind.VIDEO)))
        assertEquals(MediaKind.PHOTO, viewerMissingKind(listOf(MediaKind.PHOTO)))
        assertEquals(MediaKind.PHOTO, viewerMissingKind(listOf(MediaKind.PHOTO, MediaKind.VIDEO)))
        assertEquals(MediaKind.PHOTO, viewerMissingKind(emptyList()))
    }

    @Test
    fun uView17MissingAndUnplayableAreDifferentPlaceholders() {
        // 13.4 C: a video that exists but whose player failed is unplayable, not missing.
        assertEquals(
            ViewerPageState.UNPLAYABLE,
            viewerPageState(MediaKind.VIDEO, missing = false, unplayable = true),
        )
        // Missing wins when both facts are present (the file is gone).
        assertEquals(
            ViewerPageState.MISSING,
            viewerPageState(MediaKind.VIDEO, missing = true, unplayable = true),
        )
        assertEquals(
            ViewerPageState.MISSING,
            viewerPageState(MediaKind.PHOTO, missing = true, unplayable = false),
        )
        // There is no photo player, so a stale unplayable flag never changes a photo page.
        assertEquals(
            ViewerPageState.OK,
            viewerPageState(MediaKind.PHOTO, missing = false, unplayable = true),
        )
        assertEquals(
            ViewerPageState.OK,
            viewerPageState(MediaKind.VIDEO, missing = false, unplayable = false),
        )
    }

    @Test
    fun uView16FirstFrameOverlayKeepsTheThumbnailUntilTheFrameRenders() {
        // Before 500 ms: the thumbnail hides the black PlayerView, no spinner yet.
        assertEquals(
            FirstFrameOverlay(showThumbnail = true, showSpinner = false),
            firstFrameOverlay(rendered = false, elapsedMs = 0),
        )
        assertEquals(
            FirstFrameOverlay(showThumbnail = true, showSpinner = false),
            firstFrameOverlay(rendered = false, elapsedMs = FIRST_FRAME_SPINNER_MS - 1),
        )
        // After ~500 ms the spinner joins the thumbnail.
        assertEquals(
            FirstFrameOverlay(showThumbnail = true, showSpinner = true),
            firstFrameOverlay(rendered = false, elapsedMs = FIRST_FRAME_SPINNER_MS),
        )
        // The first rendered frame removes both, revealing the player.
        assertEquals(
            FirstFrameOverlay(showThumbnail = false, showSpinner = false),
            firstFrameOverlay(rendered = true, elapsedMs = 0),
        )
        assertEquals(
            FirstFrameOverlay(showThumbnail = false, showSpinner = false),
            firstFrameOverlay(rendered = true, elapsedMs = 10_000),
        )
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

    private fun items(vararg values: Long) = values.map { ViewerItem(id(it), MediaKind.PHOTO, frameMs = null) }

    private companion object {
        const val PRIMARY_VOLUME = "external_primary"
    }
}
