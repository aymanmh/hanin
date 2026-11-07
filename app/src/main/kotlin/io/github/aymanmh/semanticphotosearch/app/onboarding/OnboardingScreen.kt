/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.model.DownloadAction
import io.github.aymanmh.semanticphotosearch.app.model.DownloadWaiting
import io.github.aymanmh.semanticphotosearch.app.permissions.PhotoPermissionState
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberBatteryExemptionRequester
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberPhotoPermissionLauncher
import io.github.aymanmh.semanticphotosearch.app.ui.durationRangeText
import io.github.aymanmh.semanticphotosearch.app.ui.durationText
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadWork
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

private const val STEP_COUNT = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val canAskAgain = {
        activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.READ_MEDIA_IMAGES)
        } ?: true
    }
    val requestPhotoAccess =
        rememberPhotoPermissionLauncher {
            // D3: the "asked before" flag is written when the dialog returns, not when it opens.
            viewModel.onPhotoPermissionResult(canAskAgain())
        }
    val requestNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onNotificationsPermissionResult(granted)
        }
    val requestBatteryExemption = rememberBatteryExemptionRequester { viewModel.onBatteryExemptionResult() }
    val importModel =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.importModel(uri)
        }
    var mobileDataDialog by rememberSaveable { mutableStateOf(false) }
    val openAppSettings: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        }
    }
    val requestPermission: () -> Unit = { requestPhotoAccess() }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh(canAskAgain())
        onPauseOrDispose { }
    }
    // 13.5 E: a system Back while the model loads must not leave the step and start another one.
    BackHandler(enabled = state.modelLoad.loading) { }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onboarding_title)) },
            )
        },
        bottomBar = {
            OnboardingActions(
                state = state,
                onBack = viewModel::back,
                onNext = viewModel::next,
                onSkip = viewModel::skipFolders,
                onPhotosOnly = { viewModel.chooseVideos(include = false) },
                onRequestPhotoAccess = requestPermission,
                onOpenAppSettings = openAppSettings,
                modelLoading = state.modelLoad.loading,
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.step == OnboardingStep.PHOTOS) {
                OnboardingWelcomeHeader()
            }
            Text(
                text =
                    stringResource(
                        R.string.onboarding_step,
                        state.step.ordinal + 1,
                        STEP_COUNT,
                    ),
                style = MaterialTheme.typography.labelMedium,
            )
            when (state.step) {
                OnboardingStep.PHOTOS -> {
                    PhotosStep(state = state, onChangeSelection = requestPermission)
                }

                OnboardingStep.MODEL -> {
                    ModelStep(
                        state = state,
                        onDownload = viewModel::download,
                        onPause = viewModel::pauseDownload,
                        onUseMobileData = { mobileDataDialog = true },
                        onImport = { importModel.launch(arrayOf("*/*")) },
                        onClearImportResult = viewModel::clearImportResult,
                    )
                }

                OnboardingStep.VIDEOS -> {
                    VideosStep(state = state)
                }

                OnboardingStep.FOLDERS -> {
                    FoldersStep(
                        state = state,
                        onToggle = viewModel::toggleFolder,
                    )
                }

                OnboardingStep.NOTIFICATIONS -> {
                    NotificationsStep(
                        state = state,
                        onRequestNotifications = {
                            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        onRequestBatteryExemption = {
                            viewModel.onBatteryExemptionRequested()
                            requestBatteryExemption()
                        },
                    )
                }

                OnboardingStep.START -> {
                    StartStep(state = state)
                }
            }
        }
    }

    if (mobileDataDialog) {
        AlertDialog(
            onDismissRequest = { mobileDataDialog = false },
            title = { Text(stringResource(R.string.onboarding_model_mobile_title)) },
            text = { Text(stringResource(R.string.onboarding_model_mobile_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        mobileDataDialog = false
                        viewModel.allowMobileData()
                    },
                ) {
                    Text(stringResource(R.string.onboarding_model_mobile_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { mobileDataDialog = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }
}

@Composable
private fun OnboardingWelcomeHeader() {
    Image(
        painter = painterResource(R.drawable.ic_hanin_mark),
        contentDescription = null,
        modifier = Modifier.size(72.dp),
    )
    Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        text = stringResource(R.string.app_subtitle),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PhotosStep(
    state: OnboardingUiState,
    onChangeSelection: () -> Unit,
) {
    Text(stringResource(R.string.onboarding_photos_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.onboarding_photos_body))
    Text(
        text =
            stringResource(
                when (state.access) {
                    PhotoAccess.FULL -> R.string.onboarding_photos_full
                    PhotoAccess.PARTIAL -> R.string.onboarding_photos_partial
                    PhotoAccess.NONE -> R.string.onboarding_photos_none
                },
            ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.access == PhotoAccess.PARTIAL) {
        OutlinedButton(onClick = onChangeSelection) {
            Text(stringResource(R.string.onboarding_photos_select_more))
        }
    }
    if (state.access == PhotoAccess.NONE && state.permission == PhotoPermissionState.DENIED_PERMANENT) {
        Text(
            stringResource(R.string.onboarding_photos_denied_permanent),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ModelStep(
    state: OnboardingUiState,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onUseMobileData: () -> Unit,
    onImport: () -> Unit,
    onClearImportResult: () -> Unit,
) {
    Text(stringResource(R.string.onboarding_model_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.onboarding_model_body))

    if (state.modelStatus == ModelStatus.READY) {
        Text(
            stringResource(R.string.onboarding_model_ready),
            color = MaterialTheme.colorScheme.primary,
        )
    } else {
        val load = state.modelLoad
        if (load.loading) {
            Text(stringResource(R.string.model_import_loading))
            load.progress?.let { fraction ->
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.model_import_loading_progress, (fraction * 100).toInt()))
            }
        } else {
            Text(stringResource(R.string.onboarding_model_missing))
            val download = state.download
            when (download.status) {
                DownloadStatus.RUNNING -> {
                    Text(
                        stringResource(
                            R.string.onboarding_model_progress,
                            megabytes(download.bytes),
                            megabytes(download.total),
                        ),
                    )
                    LinearProgressIndicator(
                        progress = {
                            if (download.total <= 0) {
                                0f
                            } else {
                                (download.bytes.toFloat() / download.total).coerceIn(0f, 1f)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = onPause) {
                        Text(stringResource(R.string.onboarding_model_pause))
                    }
                }

                DownloadStatus.WAITING -> {
                    Text(
                        stringResource(
                            when (state.downloadWaiting) {
                                DownloadWaiting.WAITING_FOR_WIFI -> R.string.onboarding_model_waiting_wifi
                                DownloadWaiting.WAITING_FOR_NETWORK -> R.string.onboarding_model_waiting_network
                                DownloadWaiting.RESUMING, null -> R.string.onboarding_model_resuming
                            },
                        ),
                    )
                    OutlinedButton(onClick = onPause) {
                        Text(stringResource(R.string.onboarding_model_pause))
                    }
                }

                DownloadStatus.FAILED -> {
                    Text(
                        downloadErrorText(download),
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(onClick = onDownload) {
                        Text(stringResource(R.string.onboarding_model_retry))
                    }
                }

                DownloadStatus.SUCCEEDED -> {
                    Text(
                        stringResource(R.string.onboarding_model_ready),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                DownloadStatus.IDLE -> {
                    Button(onClick = onDownload) {
                        Text(
                            stringResource(
                                if (state.downloadAction == DownloadAction.RESUME) {
                                    R.string.onboarding_model_resume
                                } else {
                                    R.string.onboarding_model_download
                                },
                            ),
                        )
                    }
                }
            }

            if (download.status == DownloadStatus.IDLE) {
                OutlinedButton(onClick = onImport) {
                    Text(stringResource(R.string.onboarding_model_import))
                }
            }
            if (!state.mobileDataAllowed) {
                TextButton(onClick = onUseMobileData) {
                    Text(stringResource(R.string.onboarding_model_use_mobile))
                }
            } else {
                Text(
                    stringResource(R.string.onboarding_model_mobile_allowed),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val importResult = state.importResult
            if (importResult != null && importResult != ModelImportResult.INSTALLED) {
                Text(
                    importResultText(importResult),
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onClearImportResult) {
                    Text(stringResource(R.string.onboarding_import_dismiss))
                }
            }
        }
    }
}

@Composable
private fun VideosStep(state: OnboardingUiState) {
    Text(stringResource(R.string.onboarding_videos_title), style = MaterialTheme.typography.headlineSmall)
    val videosText =
        pluralStringResource(
            R.plurals.onboarding_videos_count,
            state.videoCount,
            state.videoCount,
        )
    val totalDuration = durationText(state.videoDurationMs)
    val estimate = state.videoEstimate
    if (estimate != null) {
        Text(
            stringResource(
                R.string.onboarding_videos_body,
                videosText,
                totalDuration,
                durationRangeText(estimate.minMs, estimate.maxMs),
            ),
        )
    } else {
        Text(
            stringResource(
                R.string.onboarding_videos_body_no_estimate,
                videosText,
                totalDuration,
            ),
        )
    }
    Text(
        stringResource(R.string.onboarding_videos_later),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun FoldersStep(
    state: OnboardingUiState,
    onToggle: (Long) -> Unit,
) {
    Text(stringResource(R.string.onboarding_folders_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.onboarding_folders_body))
    if (state.folders.isEmpty()) {
        Text(
            stringResource(R.string.onboarding_folders_empty),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
            items(state.folders, key = { it.bucketId }) { folder ->
                ListItem(
                    headlineContent = {
                        Text(folder.name.ifBlank { stringResource(R.string.onboarding_folders_unnamed) })
                    },
                    supportingContent = {
                        Text(
                            if (state.indexVideos) {
                                stringResource(R.string.search_folders_counts, folder.photoCount, folder.videoCount)
                            } else {
                                stringResource(R.string.search_folders_count, folder.photoCount)
                            },
                        )
                    },
                    trailingContent = {
                        Checkbox(
                            checked = folder.bucketId in state.excludedBucketIds,
                            onCheckedChange = { onToggle(folder.bucketId) },
                        )
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(folder.bucketId) }
                            .padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun NotificationsStep(
    state: OnboardingUiState,
    onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
) {
    Text(
        stringResource(R.string.onboarding_notifications_title),
        style = MaterialTheme.typography.headlineSmall,
    )
    Text(stringResource(R.string.onboarding_notifications_body))
    if (state.notificationsGranted) {
        Text(
            stringResource(R.string.onboarding_notifications_granted),
            color = MaterialTheme.colorScheme.primary,
        )
    } else {
        Button(onClick = onRequestNotifications) {
            Text(stringResource(R.string.onboarding_notifications_allow))
        }
    }

    Text(
        stringResource(R.string.onboarding_battery_title),
        style = MaterialTheme.typography.titleMedium,
    )
    Text(stringResource(R.string.onboarding_battery_body))
    if (state.batteryExempt) {
        Text(
            stringResource(R.string.onboarding_battery_granted),
            color = MaterialTheme.colorScheme.primary,
        )
    } else {
        OutlinedButton(onClick = onRequestBatteryExemption) {
            Text(stringResource(R.string.onboarding_battery_ask))
        }
    }
}

@Composable
private fun StartStep(state: OnboardingUiState) {
    Text(stringResource(R.string.onboarding_start_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.onboarding_start_body))
    if (state.batteryExempt) {
        Text(
            stringResource(R.string.onboarding_battery_granted),
            color = MaterialTheme.colorScheme.primary,
        )
    } else {
        Text(
            stringResource(R.string.onboarding_start_no_exemption),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OnboardingActions(
    state: OnboardingUiState,
    modelLoading: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onPhotosOnly: () -> Unit,
    onRequestPhotoAccess: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val deniedPermanently =
        state.step == OnboardingStep.PHOTOS &&
            state.access == PhotoAccess.NONE &&
            state.permission == PhotoPermissionState.DENIED_PERMANENT
    // The Scaffold places the bottom bar against the window edge, so the system navigation inset
    // belongs here: the bar's measured height (insets included) is what the content padding uses.
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.step != OnboardingStep.PHOTOS) {
            TextButton(onClick = onBack, enabled = !modelLoading) {
                Text(stringResource(R.string.onboarding_back))
            }
        }
        if (state.step == OnboardingStep.FOLDERS) {
            TextButton(onClick = onSkip, enabled = !modelLoading) {
                Text(stringResource(R.string.onboarding_skip))
            }
        }
        if (state.step == OnboardingStep.VIDEOS) {
            TextButton(onClick = onPhotosOnly, enabled = !modelLoading) {
                Text(stringResource(R.string.onboarding_videos_photos_only))
            }
        }
        Button(
            onClick =
                when {
                    deniedPermanently -> onOpenAppSettings
                    state.step == OnboardingStep.PHOTOS && state.access == PhotoAccess.NONE -> onRequestPhotoAccess
                    else -> onNext
                },
            modifier = Modifier.weight(1f),
            enabled =
                !modelLoading &&
                    when (state.step) {
                        OnboardingStep.PHOTOS -> {
                            true
                        }

                        OnboardingStep.MODEL -> {
                            state.modelStatus == ModelStatus.READY
                        }

                        OnboardingStep.VIDEOS, OnboardingStep.NOTIFICATIONS, OnboardingStep.FOLDERS -> {
                            true
                        }

                        OnboardingStep.START -> {
                            !state.starting && state.modelStatus == ModelStatus.READY &&
                                state.access != PhotoAccess.NONE
                        }
                    },
        ) {
            Text(
                stringResource(
                    when {
                        deniedPermanently -> {
                            R.string.onboarding_photos_open_settings
                        }

                        state.step == OnboardingStep.PHOTOS && state.access == PhotoAccess.NONE -> {
                            R.string.onboarding_photos_grant
                        }

                        state.step == OnboardingStep.START && state.starting -> {
                            R.string.onboarding_starting
                        }

                        state.step == OnboardingStep.START -> {
                            R.string.onboarding_start
                        }

                        state.step == OnboardingStep.VIDEOS -> {
                            R.string.onboarding_videos_include
                        }

                        else -> {
                            R.string.onboarding_continue
                        }
                    },
                ),
            )
        }
    }
}

@Composable
private fun downloadErrorText(download: ModelDownloadUiState): String =
    when (download.error) {
        ModelDownloadWork.Error.SPACE -> {
            stringResource(R.string.onboarding_model_error_space, download.missingMb ?: 0)
        }

        ModelDownloadWork.Error.HASH -> {
            stringResource(R.string.onboarding_model_error_hash)
        }

        ModelDownloadWork.Error.NETWORK -> {
            stringResource(R.string.onboarding_model_error_network)
        }

        ModelDownloadWork.Error.SIZE -> {
            stringResource(R.string.onboarding_model_error_size)
        }

        ModelDownloadWork.Error.IO, null -> {
            stringResource(R.string.onboarding_model_error_io)
        }
    }

@Composable
private fun importResultText(result: ModelImportResult): String =
    when (result) {
        ModelImportResult.SIZE_MISMATCH, ModelImportResult.HASH_MISMATCH -> {
            stringResource(R.string.onboarding_model_import_bad)
        }

        ModelImportResult.NO_SPACE -> {
            stringResource(R.string.onboarding_model_import_space)
        }

        ModelImportResult.IO_ERROR -> {
            stringResource(R.string.onboarding_model_import_io)
        }

        ModelImportResult.INSTALLED -> {
            stringResource(R.string.onboarding_model_import_ok)
        }
    }

private fun megabytes(bytes: Long): Long = (bytes + MEGABYTE - 1) / MEGABYTE

private const val MEGABYTE = 1_000_000L
