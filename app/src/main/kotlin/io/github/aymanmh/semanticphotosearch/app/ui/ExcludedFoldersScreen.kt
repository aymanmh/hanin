/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.settings.SettingsViewModel

/** Full-screen replacement for the old excluded-folders bottom sheet (slice 9.5). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcludedFoldersScreen(onBack: () -> Unit) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) { viewModel.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_excluded_folders)) },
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_excluded_folders_body),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (state.folders.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.settings_excluded_folders_empty),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                }
            } else {
                items(state.folders, key = { it.bucketId }) { folder ->
                    ListItem(
                        headlineContent = {
                            Text(folder.name.ifBlank { stringResource(R.string.settings_excluded_folders) })
                        },
                        supportingContent = {
                            Text(
                                if (state.settings.indexVideos) {
                                    stringResource(R.string.search_folders_counts, folder.photoCount, folder.videoCount)
                                } else {
                                    stringResource(R.string.search_folders_count, folder.photoCount)
                                },
                            )
                        },
                        trailingContent = {
                            Checkbox(
                                checked = folder.bucketId in state.settings.excludedBucketIds,
                                onCheckedChange = null,
                            )
                        },
                        modifier = Modifier.clickable { viewModel.toggleExcludedFolder(folder.bucketId) },
                    )
                }
            }
        }
    }
}
