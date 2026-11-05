/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aymanmh.semanticphotosearch.app.search.SearchActions
import io.github.aymanmh.semanticphotosearch.app.search.findSimilarInput
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetails
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetailsSource
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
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
        private var fallbackJob: Job? = null
        private var refreshJob: Job? = null
        private var infoJob: Job? = null
        private val indexedCache = mutableMapOf<MediaId, IndexedState>()
        private val indexJobs = mutableMapOf<MediaId, Job>()

        /** Called from the screen's first composition; re-entering a different Viewer resets the state. */
        fun start(
            snapshotToken: Long,
            startId: MediaId,
        ) {
            if (startedToken == snapshotToken && this.startId == startId) return
            startedToken = snapshotToken
            this.startId = startId
            fallbackJob?.cancel()
            refreshJob?.cancel()
            infoJob?.cancel()
            indexJobs.values.forEach { it.cancel() }
            indexedCache.clear()
            indexJobs.clear()
            val stored = snapshots.get(snapshotToken)
            if (!stored.isNullOrEmpty()) {
                mutableState.value = ViewerUiState(routeToken = snapshotToken, snapshot = stored)
                refreshOnResume()
            } else {
                // Process death: the snapshot is gone. The one item in the nav key is rebuilt from
                // MediaStore, which also tells the Viewer whether it is a photo or a video.
                mutableState.value = ViewerUiState(routeToken = snapshotToken)
                fallbackJob =
                    scope.launch {
                        val kind = quietly { detailsSource.details(startId)?.kind } ?: MediaKind.PHOTO
                        if (startedToken != snapshotToken) return@launch
                        mutableState.update {
                            it.copy(snapshot = listOf(ViewerItem(id = startId, kind = kind)))
                        }
                        refreshOnResume()
                    }
            }
        }

        /** Checks the snapshot again on open and on every return to the foreground (D-10). */
        fun refreshOnResume() {
            if (startedToken == null) return
            val snapshot = mutableState.value.snapshot
            if (snapshot.isEmpty()) return
            refreshJob?.cancel()
            refreshJob = scope.launch { refresh(snapshot) }
        }

        /** The pager settled on [id]; drop any other placeholder page and keep this one on screen. */
        fun onPageSettled(id: MediaId) {
            val current = mutableState.value
            val item = current.visible.firstOrNull { it.id == id } ?: current.snapshot.firstOrNull { it.id == id }
            if (current.currentItem?.id == id) {
                item?.let(::ensureIndexed)
                return
            }

            val keep = id.takeIf { it in current.missing }
            val visible = ViewerPaging.visible(current.snapshot, current.missing, keep)
            val index = ViewerPaging.indexFor(current.snapshot, visible, id) ?: visible.indices.firstOrNull()
            val currentItem = index?.let { visible[it] }
            mutableState.update {
                it.copy(
                    visible = visible,
                    currentItem = currentItem,
                    currentIndex = index ?: 0,
                    currentIndexed = currentItem?.id?.let(indexedCache::get)?.indexed,
                    currentFirstFrameMs = currentItem?.id?.let(indexedCache::get)?.firstFrameMs,
                )
            }
            currentItem?.let(::ensureIndexed)
        }

        fun onImageError(
            id: MediaId,
            throwable: Throwable,
        ) {
            Timber.w(viewerErrorLine(ViewerErrorKind.LOAD, id, throwable))
            markMissing(id)
        }

        /**
         * A player error means the file exists but cannot be played: it gets the unplayable
         * placeholder, not the missing-file one, and exactly one safe log line (U-VIEW 12/17).
         */
        fun onPlayerError(
            id: MediaId,
            throwable: Throwable,
        ) {
            Timber.w(viewerErrorLine(ViewerErrorKind.PLAYER, id, throwable))
            mutableState.update { it.copy(unplayable = it.unplayable + id) }
        }

        fun markMissing(id: MediaId) {
            mutableState.update {
                it.copy(
                    loadFailed = it.loadFailed + id,
                    missing = it.missing + id,
                )
            }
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
                        val item = mutableState.value.snapshot.firstOrNull { it.id == id }
                        val kind = item?.kind ?: details.kind
                        val metadata = vectorIndex.metadata()
                        val tokens = settings.settings.first().visionTokens
                        val descriptor = embedderFactory.descriptorFor(tokens)
                        val photoVector = if (kind == MediaKind.PHOTO) vectorIndex.get(id) else null
                        val video = if (kind == MediaKind.VIDEO) vectorIndex.getVideo(id) else null
                        val openedFrameMs = item?.frameMs
                        val openedFrame =
                            if (kind == MediaKind.VIDEO && openedFrameMs != null) {
                                vectorIndex.frame(id, openedFrameMs)
                            } else {
                                null
                            }
                        val indexed =
                            when (kind) {
                                MediaKind.PHOTO -> photoVector != null
                                MediaKind.VIDEO -> video != null
                            }
                        val backend =
                            photoVector?.backend
                                ?: openedFrame?.backend
                                ?: video?.frames?.firstOrNull()?.backend
                        val indexInfo =
                            if (indexed && metadata != null && backend != null) {
                                ViewerIndexInfo(
                                    modelId = metadata.modelId,
                                    quantization = metadata.quantization,
                                    visionTokens = metadata.visionTokens,
                                    backend = backend,
                                )
                            } else {
                                null
                            }
                        val info =
                            ViewerInfo(
                                details = details,
                                index = indexInfo,
                                runtimeVersion = descriptor.runtimeVersion,
                                // Null for a name match: the info sheet then hides "Opened at"
                                // and the backend row and shows "Frames indexed" only.
                                openedAtMs = if (kind == MediaKind.VIDEO) openedFrameMs else null,
                                framesIndexed = if (kind == MediaKind.VIDEO) video?.frames?.size else null,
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

        /**
         * The Viewer's "find similar": the opened frame for a video, the stored vector for a photo.
         * A name-match video uses its earliest indexed frame, resolved by [ensureIndexed]; with no
         * frame the action is disabled and `Similar(video, null)` is never sent (U-VIEW 13, B4).
         */
        fun startFindSimilar(item: ViewerItem) {
            val input =
                findSimilarInput(
                    kind = item.kind,
                    id = item.id,
                    frameMs = item.frameMs,
                    indexed = mutableState.value.currentIndexed == true,
                    firstFrameMs = mutableState.value.currentFirstFrameMs,
                ) ?: return
            searchActions.requestFindSimilar(input.source, item.kind, input.frameMs)
        }

        override fun onCleared() {
            scope.cancel()
        }

        private suspend fun refresh(snapshot: List<ViewerItem>) {
            val existing =
                try {
                    detailsSource.existing(snapshot.map { it.id })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Exception) {
                    Timber.w(viewerErrorLine(ViewerErrorKind.EXISTENCE, currentOrStart(), throwable))
                    showUncheckedSnapshot(snapshot)
                    return
                }

            val before = mutableState.value
            val gone = snapshot.map { it.id }.filterNot { it in existing }.toSet()
            val missing = gone + before.loadFailed.filter { item -> snapshot.any { it.id == item } }
            val keep = if (before.initialized) before.currentId?.takeIf { it in missing } else null
            val visible = ViewerPaging.visible(snapshot, missing, keep)
            val target = if (before.initialized) before.currentId ?: startId else startId
            val index = ViewerPaging.indexFor(snapshot, visible, target) ?: visible.indices.firstOrNull()
            val currentItem = index?.let { visible[it] }
            mutableState.update {
                it.copy(
                    visible = visible,
                    missing = missing,
                    currentItem = currentItem,
                    currentIndex = index ?: 0,
                    initialized = true,
                    currentIndexed = currentItem?.id?.let(indexedCache::get)?.indexed,
                    currentFirstFrameMs = currentItem?.id?.let(indexedCache::get)?.firstFrameMs,
                )
            }
            currentItem?.let(::ensureIndexed)
        }

        /** An existence check that failed leaves the list as it was (or the whole snapshot on open). */
        private fun showUncheckedSnapshot(snapshot: List<ViewerItem>) {
            val current = mutableState.value
            if (current.initialized) return

            val index = ViewerPaging.indexFor(snapshot, snapshot, startId) ?: snapshot.indices.firstOrNull()
            val currentItem = index?.let { snapshot[it] }
            mutableState.update {
                it.copy(
                    visible = snapshot,
                    currentItem = currentItem,
                    currentIndex = index ?: 0,
                    initialized = true,
                    currentIndexed = currentItem?.id?.let(indexedCache::get)?.indexed,
                    currentFirstFrameMs = currentItem?.id?.let(indexedCache::get)?.firstFrameMs,
                )
            }
            currentItem?.let(::ensureIndexed)
        }

        private fun ensureIndexed(item: ViewerItem) {
            val cached = indexedCache[item.id]
            if (cached != null) {
                showIndexed(item.id, cached)
                return
            }
            if (indexJobs[item.id]?.isActive == true) return

            indexJobs[item.id] =
                scope.launch {
                    val state =
                        try {
                            when (item.kind) {
                                MediaKind.PHOTO -> {
                                    IndexedState(vectorIndex.get(item.id) != null, null)
                                }

                                MediaKind.VIDEO -> {
                                    val video = vectorIndex.getVideo(item.id)
                                    IndexedState(
                                        indexed = video != null,
                                        firstFrameMs = video?.frames?.minOfOrNull { it.timeMs },
                                    )
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (throwable: Exception) {
                            Timber.w(viewerErrorLine(ViewerErrorKind.INDEX_QUERY, item.id, throwable))
                            IndexedState(indexed = false, firstFrameMs = null)
                        }
                    indexedCache[item.id] = state
                    showIndexed(item.id, state)
                }
        }

        private fun showIndexed(
            id: MediaId,
            state: IndexedState,
        ) {
            if (mutableState.value.currentId != id) return
            if (mutableState.value.currentIndexed == state.indexed &&
                mutableState.value.currentFirstFrameMs == state.firstFrameMs
            ) {
                return
            }
            mutableState.update {
                it.copy(currentIndexed = state.indexed, currentFirstFrameMs = state.firstFrameMs)
            }
        }

        private data class IndexedState(
            val indexed: Boolean,
            val firstFrameMs: Long?,
        )

        private fun currentOrStart(): MediaId = mutableState.value.currentId ?: startId

        private suspend fun <T> quietly(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
    }
