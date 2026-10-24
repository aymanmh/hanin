/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import io.github.aymanmh.semanticphotosearch.data.model.ModelInstallResult
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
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
            EnginePanel(state = state, viewModel = viewModel)
            HorizontalDivider()
            EvalPanel(state = state, viewModel = viewModel)
            HorizontalDivider()
            StoragePanel(state = storageState, viewModel = storageViewModel)
            state.error?.let { ErrorLine(it) }
        }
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
private fun StoragePanel(
    state: StorageUiState,
    viewModel: StorageViewModel,
) {
    Text(stringResource(R.string.storage_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.storage_rows, state.rowCount))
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

@Module
@InstallIn(SingletonComponent::class)
abstract class DevToolsModule {
    @Binds
    @Singleton
    abstract fun bindDeveloperOptions(impl: DevToolsDeveloperOptions): DeveloperOptions
}
