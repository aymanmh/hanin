/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import android.content.Intent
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.DeveloperOptions
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberBatteryExemptionRequester
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberPhotoPermissionLauncher
import io.github.aymanmh.semanticphotosearch.data.model.ModelInstallResult
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import kotlinx.serialization.Serializable
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data object DevTools : NavKey

class DevToolsDeveloperOptions
    @Inject
    constructor() : DeveloperOptions {
        override val isAvailable: Boolean = true

        @OptIn(ExperimentalMaterial3Api::class)
        @Composable
        override fun DeveloperEntry(onOpen: (NavKey) -> Unit) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.developer_options_entry)) },
                modifier = Modifier.clickable { onOpen(DevTools) },
            )
        }

        override fun registerEntries(
            scope: EntryProviderScope<NavKey>,
            onBack: () -> Unit,
        ) {
            scope.entry<DevTools> {
                DevToolsScreen(onBack = onBack)
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevToolsScreen(onBack: () -> Unit) {
    val viewModel: DevToolsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val storageViewModel: StorageViewModel = hiltViewModel()
    val storageState by storageViewModel.state.collectAsState()
    val indexViewModel: IndexViewModel = hiltViewModel()
    val indexState by indexViewModel.state.collectAsState()
    val videoFramesViewModel: VideoFramesViewModel = hiltViewModel()
    val videoFramesState by videoFramesViewModel.state.collectAsState()
    val requestPhotoAccess = rememberPhotoPermissionLauncher { indexViewModel.refresh() }
    val requestBatteryExemption = rememberBatteryExemptionRequester { indexViewModel.refresh() }
    val context = LocalContext.current
    val shareDiagnosticsTitle = stringResource(R.string.devtools_index_share_diagnostics)
    var confirmResetOnboarding by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        indexViewModel.effects.collect { effect ->
            when (effect) {
                is IndexEffect.ShareDiagnostics -> {
                    val send =
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_STREAM, effect.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    context.startActivity(
                        Intent.createChooser(
                            send,
                            shareDiagnosticsTitle,
                        ),
                    )
                }

                IndexEffect.NoDiagnostics -> {
                    Toast
                        .makeText(
                            context,
                            R.string.devtools_index_export_failed,
                            Toast.LENGTH_SHORT,
                        ).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.developer_options_title)) },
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
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ModelPanel(state = state, viewModel = viewModel)
            HorizontalDivider()
            OnboardingPanel(onReset = { confirmResetOnboarding = true })
            HorizontalDivider()
            EnginePanel(state = state, viewModel = viewModel)
            HorizontalDivider()
            EvalPanel(state = state, viewModel = viewModel)
            HorizontalDivider()
            VideoFramesPanel(state = videoFramesState, onStart = videoFramesViewModel::start)
            HorizontalDivider()
            CatalogPanel(state = indexState, onRefresh = indexViewModel::refresh)
            HorizontalDivider()
            StoragePanel(state = storageState, viewModel = storageViewModel)
            HorizontalDivider()
            IndexPanel(
                state = indexState,
                onRequestPermissions = requestPhotoAccess,
                onSetTrigger = indexViewModel::setTrigger,
                onSetBackendMode = indexViewModel::setBackendMode,
                onSetIndexVideos = indexViewModel::setIndexVideos,
                onStartService = indexViewModel::startService,
                onPause = indexViewModel::pause,
                onResume = indexViewModel::resume,
                onRequestBatteryExemption = requestBatteryExemption,
                onExportDiagnostics = indexViewModel::exportDiagnostics,
            )
            state.error?.let { ErrorLine(it) }
        }
    }

    if (confirmResetOnboarding) {
        AlertDialog(
            onDismissRequest = { confirmResetOnboarding = false },
            title = { Text(stringResource(R.string.devtools_reset_onboarding_confirm_title)) },
            text = { Text(stringResource(R.string.devtools_reset_onboarding_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmResetOnboarding = false
                        viewModel.resetOnboarding()
                    },
                ) {
                    Text(stringResource(R.string.devtools_reset_onboarding_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetOnboarding = false }) {
                    Text(stringResource(R.string.devtools_reset_onboarding_cancel))
                }
            },
        )
    }
}

@Composable
private fun OnboardingPanel(onReset: () -> Unit) {
    Text(stringResource(R.string.devtools_onboarding_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.devtools_onboarding_body),
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.devtools_reset_onboarding))
    }
}

