/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.permissions

import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

/**
 * What the onboarding permission step shows (patch 8.2). `DENIED_PERMANENT` is inferable only from
 * "asked before" plus a missing rationale: before the first ask the rationale is also false.
 */
enum class PhotoPermissionState {
    GRANTED_FULL,
    PARTIAL,
    PARTIAL_EMPTY,
    DENIED_CAN_ASK,
    DENIED_PERMANENT,
}

/**
 * Pure decision over the platform facts. [selectedPhotoCount] is only meaningful for
 * [PhotoAccess.PARTIAL]; on API 33 partial access does not exist, so `PARTIAL*` is never returned.
 */
internal fun photoPermissionState(
    access: PhotoAccess,
    apiLevel: Int,
    askedBefore: Boolean,
    canAskAgain: Boolean,
    selectedPhotoCount: Int,
): PhotoPermissionState =
    when {
        access == PhotoAccess.FULL -> {
            PhotoPermissionState.GRANTED_FULL
        }

        apiLevel >= 34 && access == PhotoAccess.PARTIAL -> {
            if (selectedPhotoCount > 0) {
                PhotoPermissionState.PARTIAL
            } else {
                PhotoPermissionState.PARTIAL_EMPTY
            }
        }

        askedBefore && !canAskAgain -> {
            PhotoPermissionState.DENIED_PERMANENT
        }

        else -> {
            PhotoPermissionState.DENIED_CAN_ASK
        }
    }
