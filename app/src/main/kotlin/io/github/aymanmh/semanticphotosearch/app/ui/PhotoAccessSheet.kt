/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.permissions.PhotoPermissionState
import io.github.aymanmh.semanticphotosearch.app.permissions.photoPermissionState
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccessSubtitle

/** The state facts the photo-access sheet needs; the permission-state rule stays in permissions. */
@Composable
fun rememberPhotoPermissionState(
    access: PhotoAccess,
    askedBefore: Boolean,
    selectedPhotoCount: Int,
): PhotoPermissionState {
    val context = LocalContext.current
    val activity = context as? Activity
    val canAskAgain =
        activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_IMAGES) ?: true
    return photoPermissionState(
        access = access,
        apiLevel = Build.VERSION.SDK_INT,
        askedBefore = askedBefore,
        canAskAgain = canAskAgain,
        selectedPhotoCount = selectedPhotoCount,
    )
}

fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ),
        )
    }
}

@Composable
fun photoAccessSubtitle(
    subtitle: PhotoAccessSubtitle,
    selectedPhotoCount: Int,
): String =
    when (subtitle) {
        PhotoAccessSubtitle.ALL_PHOTOS -> {
            stringResource(R.string.photo_access_subtitle_all)
        }

        PhotoAccessSubtitle.SELECTED_PHOTOS -> {
            stringResource(R.string.photo_access_subtitle_selected, selectedPhotoCount)
        }

        PhotoAccessSubtitle.NO_PHOTOS -> {
            stringResource(R.string.photo_access_subtitle_none)
        }
    }

/**
 * Sheet F (`slices/09-settings-release.md`): the current state, add/change, allow all, privacy.
 * "Allow all" opens the app's system settings when the permission is permanently denied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoAccessSheet(
    access: PhotoAccess,
    selectedPhotoCount: Int,
    permanentlyDenied: Boolean,
    onDismiss: () -> Unit,
    onRequestSelection: () -> Unit,
    onAllowAll: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.partial_sheet_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text =
                    when (access) {
                        PhotoAccess.FULL -> {
                            stringResource(R.string.partial_sheet_state_full)
                        }

                        PhotoAccess.PARTIAL -> {
                            stringResource(R.string.partial_sheet_state_selected, selectedPhotoCount)
                        }

                        PhotoAccess.NONE -> {
                            stringResource(R.string.partial_sheet_state_none)
                        }
                    },
                style = MaterialTheme.typography.bodyMedium,
            )
            when (access) {
                PhotoAccess.FULL -> {
                    // Already full: no change-selection or allow-all action. A link to the
                    // system permission page is the most the sheet may offer.
                    TextButton(onClick = { openAppSettings(context) }) {
                        Text(stringResource(R.string.partial_sheet_open_settings))
                    }
                }

                PhotoAccess.PARTIAL -> {
                    Button(onClick = onRequestSelection, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.partial_sheet_add))
                    }
                    OutlinedButton(
                        onClick = { openAppSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.partial_sheet_allow_all))
                    }
                    Text(
                        text = stringResource(R.string.partial_sheet_allow_all_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                PhotoAccess.NONE -> {
                    Button(
                        onClick = {
                            if (permanentlyDenied) openAppSettings(context) else onAllowAll()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.partial_sheet_allow_all))
                    }
                }
            }
            Text(
                text = stringResource(R.string.partial_sheet_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