@Composable
private fun ModelPanel(
    state: DevToolsUiState,
    viewModel: DevToolsViewModel,
) {
    Text(stringResource(R.string.devtools_model_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.devtools_model_status, modelStatusLabel(state.modelStatus)))
    Text(
        stringResource(R.string.devtools_model_hint),
        style = MaterialTheme.typography.bodySmall,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = viewModel::installModel,
            enabled =
                !state.installingModel &&
                    !state.eval.running &&
                    state.engineState !is EngineState.Loading &&
                    state.engineState !is EngineState.Ready,
        ) {
            Text(stringResource(R.string.devtools_install))
        }
        OutlinedButton(
            onClick = viewModel::verifyModel,
            enabled = !state.verifyingModel,
        ) {
            Text(stringResource(R.string.devtools_verify))
        }
    }
    if (state.installingModel) {
        Text(stringResource(R.string.devtools_install_running))
    }
    state.installResult?.let { Text(modelInstallLabel(it)) }
    state.modelVerified?.let {
        Text(
            stringResource(
                if (it) R.string.devtools_hash_ok else R.string.devtools_hash_failed,
            ),
        )
    }
}

@Composable
private fun EnginePanel(
    state: DevToolsUiState,
    viewModel: DevToolsViewModel,
) {
    Text(stringResource(R.string.devtools_engine_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.devtools_engine_state, engineStateLabel(state.engineState)))
    state.loadMs?.let { Text(stringResource(R.string.devtools_load_time, it)) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { viewModel.load(BackendKind.GPU) },
            enabled = !state.busy && !state.eval.running,
        ) {
            Text(stringResource(R.string.devtools_load_gpu))
        }
        Button(
            onClick = { viewModel.load(BackendKind.CPU) },
            enabled = !state.busy && !state.eval.running,
        ) {
            Text(stringResource(R.string.devtools_load_cpu))
        }
    }
    OutlinedButton(
        onClick = viewModel::unload,
        enabled = !state.busy && !state.eval.running,
    ) {
        Text(stringResource(R.string.devtools_unload))
    }

    OutlinedTextField(
        value = state.query,
        onValueChange = viewModel::setQuery,
        label = { Text(stringResource(R.string.devtools_query_label)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = viewModel::embedText,
            enabled = !state.busy && !state.eval.running,
        ) {
            Text(stringResource(R.string.devtools_embed_text))
        }
        Button(
            onClick = viewModel::embedSampleImage,
            enabled = !state.busy && !state.eval.running,
        ) {
            Text(stringResource(R.string.devtools_embed_image))
        }
    }

    state.textEmbedding?.let { EmbeddingResult(info = it, label = R.string.devtools_text_result) }
    state.imageEmbedding?.let { EmbeddingResult(info = it, label = R.string.devtools_image_result) }
}

@Composable
private fun EmbeddingResult(
    info: EmbeddingInfo,
    label: Int,
) {
    Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(
            R.string.devtools_embedding_values,
            info.firstValues.joinToString(", ") { String.format(Locale.US, "%.4f", it) },
        ),
    )
    Text(stringResource(R.string.devtools_embedding_norm, info.norm))
    Text(stringResource(R.string.devtools_embedding_ms, info.ms))
}

@Composable
private fun EvalPanel(
    state: DevToolsUiState,
    viewModel: DevToolsViewModel,
) {
    Text(stringResource(R.string.devtools_eval_title), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { viewModel.runEval(BackendKind.GPU) },
            enabled = !state.eval.running && !state.busy && !state.installingModel,
        ) {
            Text(stringResource(R.string.devtools_eval_gpu))
        }
        Button(
            onClick = { viewModel.runEval(BackendKind.CPU) },
            enabled = !state.eval.running && !state.busy && !state.installingModel,
        ) {
            Text(stringResource(R.string.devtools_eval_cpu))
        }
    }

    if (state.eval.running) {
        Text(
            stringResource(
                R.string.devtools_eval_images_progress,
                state.eval.imagesDone,
                state.eval.imagesTotal,
            ),
        )
        Text(
            stringResource(
                R.string.devtools_eval_queries_progress,
                state.eval.queriesDone,
                state.eval.queriesTotal,
            ),
        )
    }

    state.eval.recallAt10?.let { recall ->
        Text(stringResource(R.string.devtools_eval_evaluated, state.eval.evaluatedQueries))
        Text(stringResource(R.string.devtools_eval_recall, recall))
        state.eval.mrr?.let { Text(stringResource(R.string.devtools_eval_mrr, it)) }
        state.eval.medianMs?.let { Text(stringResource(R.string.devtools_eval_median, it)) }
        state.eval.p95Ms?.let { Text(stringResource(R.string.devtools_eval_p95, it)) }
        if (state.eval.resultWritten) {
            Text(stringResource(R.string.devtools_eval_written))
        }
    }
}

