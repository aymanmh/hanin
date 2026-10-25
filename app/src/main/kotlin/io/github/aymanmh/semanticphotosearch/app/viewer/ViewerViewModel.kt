/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aymanmh.semanticphotosearch.app.search.SearchActions
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetails
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetailsSource
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class ViewerViewModel
    @Inject
    constructor(
        private val snapshots: ResultsSnapshotHolder,
        private val detailsSource: MediaDetailsSource,
        private val vectorIndex: VectorIndex,
        private val embedderFactory: EmbedderFactory,
        private val settings: SettingsRepository,
        private val searchActions: SearchActions,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mutableState = MutableStateFlow(ViewerUiState())
        val state: StateFlow<ViewerUiState> = mutableState.asStateFlow()

        private var startedToken: Long? = null
        private var startId = MediaId(0)
        private var refreshJob: Job? = null
        private var infoJob: Job? = null
        private val indexedCache = mutableMapOf<MediaId, Boolean>()
        private val indexJobs = mutableMapOf<MediaId, Job>()

        /** Called from the screen's first composition; re-entering a different Viewer resets the state. */
        fun start(
            snapshotToken: Long,
            startId: MediaId,
        ) {
            if (startedToken == snapshotToken && this.startId == startId) return
            startedToken = snapshotToken
            this.startId = startId
            refreshJob?.cancel()
            infoJob?.cancel()
            indexJobs.values.forEach { it.cancel() }
            indexedCache.clear()
            indexJobs.clear()
            val stored = snapshots.get(snapshotToken)
            val snapshot = if (stored.isNullOrEmpty()) listOf(startId) else stored
            mutableState.value = ViewerUiState(routeToken = snapshotToken, snapshot = snapshot)
            refreshOnResume()
        }

        /** Checks the snapshot again on open and on every return to the foreground (D-10). */
        fun refreshOnResume() {
            if (startedToken == null) return
            val snapshot = mutableState.value.snapshot
            if (snapshot.isEmpty()) return
            refreshJob?.cancel()
            refreshJob =
                scope.launch {
                    refresh(snapshot)
                }
        }

        /** The pager settled on [id]; drop any other placeholder page and keep this one on screen. */
        fun onPageSettled(id: MediaId) {
            val current = mutableState.value
            if (current.currentId == id) {
                ensureIndexed(id)
                return
            }

            val keep = id.takeIf { it in current.missing }
            val visible = ViewerPaging.visible(current.snapshot, current.missing, keep)
            val index = ViewerPaging.indexFor(current.snapshot, visible, id) ?: visible.indices.firstOrNull()
            val currentId = index?.let { visible[it] }
            mutableState.update {
                it.copy(
                    visible = visible,
                    currentId = currentId,
                    currentIndex = index ?: 0,
                    currentIndexed = currentId?.let { photoId -> indexedCache[photoId] },
                )
            }
            currentId?.let { ensureIndexed(it) }
        }

        fun onImageError(
            id: MediaId,
            throwable: Throwable,
        ) {
            Timber.w(viewerErrorLine(ViewerErrorKind.LOAD, id, throwable))
            if (id in mutableState.value.loadFailed) return
            mutableState.update {
                it.copy(
                    loadFailed = it.loadFailed + id,
                    missing = it.missing + id,
                )
            }
        }

        fun markMissing(id: MediaId) {
            mutableState.update { it.copy(missing = it.missing + id) }
        }

        fun openInfo(id: MediaId) {
            if (id in mutableState.value.missing) return
            infoJob?.cancel()
            mutableState.update { it.copy(infoOpen = true, infoLoading = true, info = null) }
            infoJob =
                scope.launch {
                    try {
                        val details = detailsSource.details(id)
                        if (details == null) {
                            mutableState.update {
                                it.copy(
                                    infoOpen = false,
                                    infoLoading = false,
                                    missing = it.missing + id,
                                )
                            }
                            return@launch
                        }
                        val vector = vectorIndex.get(id)
                        val metadata = vectorIndex.metadata()
                        val tokens = settings.settings.first().visionTokens
                        val descriptor = embedderFactory.descriptorFor(tokens)
                        val indexInfo =
                            if (vector != null && metadata != null) {
                                ViewerIndexInfo(
                                    modelId = metadata.modelId,
                                    quantization = metadata.quantization,
                                    visionTokens = metadata.visionTokens,
                                    backend = vector.backend,
                                )
                            } else {
                                null
                            }
                        val info =
                            ViewerInfo(
                                details = details,
                                index = indexInfo,
                                runtimeVersion = descriptor.runtimeVersion,
                            )
                        mutableState.update {
                            if (it.currentId != id) it else it.copy(info = info, infoLoading = false)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (throwable: Exception) {
                        Timber.w(viewerErrorLine(ViewerErrorKind.INFO, id, throwable))
                        mutableState.update { it.copy(infoOpen = false, infoLoading = false) }
                    }
                }
        }

        fun dismissInfo() {
            infoJob?.cancel()
            mutableState.update { it.copy(infoOpen = false, infoLoading = false) }
        }

        suspend fun mediaDetails(
            id: MediaId,
            kind: ViewerErrorKind,
        ): MediaDetails? =
            try {
                detailsSource.details(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Exception) {
                Timber.w(viewerErrorLine(kind, id, throwable))
                null
            }

        fun startFindSimilar(id: MediaId) {
            searchActions.requestFindSimilar(id)
        }

        override fun onCleared() {
            scope.cancel()
        }

        private suspend fun refresh(snapshot: List<MediaId>) {
            val existing =
                try {
                    detailsSource.existing(snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Exception) {
                    Timber.w(viewerErrorLine(ViewerErrorKind.EXISTENCE, currentOrStart(), throwable))
                    showUncheckedSnapshot(snapshot)
                    return
                }

            val before = mutableState.value
            val gone = snapshot.filterNot { it in existing }.toSet()
            val missing = gone + before.loadFailed.filter { it in snapshot }
            val keep = if (before.initialized) before.currentId?.takeIf { it in missing } else null
            val visible = ViewerPaging.visible(snapshot, missing, keep)
            val target = if (before.initialized) before.currentId ?: startId else startId
            val index = ViewerPaging.indexFor(snapshot, visible, target) ?: visible.indices.firstOrNull()
            val currentId = index?.let { visible[it] }
            mutableState.update {
                it.copy(
                    visible = visible,
                    missing = missing,
                    currentId = currentId,
                    currentIndex = index ?: 0,
                    initialized = true,
                    currentIndexed = currentId?.let { photoId -> indexedCache[photoId] },
                )
            }
            currentId?.let { ensureIndexed(it) }
        }

        /** An existence check that failed leaves the list as it was (or the whole snapshot on open). */
        private fun showUncheckedSnapshot(snapshot: List<MediaId>) {
            val current = mutableState.value
            if (current.initialized) return

            val index = ViewerPaging.indexFor(snapshot, snapshot, startId) ?: snapshot.indices.firstOrNull()
            val currentId = index?.let { snapshot[it] }
            mutableState.update {
                it.copy(
                    visible = snapshot,
                    currentId = currentId,
                    currentIndex = index ?: 0,
                    initialized = true,
                    currentIndexed = currentId?.let { photoId -> indexedCache[photoId] },
                )
            }
            currentId?.let { ensureIndexed(it) }
        }

        private fun ensureIndexed(id: MediaId) {
            val cached = indexedCache[id]
            if (cached != null) {
                showIndexed(id, cached)
                return
            }
            if (indexJobs[id]?.isActive == true) return

            indexJobs[id] =
                scope.launch {
                    val indexed =
                        try {
                            vectorIndex.get(id) != null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (throwable: Exception) {
                            Timber.w(viewerErrorLine(ViewerErrorKind.INDEX_QUERY, id, throwable))
                            false
                        }
                    indexedCache[id] = indexed
                    showIndexed(id, indexed)
                }
        }

        private fun showIndexed(
            id: MediaId,
            indexed: Boolean,
        ) {
            if (mutableState.value.currentId != id) return
            if (mutableState.value.currentIndexed == indexed) return
            mutableState.update { it.copy(currentIndexed = indexed) }
        }

        private fun currentOrStart(): MediaId = mutableState.value.currentId ?: startId
    }
