/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexStatusUiState
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexStatusViewModel
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsEffect
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsUiState
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsViewModel
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsScreen(onBack: () -> Unit) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val indexStatusViewModel: IndexStatusViewModel = hiltViewModel()
    val indexStatus by indexStatusViewModel.state.collectAsState()
    val context = LocalContext.current
    var acknowledged by rememberSaveable { mutableStateOf(false) }
    var confirmClearIndex by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteModel by rememberSaveable { mutableStateOf(false) }
    val importModel =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.importModel(uri)
        }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        indexStatusViewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            val message =
                when (effect) {
                    SettingsEffect.ModelVerificationFailed -> R.string.settings_model_verification_failed
                    SettingsEffect.ChangeFailed -> R.string.settings_change_failed
                    SettingsEffect.IndexCleared -> R.string.settings_index_cleared
                    SettingsEffect.ModelDeleted -> R.string.settings_model_deleted
                    else -> null
                }
            message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_advanced)) },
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
            if (!acknowledged) {
                Text(
                    text = stringResource(R.string.settings_advanced_warning_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Text(
                    text = stringResource(R.string.settings_advanced_warning_text),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Button(
                    onClick = { acknowledged = true },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Text(stringResource(R.string.settings_advanced_warning_continue))
                }
            } else {
                IndexStatusPanel(state = indexStatus, modifier = Modifier.padding(horizontal = 16.dp))
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_advanced_charging)) },
                    supportingContent = { Text(stringResource(R.string.settings_advanced_charging_body)) },
                    trailingContent = {
                        Switch(
                            checked = state.settings.updatesOnlyWhileCharging,
                            onCheckedChange = viewModel::setChargingOnly,
                        )
                    },
                )
                HorizontalDivider()

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_advanced_backend),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.settings.backendMode == BackendMode.AUTO,
                            onClick = { viewModel.setBackendMode(BackendMode.AUTO) },
                            enabled = !state.modelLoad.loading,
                            label = { Text(stringResource(R.string.settings_advanced_backend_auto)) },
                        )
                        FilterChip(
                            selected = state.settings.backendMode == BackendMode.GPU,
                            onClick = { viewModel.setBackendMode(BackendMode.GPU) },
                            enabled = !state.modelLoad.loading,
                            label = { Text(stringResource(R.string.settings_advanced_backend_gpu)) },
                        )
                        FilterChip(
                            selected = state.settings.backendMode == BackendMode.CPU,
                            onClick = { viewModel.setBackendMode(BackendMode.CPU) },
                            enabled = !state.modelLoad.loading,
                            label = { Text(stringResource(R.string.settings_advanced_backend_cpu)) },
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_advanced_backend_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_advanced_quality),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.settings.visionTokens == 70,
                            onClick = { viewModel.setQuality(70) },
                            label = { Text(stringResource(R.string.settings_advanced_quality_70)) },
                            enabled = !state.busy,
                        )
                        FilterChip(
                            selected = state.settings.visionTokens == 140,
                            onClick = { viewModel.setQuality(140) },
                            label = { Text(stringResource(R.string.settings_advanced_quality_140)) },
                            enabled = !state.busy,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_advanced_quality_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.busy) {
                        Text(
                            text = stringResource(R.string.settings_advanced_busy),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_advanced_scores)) },
                    supportingContent = { Text(stringResource(R.string.settings_advanced_scores_body)) },
                    trailingContent = {
                        Switch(
                            checked = state.settings.showMatchScores,
                            onCheckedChange = viewModel::setShowMatchScores,
                        )
                    },
                )
                HorizontalDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_index),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedButton(
                        onClick = { confirmClearIndex = true },
                        enabled = !state.busy,
                    ) {
                        Text(stringResource(R.string.settings_clear_index))
                    }
                }
                HorizontalDivider()
                ModelSection(
                    state = state,
                    onDownload = { viewModel.downloadModel(replace = state.modelStatus == ModelStatus.READY) },
                    onImport = { importModel.launch(arrayOf("*/*")) },
                    onDelete = { confirmDeleteModel = true },
                )
            }
        }
    }

    if (confirmClearIndex) {
        AlertDialog(
            onDismissRequest = { confirmClearIndex = false },
            title = { Text(stringResource(R.string.settings_clear_index_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_index_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearIndex = false
                        viewModel.clearIndex()
                    },
                ) {
                    Text(stringResource(R.string.settings_clear_index_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearIndex = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }

    if (confirmDeleteModel) {
        AlertDialog(
            onDismissRequest = { confirmDeleteModel = false },
            title = { Text(stringResource(R.string.settings_model_delete_confirm_title)) },
            text = { Text(stringResource(R.string.settings_model_delete_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteModel = false
                        viewModel.deleteModel()
                    },
                ) {
                    Text(stringResource(R.string.settings_model_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteModel = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }
}

@Composable
private fun IndexStatusPanel(
    state: IndexStatusUiState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(R.string.index_status_title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.index_status_access, accessLabel(state.access)),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text =
                state.libraryCount?.let {
                    stringResource(R.string.index_status_library, it)
                } ?: stringResource(R.string.index_status_library_unavailable),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(stringResource(R.string.index_status_indexed, state.indexedCount), style = MaterialTheme.typography.bodySmall)
        if (state.indexVideos) {
            Text(
                stringResource(R.string.index_status_videos_library, state.videoLibraryCount),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.index_status_videos_indexed, state.videosIndexed),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.index_status_frames_stored, state.framesStored),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(stringResource(R.string.index_status_rows, state.databaseRows), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.index_status_skipped, state.skipped), style = MaterialTheme.typography.bodySmall)
        Text(
            text =
                state.pending?.let { stringResource(R.string.index_status_pending, it) }
                    ?: stringResource(R.string.index_status_pending_unknown),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = stringResource(R.string.index_status_state, indexStateLabel(state)),
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.active && state.total > 0) {
            Text(
                text = stringResource(R.string.index_status_progress, state.done, state.total),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        state.backend?.let {
            Text(
                text = stringResource(R.string.banner_backend, backendLabel(it)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        state.mainPause?.let {
            Text(
                text = stringResource(R.string.banner_paused, pauseLabel(it)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (state.userPaused) {
            Text(stringResource(R.string.index_status_user_paused), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun accessLabel(access: PhotoAccess): String =
    stringResource(
        when (access) {
            PhotoAccess.FULL -> R.string.index_status_access_full
            PhotoAccess.PARTIAL -> R.string.index_status_access_partial
            PhotoAccess.NONE -> R.string.index_status_access_none
        },
    )

@Composable
private fun indexStateLabel(state: IndexStatusUiState): String {
    if (state.waitingForCharger) return stringResource(R.string.index_status_state_waiting)
    return stringResource(
        when (state.phase) {
            IndexPhase.DIFFING -> R.string.index_status_state_diffing
            IndexPhase.LOADING_MODEL -> R.string.index_status_state_loading
            IndexPhase.PREPARING_GPU -> R.string.index_status_state_preparing_gpu
            IndexPhase.INDEXING -> R.string.index_status_state_indexing
            IndexPhase.PAUSED -> R.string.index_status_state_paused
            IndexPhase.SWITCHING_BACKEND -> R.string.index_status_state_switching
            IndexPhase.DONE -> R.string.index_status_state_done
            IndexPhase.ABORTED -> R.string.index_status_state_aborted
            null -> R.string.index_status_state_idle
        },
    )
}

@Composable
private fun backendLabel(backend: BackendKind): String =
    stringResource(
        when (backend) {
            BackendKind.GPU -> R.string.backend_gpu
            BackendKind.CPU -> R.string.backend_cpu
        },
    )

@Composable
private fun pauseLabel(reason: PauseReason): String =
    stringResource(
        when (reason) {
            PauseReason.THERMAL -> R.string.pause_thermal
            PauseReason.LOW_BATTERY -> R.string.pause_low_battery
            PauseReason.BATTERY_SAVER -> R.string.pause_battery_saver
            PauseReason.USER -> R.string.pause_user
        },
    )

@Composable
private fun ModelSection(
    state: SettingsUiState,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.settings_model), style = MaterialTheme.typography.titleMedium)
        Text(
            text =
                stringResource(
                    if (state.modelStatus == ModelStatus.READY) {
                        R.string.settings_model_installed
                    } else {
                        R.string.settings_model_missing
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (state.downloading) {
            Text(stringResource(R.string.settings_model_downloading), style = MaterialTheme.typography.bodySmall)
        }
        val loading = state.modelLoad.loading
        if (loading) {
            Text(stringResource(R.string.model_import_loading), style = MaterialTheme.typography.bodySmall)
            state.modelLoad.progress?.let { fraction ->
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onDownload, enabled = !state.busy && !state.downloading && !loading) {
                Text(
                    stringResource(
                        if (state.modelStatus == ModelStatus.READY) {
                            R.string.settings_model_replace
                        } else {
                            R.string.settings_model_download
                        },
                    ),
                )
            }
            OutlinedButton(onClick = onImport, enabled = !state.busy && !loading && !state.downloading) {
                Text(stringResource(R.string.settings_model_import))
            }
        }
        if (state.modelStatus == ModelStatus.READY) {
            OutlinedButton(onClick = onDelete, enabled = !state.busy && !loading) {
                Text(stringResource(R.string.settings_model_delete))
            }
        }
        state.importResult?.let { result ->
            if (result != ModelImportResult.INSTALLED) {
                Text(
                    text = stringResource(importResultMessage(result)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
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
