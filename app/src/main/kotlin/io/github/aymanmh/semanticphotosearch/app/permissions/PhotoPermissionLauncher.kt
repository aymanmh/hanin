/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

/**
 * Requests READ_MEDIA_IMAGES, READ_MEDIA_VIDEO and, on Android 14+, READ_MEDIA_VISUAL_USER_SELECTED
 * in one call so the system shows one "photos and videos" dialog. Used by onboarding, the
 * partial-access banner and the dev tools.
 */
@SuppressLint("InlinedApi")
@Composable
fun rememberPhotoPermissionLauncher(onResult: (Boolean) -> Unit): () -> Unit {
    val launcher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { grants ->
            onResult(
                grants[Manifest.permission.READ_MEDIA_IMAGES] == true ||
                    grants[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true,
            )
        }

    return {
        launcher.launch(photoPermissions())
    }
}

private fun photoPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
    } else {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
    }

/**
 * Requests video access when video indexing is enabled after the first request granted photos
 * only (patch 13.2, B6). On API 34+ the selection grant covers videos too, exactly as for photos,
 * so "Select photos and videos" is enough; otherwise READ_MEDIA_VIDEO is requested alone.
 */
@SuppressLint("InlinedApi")
@Composable
fun rememberVideoPermissionLauncher(onResult: (Boolean) -> Unit): () -> Unit {
    val launcher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { grants ->
            onResult(
                grants[Manifest.permission.READ_MEDIA_VIDEO] == true ||
                    grants[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true,
            )
        }

    return {
        launcher.launch(videoPermissions())
    }
}

private fun videoPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
    } else {
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
    }
