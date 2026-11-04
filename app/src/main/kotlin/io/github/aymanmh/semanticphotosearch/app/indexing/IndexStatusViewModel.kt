/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.data.index.IndexingRunner
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SearchableCount
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import io.github.aymanmh.semanticphotosearch.domain.mostImportantPause
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IndexStatusUiState(
    val access: PhotoAccess = PhotoAccess.NONE,
    val libraryCount: Int? = null,
    /** Indexed ∩ eligible, the same number the banner and notification use. */
    val indexedCount: Int = 0,
    /** Raw rows in `photo_vector`. */
    val databaseRows: Int = 0,
    val skipped: Int = 0,
    val pending: Int? = null,
    val active: Boolean = false,
    val waitingForCharger: Boolean = false,
    val waitingPending: Int = 0,
    val phase: IndexPhase? = null,
    val trigger: IndexTrigger? = null,
    val backend: BackendKind? = null,
    val done: Int = 0,
    val total: Int = 0,
    val pauseReasons: Set<PauseReason> = emptySet(),
    val userPaused: Boolean = false,
) {
    val mainPause: PauseReason? get() = mostImportantPause(pauseReasons)
}

/** Read-only index state for Advanced, available in every build (slice 9.2). */
@HiltViewModel
class IndexStatusViewModel
    @Inject
    constructor(
        private val coordinator: IndexingCoordinator,
        private val runner: IndexingRunner,
        private val catalog: MediaCatalog,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val searchableCount: SearchableCount,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mutableState = MutableStateFlow(IndexStatusUiState())
        val state: StateFlow<IndexStatusUiState> = mutableState.asStateFlow()

        init {
            observeCoordinator()
            refresh()
        }

        fun refresh() {
            scope.launch {
                val access = catalog.accessLevel()
                val photos =
                    if (access == PhotoAccess.NONE) {
                        null
                    } else {
                        quietly { catalog.allMedia(includeVideos = false) }
                    }
                val indexed = if (photos == null) 0 else quietly { searchableCount(photos) } ?: 0
                val rows = quietly { vectorIndex.count() } ?: 0
                val skipped = quietly { failureLog.skipped().size } ?: 0
                val pending = quietly { runner.pendingCount() }
                mutableState.update {
                    it.copy(
                        access = access,
                        libraryCount = photos?.size,
                        indexedCount = indexed,
                        databaseRows = rows,
                        skipped = skipped,
                        pending = pending,
                    )
                }
            }
        }

        private fun observeCoordinator() {
            scope.launch {
                coordinator.state.collect { state ->
                    mutableState.update {
                        it.copy(
                            active = state.active,
                            waitingForCharger = state.waitingForCharger,
                            waitingPending = state.waitingPending,
                            trigger = state.trigger,
                            backend = state.backend,
                            phase = state.phase,
                        )
                    }
                }
            }
            scope.launch {
                coordinator.progress.collect { progress ->
                    mutableState.update {
                        it.copy(
                            backend = progress?.backend ?: it.backend,
                            done = progress?.done ?: 0,
                            total = progress?.total ?: 0,
                        )
                    }
                }
            }
            scope.launch {
                coordinator.pauseReasons.collect { reasons ->
                    mutableState.update { it.copy(pauseReasons = reasons) }
                }
            }
            scope.launch {
                coordinator.userPaused.collect { paused ->
                    mutableState.update { it.copy(userPaused = paused) }
                }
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
