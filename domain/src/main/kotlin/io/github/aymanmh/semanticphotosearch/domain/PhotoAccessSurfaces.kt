/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** The Settings row subtitle for the current photo-access state (`spec.md` §4.7). */
enum class PhotoAccessSubtitle {
    ALL_PHOTOS,
    SELECTED_PHOTOS,
    NO_PHOTOS,
}

/**
 * The limited-access surfaces (`spec.md` §4.1, §4.3, §4.4 and §4.7). The app knows only how many
 * photos were selected, never the device total, so every count here is a selected count.
 */
data class PhotoAccessSurfaces(
    val introCard: Boolean = false,
    val scopeHint: Boolean = false,
    val resultsFooter: Boolean = false,
    val resultsEmpty: Boolean = false,
    val zeroAccess: Boolean = false,
    val settingsSubtitle: PhotoAccessSubtitle = PhotoAccessSubtitle.NO_PHOTOS,
)

/**
 * The one pure decision behind the Home intro card, the scope hint, the Results footer or empty
 * state, the zero-access state and the Settings subtitle (U-PA).
 *
 * [resultCount] is null on Home and non-null on Results. [selectedPhotoCount] is meaningful only
 * for [PhotoAccess.PARTIAL]; the app never knows the full-library total, so nothing here can say
 * "N of M".
 */
fun photoAccessSurfaces(
    access: PhotoAccess,
    selectedPhotoCount: Int,
    introDismissed: Boolean,
    resultCount: Int?,
): PhotoAccessSurfaces {
    val subtitle =
        when {
            access == PhotoAccess.FULL -> PhotoAccessSubtitle.ALL_PHOTOS
            access == PhotoAccess.PARTIAL && selectedPhotoCount > 0 -> PhotoAccessSubtitle.SELECTED_PHOTOS
            else -> PhotoAccessSubtitle.NO_PHOTOS
        }
    if (access == PhotoAccess.FULL) {
        return PhotoAccessSurfaces(settingsSubtitle = subtitle)
    }
    if (access == PhotoAccess.NONE || selectedPhotoCount <= 0) {
        return PhotoAccessSurfaces(zeroAccess = true, settingsSubtitle = subtitle)
    }

    // PARTIAL with at least one selected photo.
    val onResults = resultCount != null
    return PhotoAccessSurfaces(
        introCard = !onResults && !introDismissed,
        scopeHint = true,
        resultsFooter = onResults && resultCount > 0,
        resultsEmpty = onResults && resultCount == 0,
        settingsSubtitle = subtitle,
    )
}

/**
 * Reset rule (`slices/09-settings-release.md`): when the resume re-check sees full access, no
 * access, or no selected photos, the intro-card flag is cleared so a later downgrade to partial
 * access shows it once more. The selected count is ignored unless access is PARTIAL.
 */
fun shouldClearPartialAccessIntro(
    access: PhotoAccess,
    selectedPhotoCount: Int,
): Boolean =
    when (access) {
        PhotoAccess.FULL, PhotoAccess.NONE -> true
        PhotoAccess.PARTIAL -> selectedPhotoCount <= 0
    }

/** The flag value after the resume re-check, without needing to write when it did not change. */
fun partialAccessIntroDismissedAfterRecheck(
    dismissed: Boolean,
    access: PhotoAccess,
    selectedPhotoCount: Int,
): Boolean = if (shouldClearPartialAccessIntro(access, selectedPhotoCount)) false else dismissed
