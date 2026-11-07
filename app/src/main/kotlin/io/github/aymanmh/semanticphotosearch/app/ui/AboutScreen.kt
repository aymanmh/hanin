/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.aymanmh.semanticphotosearch.BuildConfig
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.about.AboutEffect
import io.github.aymanmh.semanticphotosearch.app.about.AboutViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    val viewModel: AboutViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val licenses = stringArrayResource(R.array.about_third_party_licenses)
    val shareTitle = stringResource(R.string.about_share_logs_title)
    val emptyLogs = stringResource(R.string.about_export_empty)
    val failedLogs = stringResource(R.string.about_export_failed)
    val gplUrl = stringResource(R.string.about_gpl_url)
    val githubUrl = stringResource(R.string.about_github_url)
    var showApache by rememberSaveable { mutableStateOf(false) }
    val apacheLicense =
        remember {
            context.resources
                .openRawResource(R.raw.apache_2_0)
                .bufferedReader()
                .use { it.readText() }
        }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AboutEffect.ShareLogs -> shareLogs(context, effect.uri, shareTitle)
                AboutEffect.NoLogs -> Toast.makeText(context, emptyLogs, Toast.LENGTH_SHORT).show()
                AboutEffect.ExportFailed -> Toast.makeText(context, failedLogs, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_title)) },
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
            Text(
                text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                style = MaterialTheme.typography.bodyMedium,
            )

            HorizontalDivider()
            Text(stringResource(R.string.about_license_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.about_gpl_notice), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { openUrl(context, gplUrl) }) {
                Text(stringResource(R.string.about_gpl_link))
            }
            TextButton(onClick = { openUrl(context, githubUrl) }) {
                Text(stringResource(R.string.about_source))
            }
            TextButton(onClick = onOpenHelp) {
                Text(stringResource(R.string.help_title))
            }

            HorizontalDivider()
            Text(stringResource(R.string.about_model_license_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.about_model_license_notice), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { showApache = true }) {
                Text(stringResource(R.string.about_model_license_show))
            }

            HorizontalDivider()
            Text(stringResource(R.string.about_third_party_title), style = MaterialTheme.typography.titleMedium)
            licenses.forEach { license ->
                Text(text = license, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider()
            Button(onClick = viewModel::exportLogs, enabled = !state.exportingLogs) {
                Text(
                    stringResource(
                        if (state.exportingLogs) R.string.about_exporting_logs else R.string.about_export_logs,
                    ),
                )
            }
        }
    }

    if (showApache) {
        AlertDialog(
            onDismissRequest = { showApache = false },
            title = { Text(stringResource(R.string.about_model_license_dialog_title)) },
            text = {
                Text(
                    text = apacheLicense,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { showApache = false }) {
                    Text(stringResource(R.string.about_close))
                }
            },
        )
    }
}

private fun openUrl(
    context: Context,
    url: String,
) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

private fun shareLogs(
    context: Context,
    uri: Uri,
    title: String,
) {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    runCatching {
        context.startActivity(Intent.createChooser(send, title))
    }
}
