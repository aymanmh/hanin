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
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IndexStatusUiState(
    val access: PhotoAccess = PhotoAccess.NONE,
    val libraryCount: Int? = null,
    /** Indexed ∩ eligible, the same number the banner and notification use. */
    val indexedCount: Int = 0,
    /** Raw item rows (photos and videos). */
    val databaseRows: Int = 0,
    val indexVideos: Boolean = false,
    val videoLibraryCount: Int = 0,
    val videosIndexed: Int = 0,
    val framesStored: Int = 0,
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
        private val settings: SettingsRepository,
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
                val appSettings = quietly { settings.settings.first() } ?: return@launch
                val includeVideos = appSettings.indexVideos && catalog.videoAccess()
                val media =
                    if (access == PhotoAccess.NONE) {
                        null
                    } else {
                        quietly { catalog.allMedia(includeVideos = includeVideos) }
                    }
                val photos = media?.filter { it.kind == MediaKind.PHOTO }
                val videos = media?.filter { it.kind == MediaKind.VIDEO }
                val indexedIds = quietly { vectorIndex.indexedGenerations().keys }.orEmpty()
                val photosIndexed =
                    photos?.count { it.id in indexedIds && it.bucketId !in appSettings.excludedBucketIds } ?: 0
                val rows = quietly { vectorIndex.count() } ?: 0
                val videosIndexed = quietly { vectorIndex.videoCount() } ?: 0
                val frames = quietly { vectorIndex.frameCount() } ?: 0
                val skipped = quietly { failureLog.skipped().size } ?: 0
                val pending = quietly { runner.pendingCount() }
                mutableState.update {
                    it.copy(
                        access = access,
                        indexVideos = appSettings.indexVideos,
                        libraryCount = photos?.size,
                        videoLibraryCount = videos?.size ?: 0,
                        indexedCount = photosIndexed,
                        databaseRows = rows,
                        videosIndexed = videosIndexed,
                        framesStored = frames,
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
                    // The counters below the progress are not part of IndexProgress. A finished
                    // run must re-read the index, or Advanced keeps showing the pre-run video and
                    // frame counts (D-22).
                    if (progress != null &&
                        (progress.phase == IndexPhase.DONE || progress.phase == IndexPhase.ABORTED)
                    ) {
                        refresh()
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
