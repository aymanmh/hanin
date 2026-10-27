/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.permissions

import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import org.junit.Assert.assertEquals
import org.junit.Test

/** B: the five permission states, including permanent denial (patch 8.2). */
class PhotoPermissionStateTest {
    @Test
    fun fullAccessIsGranted() {
        assertEquals(
            PhotoPermissionState.GRANTED_FULL,
            photoPermissionState(PhotoAccess.FULL, 36, askedBefore = true, canAskAgain = false, selectedPhotoCount = 0),
        )
    }

    @Test
    fun partialAccessDistinguishesAnEmptySelection() {
        assertEquals(
            PhotoPermissionState.PARTIAL,
            photoPermissionState(PhotoAccess.PARTIAL, 36, false, false, selectedPhotoCount = 3),
        )
        assertEquals(
            PhotoPermissionState.PARTIAL_EMPTY,
            photoPermissionState(PhotoAccess.PARTIAL, 36, false, false, selectedPhotoCount = 0),
        )
    }

    @Test
    fun aFirstDenialCanStillAsk() {
        assertEquals(
            PhotoPermissionState.DENIED_CAN_ASK,
            photoPermissionState(PhotoAccess.NONE, 36, askedBefore = true, canAskAgain = true, selectedPhotoCount = 0),
        )
        // Before the first ask the rationale is also false; askedBefore is what distinguishes it.
        assertEquals(
            PhotoPermissionState.DENIED_CAN_ASK,
            photoPermissionState(PhotoAccess.NONE, 36, askedBefore = false, canAskAgain = false, selectedPhotoCount = 0),
        )
    }

    @Test
    fun aProcessDeathWhileTheDialogIsOpenDoesNotMarkPermanent() {
        // The flag is written when the dialog returns; if the process dies mid-dialog the state is
        // still "never asked", so the next launch offers the dialog again.
        assertEquals(
            PhotoPermissionState.DENIED_CAN_ASK,
            photoPermissionState(PhotoAccess.NONE, 36, askedBefore = false, canAskAgain = false, selectedPhotoCount = 0),
        )
    }

    @Test
    fun aSecondDenialIsPermanent() {
        assertEquals(
            PhotoPermissionState.DENIED_PERMANENT,
            photoPermissionState(PhotoAccess.NONE, 36, askedBefore = true, canAskAgain = false, selectedPhotoCount = 0),
        )
    }

    @Test
    fun api33NeverReportsPartialAccess() {
        // The permission cannot be granted on API 33, but the state machine must not invent PARTIAL.
        assertEquals(
            PhotoPermissionState.DENIED_PERMANENT,
            photoPermissionState(PhotoAccess.NONE, 33, askedBefore = true, canAskAgain = false, selectedPhotoCount = 0),
        )
    }
}
