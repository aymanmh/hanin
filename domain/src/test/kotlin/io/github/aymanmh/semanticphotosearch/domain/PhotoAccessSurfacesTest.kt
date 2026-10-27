/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-PA: the pure limited-access presentation rules. */
class PhotoAccessSurfacesTest {
    @Test
    fun partialWithSelectedPhotosShowsIntroAndScopeHint() {
        val surfaces = photoAccessSurfaces(PhotoAccess.PARTIAL, selectedPhotoCount = 5, introDismissed = false, resultCount = null)

        assertTrue(surfaces.introCard)
        assertTrue(surfaces.scopeHint)
        assertFalse(surfaces.resultsFooter)
        assertFalse(surfaces.resultsEmpty)
        assertFalse(surfaces.zeroAccess)
        assertEquals(PhotoAccessSubtitle.SELECTED_PHOTOS, surfaces.settingsSubtitle)
    }

    @Test
    fun dismissedIntroLeavesOnlyTheScopeHint() {
        val surfaces = photoAccessSurfaces(PhotoAccess.PARTIAL, selectedPhotoCount = 5, introDismissed = true, resultCount = null)

        assertFalse(surfaces.introCard)
        assertTrue(surfaces.scopeHint)
        assertFalse(surfaces.zeroAccess)
    }

    @Test
    fun resultsShowTheEmptyVariantOrTheFooter() {
        val empty = photoAccessSurfaces(PhotoAccess.PARTIAL, selectedPhotoCount = 5, introDismissed = false, resultCount = 0)
        assertTrue(empty.resultsEmpty)
        assertFalse(empty.resultsFooter)
        assertFalse(empty.introCard)
        assertTrue(empty.scopeHint)

        val results = photoAccessSurfaces(PhotoAccess.PARTIAL, selectedPhotoCount = 5, introDismissed = false, resultCount = 12)
        assertTrue(results.resultsFooter)
        assertFalse(results.resultsEmpty)
        assertFalse(results.introCard)
        assertTrue(results.scopeHint)
    }

    @Test
    fun zeroAccessHidesThePartialSurfaces() {
        val none = photoAccessSurfaces(PhotoAccess.NONE, selectedPhotoCount = 0, introDismissed = false, resultCount = null)
        assertTrue(none.zeroAccess)
        assertFalse(none.introCard)
        assertFalse(none.scopeHint)
        assertFalse(none.resultsFooter)
        assertFalse(none.resultsEmpty)
        assertEquals(PhotoAccessSubtitle.NO_PHOTOS, none.settingsSubtitle)

        val partialEmpty = photoAccessSurfaces(PhotoAccess.PARTIAL, selectedPhotoCount = 0, introDismissed = false, resultCount = null)
        assertTrue(partialEmpty.zeroAccess)
        assertFalse(partialEmpty.introCard)
        assertFalse(partialEmpty.scopeHint)
        assertEquals(PhotoAccessSubtitle.NO_PHOTOS, partialEmpty.settingsSubtitle)
    }

    @Test
    fun fullAccessHasNoLimitedAccessSurfaces() {
        val surfaces = photoAccessSurfaces(PhotoAccess.FULL, selectedPhotoCount = 0, introDismissed = false, resultCount = 0)

        assertFalse(surfaces.introCard)
        assertFalse(surfaces.scopeHint)
        assertFalse(surfaces.resultsFooter)
        assertFalse(surfaces.resultsEmpty)
        assertFalse(surfaces.zeroAccess)
        assertEquals(PhotoAccessSubtitle.ALL_PHOTOS, surfaces.settingsSubtitle)
    }

    @Test
    fun recheckClearsTheFlagAndTheNextPartialShowsTheIntroAgain() {
        assertFalse(partialAccessIntroDismissedAfterRecheck(true, PhotoAccess.FULL, selectedPhotoCount = 5))
        assertFalse(partialAccessIntroDismissedAfterRecheck(true, PhotoAccess.NONE, selectedPhotoCount = 0))
        assertFalse(partialAccessIntroDismissedAfterRecheck(true, PhotoAccess.PARTIAL, selectedPhotoCount = 0))
        assertTrue(partialAccessIntroDismissedAfterRecheck(true, PhotoAccess.PARTIAL, selectedPhotoCount = 5))

        val nextPartial =
            photoAccessSurfaces(
                PhotoAccess.PARTIAL,
                selectedPhotoCount = 5,
                introDismissed = partialAccessIntroDismissedAfterRecheck(true, PhotoAccess.FULL, 5),
                resultCount = null,
            )
        assertTrue(nextPartial.introCard)
    }
}
