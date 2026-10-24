/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.PhotoCatalog
import io.github.aymanmh.semanticphotosearch.domain.RunIndexing
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IndexUiState(
    val access: PhotoAccess = PhotoAccess.NONE,
    val catalogCount: Int? = null,
    val indexedCount: Int = 0,
    val skippedCount: Int = 0,
    val pendingCount: Int? = null,
    val progress: IndexProgress? = null,
)

@HiltViewModel
class IndexViewModel
    @Inject
    constructor(
        private val catalog: PhotoCatalog,
        private val coordinator: IndexingCoordinator,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val runIndexing: RunIndexing,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(IndexUiState())
        val state: StateFlow<IndexUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch {
                coordinator.progress.collect { progress ->
                    mutableState.update { it.copy(progress = progress) }
                    if (progress?.phase == IndexPhase.DONE || progress?.phase == IndexPhase.ABORTED) {
                        refresh()
                    }
                }
            }
            refresh()
        }

        fun refresh() {
            viewModelScope.launch {
                val access = catalog.accessLevel()
                val catalogCount = if (access == PhotoAccess.NONE) null else quietly { catalog.allPhotos().size }
                val indexed = quietly { vectorIndex.count() } ?: 0
                val skipped = quietly { failureLog.skipped().size } ?: 0
                val pending = quietly { runIndexing.pendingCount() }
                mutableState.update {
                    it.copy(
                        access = access,
                        catalogCount = catalogCount,
                        indexedCount = indexed,
                        skippedCount = skipped,
                        pendingCount = pending,
                    )
                }
            }
        }

        fun run(backend: BackendKind) {
            coordinator.start(IndexTrigger.FIRST_INDEX, backend)
        }

        private suspend fun <T> quietly(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
    }
