/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.search.SkippedMediaRow
import io.github.aymanmh.semanticphotosearch.app.search.SkippedPhotosViewModel
import io.github.aymanmh.semanticphotosearch.app.viewer.formatMediaTime
import io.github.aymanmh.semanticphotosearch.domain.MediaKind

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkippedPhotosScreen(onBack: () -> Unit) {
    val viewModel: SkippedPhotosViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.videoAware) R.string.skipped_media_title else R.string.skipped_photos_title,
                        ),
                    )
                },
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
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                state.loading -> {}

                state.unavailable -> {
                    Text(
                        text =
                            stringResource(
                                if (state.videoAware) {
                                    R.string.skipped_media_unavailable
                                } else {
                                    R.string.skipped_photos_unavailable
                                },
                            ),
                        modifier = Modifier.padding(24.dp),
                    )
                }

                state.rows.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text =
                                stringResource(
                                    if (state.videoAware) R.string.skipped_media_empty else R.string.skipped_photos_empty,
                                ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        // The media ID is Bundle-safe and unique across photos and videos.
                        items(state.rows, key = { it.id.value }) { row ->
                            ListItem(
                                leadingContent = { SkippedMediaTile(row) },
                                headlineContent = {
                                    Text(row.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent =
                                    if (row.kind == MediaKind.VIDEO) {
                                        { Text(formatMediaTime(row.durationMs)) }
                                    } else {
                                        null
                                    },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkippedMediaTile(row: SkippedMediaRow) {
    Box(
        modifier =
            Modifier
                .size(56.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val data =
            if (row.kind == MediaKind.VIDEO) {
                VideoThumbnail(id = row.id, volume = row.volume)
            } else {
                photoUri(volume = row.volume, id = row.id)
            }
        AsyncImage(
            model = data,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (row.kind == MediaKind.VIDEO) {
            Text(
                text = formatMediaTime(row.durationMs),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier =
                    Modifier
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(topStart = 4.dp))
                        .padding(horizontal = 3.dp, vertical = 1.dp),
            )
        }
    }
}
