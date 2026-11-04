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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SkippedPhotosUiState(
    val loading: Boolean = true,
    val names: List<String> = emptyList(),
    val unavailable: Boolean = false,
)

/** The plain display-name list behind "N photos skipped" (`spec.md` §4.3). */
@HiltViewModel
class SkippedPhotosViewModel
    @Inject
    constructor(
        private val failureLog: FailureLog,
        private val catalog: MediaCatalog,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mutableState = MutableStateFlow(SkippedPhotosUiState())
        val state: StateFlow<SkippedPhotosUiState> = mutableState.asStateFlow()

        init {
            load()
        }

        fun load() {
            scope.launch {
                val skipped = quietly { failureLog.skipped().keys }.orEmpty()
                val photos = quietly { catalog.allMedia(includeVideos = false) }
                val byId = photos?.associateBy { it.id }
                val names =
                    skipped
                        .mapNotNull { byId?.get(it)?.displayName }
                        .sortedBy { it.lowercase() }
                mutableState.value =
                    SkippedPhotosUiState(
                        loading = false,
                        names = names,
                        unavailable = photos == null,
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
