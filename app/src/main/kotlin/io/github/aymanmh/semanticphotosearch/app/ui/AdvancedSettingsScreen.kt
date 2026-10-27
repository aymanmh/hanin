/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.widget.Toast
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsEffect
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsViewModel
import io.github.aymanmh.semanticphotosearch.domain.BackendMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsScreen(onBack: () -> Unit) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var acknowledged by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            val message =
                when (effect) {
                    SettingsEffect.ModelVerificationFailed -> R.string.settings_model_verification_failed
                    SettingsEffect.ChangeFailed -> R.string.settings_change_failed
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
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!acknowledged) {
                Text(
                    text = stringResource(R.string.settings_advanced_warning_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(R.string.settings_advanced_warning_text),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { acknowledged = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_advanced_warning_continue))
                }
            } else {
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

                Text(
                    text = stringResource(R.string.settings_advanced_backend),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.settings.backendMode == BackendMode.AUTO,
                        onClick = { viewModel.setBackendMode(BackendMode.AUTO) },
                        label = { Text(stringResource(R.string.settings_advanced_backend_auto)) },
                    )
                    FilterChip(
                        selected = state.settings.backendMode == BackendMode.GPU,
                        onClick = { viewModel.setBackendMode(BackendMode.GPU) },
                        label = { Text(stringResource(R.string.settings_advanced_backend_gpu)) },
                    )
                    FilterChip(
                        selected = state.settings.backendMode == BackendMode.CPU,
                        onClick = { viewModel.setBackendMode(BackendMode.CPU) },
                        label = { Text(stringResource(R.string.settings_advanced_backend_cpu)) },
                    )
                }
                Text(
                    text = stringResource(R.string.settings_advanced_backend_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()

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
        }
    }
}