@Composable
private fun CatalogPanel(
    state: IndexUiState,
    onRefresh: () -> Unit,
) {
    Text(stringResource(R.string.devtools_catalog_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.devtools_catalog_access, accessLabel(state.access)))
    if (state.photoCount != null) {
        Text(stringResource(R.string.devtools_catalog_photos, state.photoCount))
    } else {
        Text(stringResource(R.string.devtools_catalog_photos_unavailable))
    }
    if (state.videoAccess) {
        state.videoCount?.let { Text(stringResource(R.string.devtools_catalog_videos, it)) }
        Text(
            stringResource(
                R.string.devtools_catalog_video_access,
                stringResource(R.string.devtools_yes),
            ),
        )
    } else {
        Text(
            stringResource(
                R.string.devtools_catalog_video_access,
                stringResource(R.string.devtools_no),
            ),
        )
    }
    OutlinedButton(onClick = onRefresh) {
        Text(stringResource(R.string.devtools_catalog_refresh))
    }
}

@Composable
private fun VideoFramesPanel(
    state: VideoFramesUiState,
    onStart: () -> Unit,
) {
    Text(stringResource(R.string.devtools_video_frames_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.devtools_video_frames_body),
        style = MaterialTheme.typography.bodySmall,
    )
    Button(onClick = onStart, enabled = !state.running) {
        Text(stringResource(R.string.devtools_video_frames_start))
    }
    if (state.running) {
        Text(
            stringResource(
                R.string.devtools_video_frames_progress,
                state.videosDone,
                state.videosTotal,
                state.framesDone,
                state.framesTotal,
            ),
        )
    }
    if (state.videosFailed > 0) {
        Text(stringResource(R.string.devtools_video_frames_failed, state.videosFailed))
    }
    state.outputDir?.let {
        Text(
            stringResource(R.string.devtools_video_frames_output, it),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    val median = state.medianMs
    val p95 = state.p95Ms
    if (median != null && p95 != null) {
        Text(stringResource(R.string.devtools_video_frames_summary, median, p95))
    }
    state.error?.let { Text(videoFramesErrorLabel(it), color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun videoFramesErrorLabel(error: VideoFramesError): String =
    when (error) {
        VideoFramesError.NO_VIDEO_ACCESS -> stringResource(R.string.devtools_video_frames_no_video_access)
        VideoFramesError.CATALOG_FAILED -> stringResource(R.string.devtools_video_frames_catalog_failed)
        VideoFramesError.NO_VIDEOS -> stringResource(R.string.devtools_video_frames_no_videos)
        VideoFramesError.WRITE_FAILED -> stringResource(R.string.devtools_video_frames_write_failed)
    }

@Composable
private fun StoragePanel(
    state: StorageUiState,
    viewModel: StorageViewModel,
) {
    Text(stringResource(R.string.storage_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.storage_rows, state.rowCount))
    Text(stringResource(R.string.storage_frames, state.frameCount))
    Text(stringResource(R.string.storage_db_size, state.dbSizeBytes / (1024.0 * 1024.0)))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = viewModel::insertFakeRows, enabled = !state.busy) {
            Text(stringResource(R.string.storage_insert))
        }
        Button(onClick = viewModel::rebuildCache, enabled = !state.busy) {
            Text(stringResource(R.string.storage_rebuild))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = viewModel::runQuery, enabled = !state.busy) {
            Text(stringResource(R.string.storage_query))
        }
        OutlinedButton(onClick = viewModel::clear, enabled = !state.busy) {
            Text(stringResource(R.string.storage_clear))
        }
    }
    if (state.busy) {
        Text(stringResource(R.string.storage_busy))
    }
    state.rebuildMs?.let { Text(stringResource(R.string.storage_rebuild_time, it)) }
    state.queryMs?.let {
        Text(stringResource(R.string.storage_query_time, it, state.resultCount))
    }
    state.topScore?.let { Text(stringResource(R.string.storage_top_score, it)) }
    state.error?.let {
        Text(
            stringResource(R.string.storage_error, it),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun IndexPanel(
    state: IndexUiState,
    onRequestPermissions: () -> Unit,
    onSetTrigger: (IndexTrigger) -> Unit,
    onSetBackendMode: (BackendMode) -> Unit,
    onSetIndexVideos: (Boolean) -> Unit,
    onStartService: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onExportDiagnostics: () -> Unit,
) {
    Text(stringResource(R.string.devtools_index_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.devtools_index_access, accessLabel(state.access)))
    val catalogCount = state.catalogCount
    if (catalogCount != null) {
        Text(stringResource(R.string.devtools_index_catalog_count, catalogCount))
    } else {
        Text(stringResource(R.string.devtools_index_catalog_unavailable))
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onRequestPermissions) {
            Text(stringResource(R.string.devtools_index_request_permission))
        }
        OutlinedButton(onClick = onRequestBatteryExemption) {
            Text(stringResource(R.string.devtools_index_request_battery))
        }
    }
    Text(
        stringResource(
            R.string.devtools_index_battery_exempt,
            stringResource(
                if (state.batteryExempt) {
                    R.string.devtools_index_battery_yes
                } else {
                    R.string.devtools_index_battery_no
                },
            ),
        ),
    )

    Text(
        stringResource(
            R.string.devtools_index_backend_mode,
            backendModeLabel(state.backendMode),
        ),
        style = MaterialTheme.typography.titleSmall,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.backendMode == BackendMode.AUTO,
            onClick = { onSetBackendMode(BackendMode.AUTO) },
            label = { Text(stringResource(R.string.devtools_index_backend_auto)) },
        )
        FilterChip(
            selected = state.backendMode == BackendMode.GPU,
            onClick = { onSetBackendMode(BackendMode.GPU) },
            label = { Text(stringResource(R.string.devtools_gpu)) },
        )
        FilterChip(
            selected = state.backendMode == BackendMode.CPU,
            onClick = { onSetBackendMode(BackendMode.CPU) },
            label = { Text(stringResource(R.string.devtools_cpu)) },
        )
    }

    FilterChip(
        selected = state.indexVideos,
        onClick = { onSetIndexVideos(!state.indexVideos) },
        label = { Text(stringResource(R.string.devtools_index_videos)) },
    )

    Text(stringResource(R.string.devtools_index_trigger), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.trigger == IndexTrigger.FIRST_INDEX,
            onClick = { onSetTrigger(IndexTrigger.FIRST_INDEX) },
            label = { Text(stringResource(R.string.devtools_index_trigger_first)) },
        )
        FilterChip(
            selected = state.trigger == IndexTrigger.APP_OPEN,
            onClick = { onSetTrigger(IndexTrigger.APP_OPEN) },
            label = { Text(stringResource(R.string.devtools_index_trigger_app_open)) },
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onStartService, enabled = !state.active) {
            Text(
                stringResource(
                    if (state.trigger == IndexTrigger.FIRST_INDEX) {
                        R.string.devtools_index_start_first_service
                    } else {
                        R.string.devtools_index_start_update_service
                    },
                ),
            )
        }
        Button(
            onClick = if (state.userPaused) onResume else onPause,
            enabled = state.active,
        ) {
            Text(
                stringResource(
                    if (state.userPaused) {
                        R.string.devtools_index_resume_action
                    } else {
                        R.string.devtools_index_pause_action
                    },
                ),
            )
        }
    }

    val pending = state.pendingCount
    if (pending != null) {
        Text(stringResource(R.string.devtools_index_counts, state.indexedCount, state.skippedCount, pending))
    } else {
        Text(
            stringResource(
                R.string.devtools_index_counts_pending_unknown,
                state.indexedCount,
                state.skippedCount,
            ),
        )
    }

    Text(
        stringResource(
            R.string.devtools_index_coordinator,
            stringResource(
                if (state.active) {
                    R.string.devtools_index_coordinator_active
                } else {
                    R.string.devtools_index_coordinator_idle
                },
            ),
        ),
    )
    state.backend?.let {
        Text(stringResource(R.string.devtools_index_coordinator_backend, backendLabel(it)))
    }
    state.activeTrigger?.let {
        Text(stringResource(R.string.devtools_index_coordinator_trigger, it.name))
    }
    Text(
        stringResource(
            R.string.devtools_index_coordinator_pauses,
            pauseReasonsLabel(state.pauseReasons),
        ),
    )
    if (state.usingCpuFallback) {
        Text(stringResource(R.string.devtools_index_using_cpu))
    }
    if (state.escalationPostponed) {
        Text(stringResource(R.string.devtools_index_escalation_postponed))
    }
    if (state.samsungDelayHint) {
        Text(stringResource(R.string.devtools_index_samsung_hint))
    }

    state.progress?.let { IndexProgressDetails(it) }

    Text(
        stringResource(R.string.devtools_index_diagnostics),
        style = MaterialTheme.typography.titleSmall,
    )
    if (state.diagnosticsLines.isEmpty()) {
        Text(stringResource(R.string.devtools_index_diagnostics_empty))
    } else {
        for (line in state.diagnosticsLines) {
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
    OutlinedButton(onClick = onExportDiagnostics) {
        Text(stringResource(R.string.devtools_index_export_diagnostics))
    }
}

@Composable
private fun pauseReasonsLabel(reasons: Set<PauseReason>): String {
    if (reasons.isEmpty()) return stringResource(R.string.devtools_index_coordinator_no_pauses)
    val order =
        listOf(
            PauseReason.USER,
            PauseReason.LOW_BATTERY,
            PauseReason.BATTERY_SAVER,
            PauseReason.THERMAL,
        )
    var text = ""
    for (reason in order) {
        if (reason in reasons) {
            if (text.isNotEmpty()) text += ", "
            text += pauseLabel(reason)
        }
    }
    return text
}

@Composable
private fun IndexProgressDetails(progress: IndexProgress) {
    Text(stringResource(R.string.devtools_index_phase, phaseLabel(progress.phase)))
    if (progress.phase == IndexPhase.INDEXING || progress.phase == IndexPhase.PAUSED) {
        Text(stringResource(R.string.devtools_index_progress, progress.done, progress.total))
        progress.msPerPhoto?.let { Text(stringResource(R.string.devtools_index_ms_per_photo, it)) }
        Text(etaLabel(progress.eta))
    }
    progress.pause?.let { Text(stringResource(R.string.devtools_index_pause, pauseLabel(it))) }
    progress.abort?.let { abort ->
        val isError = abort != AbortReason.EMPTY_GALLERY
        Text(
            abortLabel(abort),
            color =
                if (isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
    }
}

@Composable
private fun accessLabel(access: PhotoAccess): String =
    when (access) {
        PhotoAccess.FULL -> stringResource(R.string.devtools_index_access_full)
        PhotoAccess.PARTIAL -> stringResource(R.string.devtools_index_access_partial)
        PhotoAccess.NONE -> stringResource(R.string.devtools_index_access_none)
    }

@Composable
private fun phaseLabel(phase: IndexPhase): String =
    when (phase) {
        IndexPhase.DIFFING -> stringResource(R.string.devtools_index_phase_diffing)
        IndexPhase.LOADING_MODEL -> stringResource(R.string.devtools_index_phase_loading)
        IndexPhase.PREPARING_GPU -> stringResource(R.string.devtools_index_phase_preparing_gpu)
        IndexPhase.INDEXING -> stringResource(R.string.devtools_index_phase_indexing)
        IndexPhase.PAUSED -> stringResource(R.string.devtools_index_phase_paused)
        IndexPhase.SWITCHING_BACKEND -> stringResource(R.string.devtools_index_phase_switching)
        IndexPhase.DONE -> stringResource(R.string.devtools_index_phase_done)
        IndexPhase.ABORTED -> stringResource(R.string.devtools_index_phase_aborted)
    }

@Composable
private fun pauseLabel(reason: PauseReason): String =
    when (reason) {
        PauseReason.THERMAL -> stringResource(R.string.devtools_index_pause_thermal)
        PauseReason.LOW_BATTERY -> stringResource(R.string.devtools_index_pause_low_battery)
        PauseReason.BATTERY_SAVER -> stringResource(R.string.devtools_index_pause_battery_saver)
        PauseReason.USER -> stringResource(R.string.devtools_index_pause_user)
    }

@Composable
private fun abortLabel(reason: AbortReason): String =
    when (reason) {
        AbortReason.NO_PERMISSION -> stringResource(R.string.devtools_index_abort_no_permission)
        AbortReason.CATALOG_FAILED -> stringResource(R.string.devtools_index_abort_catalog_failed)
        AbortReason.EMPTY_GALLERY -> stringResource(R.string.devtools_index_abort_empty_gallery)
        AbortReason.MODEL_MISSING -> stringResource(R.string.devtools_index_abort_model_missing)
        AbortReason.ENGINE_FAILED -> stringResource(R.string.devtools_index_abort_engine_failed)
        AbortReason.INDEX_MISMATCH -> stringResource(R.string.devtools_index_abort_index_mismatch)
    }

@Composable
private fun etaLabel(eta: Eta): String =
    when (eta) {
        Eta.Unknown -> {
            stringResource(R.string.devtools_index_eta_unknown)
        }

        is Eta.Range -> {
            stringResource(
                R.string.devtools_index_eta_range,
                eta.minMs / 1_000L,
                eta.maxMs / 1_000L,
            )
        }

        is Eta.Single -> {
            stringResource(R.string.devtools_index_eta_single, eta.ms / 1_000L)
        }
    }

@Composable
private fun ErrorLine(error: DevToolsError) {
    val text =
        when (error) {
            DevToolsError.NoEvalData -> {
                stringResource(R.string.devtools_no_eval_data)
            }

            DevToolsError.NoEvalImages -> {
                stringResource(R.string.devtools_no_eval_images)
            }

            DevToolsError.EvalWriteFailed -> {
                stringResource(R.string.devtools_eval_write_failed)
            }

            is DevToolsError.Failure -> {
                stringResource(R.string.devtools_error_format, error.message ?: "")
            }
        }
    Text(text, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun modelStatusLabel(status: ModelStatus): String =
    when (status) {
        ModelStatus.READY -> stringResource(R.string.devtools_model_ready)
        ModelStatus.MISSING -> stringResource(R.string.devtools_model_missing)
    }

@Composable
private fun modelInstallLabel(result: ModelInstallResult): String =
    when (result) {
        ModelInstallResult.INSTALLED -> stringResource(R.string.devtools_install_installed)
        ModelInstallResult.SOURCE_MISSING -> stringResource(R.string.devtools_install_source_missing)
        ModelInstallResult.SIZE_MISMATCH -> stringResource(R.string.devtools_install_size_mismatch)
        ModelInstallResult.HASH_MISMATCH -> stringResource(R.string.devtools_install_hash_mismatch)
        ModelInstallResult.IO_ERROR -> stringResource(R.string.devtools_install_io_error)
    }

@Composable
private fun engineStateLabel(state: EngineState): String =
    when (state) {
        EngineState.Unloaded -> {
            stringResource(R.string.devtools_state_unloaded)
        }

        is EngineState.Loading -> {
            stringResource(R.string.devtools_state_loading, backendLabel(state.backend))
        }

        is EngineState.Ready -> {
            stringResource(R.string.devtools_state_ready, backendLabel(state.backend))
        }

        is EngineState.Failed -> {
            stringResource(R.string.devtools_state_failed, backendLabel(state.backend))
        }
    }

@Composable
private fun backendLabel(backend: BackendKind): String =
    when (backend) {
        BackendKind.GPU -> stringResource(R.string.devtools_gpu)
        BackendKind.CPU -> stringResource(R.string.devtools_cpu)
    }

@Composable
private fun backendModeLabel(mode: BackendMode): String =
    when (mode) {
        BackendMode.AUTO -> stringResource(R.string.devtools_index_backend_auto)
        BackendMode.GPU -> stringResource(R.string.devtools_gpu)
        BackendMode.CPU -> stringResource(R.string.devtools_cpu)
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class DevToolsModule {
    @Binds
    @Singleton
    abstract fun bindDeveloperOptions(impl: DevToolsDeveloperOptions): DeveloperOptions
}
