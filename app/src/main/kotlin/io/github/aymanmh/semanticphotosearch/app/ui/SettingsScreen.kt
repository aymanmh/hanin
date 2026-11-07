/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.NavKey
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.DeveloperOptions
import io.github.aymanmh.semanticphotosearch.app.permissions.PhotoPermissionState
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberPhotoPermissionLauncher
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberVideoPermissionLauncher
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsEffect
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsUiState
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsViewModel
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.domain.photoAccessSurfaces

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    developerOptions: DeveloperOptions,
    onBack: () -> Unit,
    onOpenDeveloperOptions: (NavKey) -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenExcludedFolders: () -> Unit,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val requestPhotoAccess = rememberPhotoPermissionLauncher { viewModel.onPhotoAccessResult() }
    var pendingVideoEnable by rememberSaveable { mutableStateOf(false) }
    val requestVideoAccess =
        rememberVideoPermissionLauncher { granted ->
            if (pendingVideoEnable) {
                pendingVideoEnable = false
                if (granted) viewModel.setVideoIndexing(true)
            }
        }
    var photoAccessOpen by remember { mutableStateOf(false) }
    var allowAllOpen by remember { mutableStateOf(false) }
    var confirmVideosOn by rememberSaveable { mutableStateOf(false) }
    var confirmVideosOff by rememberSaveable { mutableStateOf(false) }

    val permissionState =
        rememberPhotoPermissionState(
            access = state.access,
            askedBefore = state.settings.photoPermissionAsked,
            selectedPhotoCount = state.selectedPhotoCount,
        )
    val permanentlyDenied = permissionState == PhotoPermissionState.DENIED_PERMANENT
    val surfaces =
        photoAccessSurfaces(
            access = state.access,
            selectedPhotoCount = state.selectedPhotoCount,
            introDismissed = state.settings.partialAccessIntroDismissed,
            resultCount = null,
        )

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            val message =
                when (effect) {
                    SettingsEffect.ModelVerificationFailed -> {
                        R.string.settings_model_verification_failed
                    }

                    SettingsEffect.ChangeFailed -> {
                        R.string.settings_change_failed
                    }

                    SettingsEffect.IndexCleared -> {
                        R.string.settings_index_cleared
                    }

                    SettingsEffect.ModelDeleted -> {
                        R.string.settings_model_deleted
                    }

                    SettingsEffect.SkippedCleared -> {
                        R.string.settings_skipped_cleared
                    }

                    is SettingsEffect.VideoIndexUpdated -> {
                        if (effect.enabled) {
                            R.string.settings_videos_updated_on
                        } else {
                            R.string.settings_videos_updated_off
                        }
                    }

                    is SettingsEffect.ImportFinished -> {
                        importResultMessage(effect.result)
                    }
                }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.back_content_description),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsGroup(
                rows =
                    listOf(
                        {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.settings_media_access)) },
                                supportingContent = {
                                    Text(
                                        photoAccessSubtitle(
                                            subtitle = surfaces.settingsSubtitle,
                                            selectedPhotoCount = state.selectedPhotoCount,
                                            videoAware = state.settings.indexVideos,
                                        ),
                                    )
                                },
                                modifier = Modifier.clickable { photoAccessOpen = true },
                            )
                        },
                        {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.settings_excluded_folders)) },
                                supportingContent = { Text(excludedFoldersSummary(state)) },
                                modifier = Modifier.clickable(onClick = onOpenExcludedFolders),
                            )
                        },
                        {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.settings_search_history)) },
                                supportingContent = { Text(stringResource(R.string.settings_search_history_toggle)) },
                                trailingContent = {
                                    Switch(
                                        checked = state.settings.historyEnabled,
                                        onCheckedChange = viewModel::setHistoryEnabled,
                                    )
                                },
                            )
                            TextButton(
                                onClick = viewModel::clearHistory,
                                enabled = state.recentSearches.isNotEmpty(),
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Text(stringResource(R.string.settings_search_history_clear))
                            }
                        },
                        {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.settings_videos)) },
                                supportingContent = {
                                    Text(
                                        stringResource(
                                            if (state.settings.indexVideos) {
                                                R.string.settings_videos_body_on
                                            } else {
                                                R.string.settings_videos_body_off
                                            },
                                        ),
                                    )
                                },
                                trailingContent = {
                                    Switch(
                                        checked = state.settings.indexVideos,
                                        enabled = !state.busy,
                                        onCheckedChange = { enabled ->
                                            if (enabled) confirmVideosOn = true else confirmVideosOff = true
                                        },
                                    )
                                },
                            )
                        },
                        {
                            SettingsSection(title = stringResource(R.string.settings_storage)) {
                                Text(
                                    stringResource(R.string.settings_storage_model, state.modelSizeBytes / MEGABYTE),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    stringResource(
                                        R.string.settings_storage_database,
                                        state.databaseSizeBytes / MEGABYTE,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (state.settings.indexVideos) {
                                    Text(
                                        stringResource(
                                            R.string.settings_storage_videos,
                                            state.videoCount,
                                            state.frameCount,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        },
                        {
                            SettingsSection(title = stringResource(R.string.settings_retry_skipped)) {
                                OutlinedButton(onClick = viewModel::retrySkipped, enabled = !state.busy) {
                                    Text(stringResource(R.string.settings_retry_skipped))
                                }
                            }
                        },
                    ),
            )
            SettingsGroup(
                rows =
                    buildList {
                        add({
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.settings_advanced)) },
                                supportingContent = { Text(stringResource(R.string.settings_advanced_body)) },
                                modifier = Modifier.clickable(onClick = onOpenAdvanced),
                            )
                        })
                        add({
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.help_title)) },
                                modifier = Modifier.clickable(onClick = onOpenHelp),
                            )
                        })
                        add({
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.settings_about)) },
                                modifier = Modifier.clickable(onClick = onOpenAbout),
                            )
                        })
                        if (developerOptions.isAvailable) {
                            add({ developerOptions.DeveloperEntry(onOpen = onOpenDeveloperOptions) })
                        }
                    },
            )
        }
    }

    if (photoAccessOpen) {
        PhotoAccessSheet(
            access = state.access,
            selectedPhotoCount = state.selectedPhotoCount,
            videoAware = state.settings.indexVideos,
            permanentlyDenied = permanentlyDenied,
            onDismiss = { photoAccessOpen = false },
            onRequestSelection = {
                photoAccessOpen = false
                requestPhotoAccess()
            },
            onAllowAll = requestPhotoAccess,
            onExplainAllowAll = { allowAllOpen = true },
        )
    }
    if (allowAllOpen) {
        AllowAllExplainerSheet(
            onDismiss = { allowAllOpen = false },
            onOpenSettings = { openAppSettings(context) },
        )
    }

    if (confirmVideosOn) {
        val estimate = state.videoEstimate
        val count =
            pluralStringResource(
                R.plurals.settings_videos_count,
                state.eligibleVideoCount,
                state.eligibleVideoCount,
            )
        val total = durationText(state.eligibleVideoDurationMs)
        AlertDialog(
            onDismissRequest = { confirmVideosOn = false },
            title = { Text(stringResource(R.string.settings_videos_on_title)) },
            text = {
                Text(
                    if (estimate != null) {
                        stringResource(
                            R.string.settings_videos_on_text,
                            count,
                            total,
                            durationRangeText(estimate.minMs, estimate.maxMs),
                        )
                    } else {
                        stringResource(R.string.settings_videos_on_text_no_estimate, count, total)
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmVideosOn = false
                        if (hasVideoAccess(context)) {
                            viewModel.setVideoIndexing(true)
                        } else {
                            // The first request may have granted photos only; ask for
                            // READ_MEDIA_VIDEO (or the API 34+ selection grant) before enabling.
                            pendingVideoEnable = true
                            requestVideoAccess()
                        }
                    },
                ) {
                    Text(stringResource(R.string.settings_videos_on_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmVideosOn = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }

    if (confirmVideosOff) {
        val estimate = state.videoEstimate
        val count =
            pluralStringResource(
                R.plurals.settings_videos_count,
                state.videoCount,
                state.videoCount,
            )
        AlertDialog(
            onDismissRequest = { confirmVideosOff = false },
            title = { Text(stringResource(R.string.settings_videos_off_title)) },
            text = {
                Text(
                    if (estimate != null) {
                        stringResource(
                            R.string.settings_videos_off_text,
                            count,
                            durationRangeText(estimate.minMs, estimate.maxMs),
                        )
                    } else {
                        stringResource(R.string.settings_videos_off_text_no_estimate, count)
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmVideosOff = false
                        viewModel.setVideoIndexing(false)
                    },
                ) {
                    Text(stringResource(R.string.settings_videos_off_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmVideosOff = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }
}

@Composable
private fun excludedFoldersSummary(state: SettingsUiState): String {
    val folderCount = state.settings.excludedBucketIds.size
    if (folderCount == 0) return stringResource(R.string.settings_excluded_folders_none)

    val folders = pluralStringResource(R.plurals.settings_excluded_folders_count, folderCount, folderCount)
    // The photo count comes from the already-loaded folder list; no extra MediaStore scan.
    val photos =
        state.folders
            .filter { it.bucketId in state.settings.excludedBucketIds }
            .sumOf { it.photoCount }
    if (photos <= 0) return folders
    val photosText = pluralStringResource(R.plurals.settings_excluded_photos_count, photos, photos)
    return stringResource(R.string.settings_excluded_folders_summary, folders, photosText)
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

/**
 * Renders one group of Settings rows. Dividers are inserted between adjacent rows only, so every
 * row is treated the same way and a new row cannot be added without its divider. The group has no
 * leading or trailing divider; callers separate groups with layout spacing.
 */
@Composable
private fun SettingsGroup(
    modifier: Modifier = Modifier,
    rows: List<@Composable () -> Unit>,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            row()
            if (index != rows.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}

private fun importResultMessage(result: ModelImportResult): Int =
    when (result) {
        ModelImportResult.INSTALLED -> R.string.onboarding_model_import_ok
        ModelImportResult.SIZE_MISMATCH, ModelImportResult.HASH_MISMATCH -> R.string.onboarding_model_import_bad
        ModelImportResult.NO_SPACE -> R.string.onboarding_model_import_space
        ModelImportResult.IO_ERROR -> R.string.onboarding_model_import_io
    }

private const val MEGABYTE = 1024.0 * 1024.0

/** Mirrors `MediaCatalog.videoAccess()`: READ_MEDIA_VIDEO or the API 34+ selection grant. */
private fun hasVideoAccess(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
        PackageManager.PERMISSION_GRANTED ||
        (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                ) == PackageManager.PERMISSION_GRANTED
        )
