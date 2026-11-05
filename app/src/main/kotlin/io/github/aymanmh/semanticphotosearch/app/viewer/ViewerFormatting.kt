/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind

/** Width and height as displayed, after applying the photo's orientation. */
data class ViewerDimensions(
    val width: Int,
    val height: Int,
)

/** Display size: a 90° or 270° orientation swaps the stored width and height (U-VIEW 6). */
fun viewerDimensions(
    width: Int,
    height: Int,
    orientation: Int,
): ViewerDimensions =
    if (orientation == 90 || orientation == 270) {
        ViewerDimensions(width = height, height = width)
    } else {
        ViewerDimensions(width = width, height = height)
    }

/**
 * Display path: relative path plus display name. A photo on a volume other than the primary one
 * shows the volume name first (U-VIEW 7). Shown to the user, never logged.
 */
fun viewerPath(
    relativePath: String?,
    displayName: String,
    volume: String,
): String {
    val directory = relativePath?.trim('/')?.takeIf { it.isNotEmpty() }
    val volumePrefix =
        volume
            .trim('/')
            .takeIf { it.isNotEmpty() && it != PRIMARY_VOLUME }
            ?.let { "$it/" }
            .orEmpty()
    return buildString {
        append(volumePrefix)
        if (directory != null) {
            append(directory)
            append('/')
        }
        append(displayName)
    }
}

/** How long a prepared video may show no frame before the progress indicator appears (B7). */
const val FIRST_FRAME_SPINNER_MS: Long = 500L

/** What covers the PlayerView while the current preparation has not rendered its first frame. */
data class FirstFrameOverlay(
    val showThumbnail: Boolean,
    val showSpinner: Boolean,
)

/**
 * The first-frame overlay state (patch 13.3, B7): the thumbnail stays over the PlayerView until
 * `onRenderedFirstFrame`, and an indeterminate spinner joins it after ~500 ms of black.
 */
fun firstFrameOverlay(
    rendered: Boolean,
    elapsedMs: Long,
): FirstFrameOverlay =
    when {
        rendered -> FirstFrameOverlay(showThumbnail = false, showSpinner = false)
        elapsedMs >= FIRST_FRAME_SPINNER_MS -> FirstFrameOverlay(showThumbnail = true, showSpinner = true)
        else -> FirstFrameOverlay(showThumbnail = true, showSpinner = false)
    }

/** Which video Info rows apply to the current item (patch 13.1, U-VIEW 14). */
data class ViewerInfoRows(
    val showOpenedAt: Boolean,
    val showBackend: Boolean,
    val showFramesIndexed: Boolean,
)

/**
 * The video Info rows are about the opened frame: a video opened without one (a file-name match)
 * hides "Opened at" and the backend row and shows only "Frames indexed".
 */
fun viewerInfoRows(
    kind: MediaKind,
    openedAtMs: Long?,
    framesIndexed: Int?,
): ViewerInfoRows =
    when (kind) {
        MediaKind.PHOTO -> {
            ViewerInfoRows(showOpenedAt = false, showBackend = true, showFramesIndexed = false)
        }

        MediaKind.VIDEO -> {
            ViewerInfoRows(
                showOpenedAt = openedAtMs != null,
                showBackend = openedAtMs != null,
                showFramesIndexed = framesIndexed != null,
            )
        }
    }

/**
 * The kind of the "no longer available" placeholder (patch 13.2, U-VIEW 15). A video page says so;
 * a photo page keeps the photo wording. A mixed set falls back to the photo wording.
 */
fun viewerMissingKind(kinds: Collection<MediaKind>): MediaKind =
    if (kinds.isNotEmpty() && kinds.all { it == MediaKind.VIDEO }) MediaKind.VIDEO else MediaKind.PHOTO

/** Which placeholder a page gets: missing wins over unplayable (13.4 C, U-VIEW 17). */
enum class ViewerPageState { OK, MISSING, UNPLAYABLE }

fun viewerPageState(
    kind: MediaKind,
    missing: Boolean,
    unplayable: Boolean,
): ViewerPageState =
    when {
        missing -> ViewerPageState.MISSING
        kind == MediaKind.VIDEO && unplayable -> ViewerPageState.UNPLAYABLE
        else -> ViewerPageState.OK
    }

enum class ViewerErrorKind {
    EXISTENCE,
    LOAD,
    INFO,
    INDEX_QUERY,
    SHARE,
    OPEN_WITH,
    PLAYER,
}

/**
 * One Viewer log line (U-VIEW 8): the exception's class name and the media ID only. The throwable's
 * message and cause chain are deliberately not used: opening a deleted file throws
 * FileNotFoundException whose message usually contains the full `/storage/…` path.
 */
fun viewerErrorLine(
    kind: ViewerErrorKind,
    mediaId: MediaId,
    throwable: Throwable,
): String =
    "Viewer error kind=${kind.name.lowercase()} mediaId=${mediaId.value} " +
        "exception=${throwable.javaClass.simpleName.ifEmpty { throwable.javaClass.name }}"

/** MediaStore's name for the primary external volume; the path helper stays free of Android types. */
private const val PRIMARY_VOLUME = "external_primary"

/**
 * A video time as `m:ss`, or `h:mm:ss` from one hour (U-VIEW 11): 0 → "0:00", 83,000 → "1:23",
 * 3,723,000 → "1:02:03". Used for the grid duration and matching-moment badges.
 */
fun formatMediaTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(java.util.Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
    }
}
