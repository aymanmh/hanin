/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SkippedPhotosUiState(
    val loading: Boolean = true,
    val rows: List<SkippedMediaRow> = emptyList(),
    val videoAware: Boolean = false,
    val unavailable: Boolean = false,
)

/** The plain display-name list behind "N photos skipped" (`spec.md` §4.3), videos included. */
@HiltViewModel
class SkippedPhotosViewModel
    @Inject
    constructor(
        private val failureLog: FailureLog,
        private val catalog: MediaCatalog,
        private val settings: SettingsRepository,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mutableState = MutableStateFlow(SkippedPhotosUiState())
        val state: StateFlow<SkippedPhotosUiState> = mutableState.asStateFlow()

        init {
            load()
        }

        fun load() {
            scope.launch {
                val skipped = quietly { failureLog.skipped() }.orEmpty()
                val indexVideos = quietly { settings.settings.first().indexVideos } ?: false
                val includeVideos = indexVideos && catalog.videoAccess()
                val media = quietly { catalog.allMedia(includeVideos = includeVideos) }
                val rows =
                    if (media == null) {
                        emptyList()
                    } else {
                        skippedMediaRows(skipped, media, videoAware = indexVideos)
                    }
                mutableState.value =
                    SkippedPhotosUiState(
                        loading = false,
                        rows = rows,
                        videoAware = indexVideos,
                        unavailable = media == null,
                    )
            }
        }

        override fun onCleared() {
            scope.cancel()
        }

        private suspend fun <T> quietly(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
    }
