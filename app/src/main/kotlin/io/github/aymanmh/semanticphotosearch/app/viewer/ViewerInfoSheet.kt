/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewerInfoSheet(
    state: ViewerUiState,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        ViewerInfoContent(state = state)
    }
}

@Composable
private fun ViewerInfoContent(state: ViewerUiState) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.viewer_info_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(modifier = Modifier.height(12.dp))

        val info = state.info
        when {
            state.infoLoading && info == null -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.viewer_info_loading))
                }
            }

            info != null -> {
                ViewerInfoRows(info = info)
            }
        }
    }
}

@Composable
private fun ViewerInfoRows(info: ViewerInfo) {
    val context = LocalContext.current
    val details = info.details
    val size = remember(details.sizeBytes) { Formatter.formatShortFileSize(context, details.sizeBytes) }
    val date =
        remember(details.dateTakenMs) {
            DateFormat
                .getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(details.dateTakenMs))
        }
    val dimensions =
        remember(details.width, details.height, details.orientation) {
            viewerDimensions(details.width, details.height, details.orientation)
        }

    InfoRow(
        label = stringResource(R.string.viewer_info_date_taken),
        value = date,
    )
    InfoRow(
        label = stringResource(R.string.viewer_info_size),
        value = size,
    )
    InfoRow(
        label = stringResource(R.string.viewer_info_dimensions),
        value = stringResource(R.string.viewer_info_dimensions_value, dimensions.width, dimensions.height),
    )
    InfoRow(
        label = stringResource(R.string.viewer_info_path),
        value = viewerPath(details.relativePath, details.displayName, details.volume),
    )
    val rows = viewerInfoRows(details.kind, info.openedAtMs, info.framesIndexed)
    if (details.kind == MediaKind.VIDEO) {
        InfoRow(
            label = stringResource(R.string.viewer_info_duration),
            value = formatMediaTime(details.durationMs),
        )
        if (rows.showOpenedAt) {
            info.openedAtMs?.let { openedAt ->
                InfoRow(
                    label = stringResource(R.string.viewer_info_opened_at),
                    value = formatMediaTime(openedAt),
                )
            }
        }
        if (rows.showFramesIndexed) {
            info.framesIndexed?.let { frames ->
                InfoRow(
                    label = stringResource(R.string.viewer_info_frames_indexed),
                    value = frames.toString(),
                )
            }
        }
    }

    val index = info.index
    if (index == null) {
        Text(
            text = stringResource(R.string.viewer_info_not_indexed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    } else {
        InfoRow(
            label = stringResource(R.string.viewer_info_model),
            value = stringResource(R.string.viewer_info_model_value, index.modelId, index.quantization),
        )
        InfoRow(
            label = stringResource(R.string.viewer_info_token_budget),
            value = index.visionTokens.toString(),
        )
        if (rows.showBackend) {
            InfoRow(
                label = stringResource(R.string.viewer_info_backend),
                value =
                    stringResource(
                        when (index.backend) {
                            BackendKind.GPU -> R.string.viewer_info_backend_value_gpu
                            BackendKind.CPU -> R.string.viewer_info_backend_value_cpu
                        },
                    ),
            )
        }
        InfoRow(
            label = stringResource(R.string.viewer_info_runtime),
            value = stringResource(R.string.viewer_info_runtime_value, info.runtimeVersion),
        )
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}
