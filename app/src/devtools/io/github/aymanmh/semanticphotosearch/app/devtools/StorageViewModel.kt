/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import android.content.Context
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.index.PhotoIndexMaintenance
import io.github.aymanmh.semanticphotosearch.data.search.SearchCache
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.FrameSampler
import io.github.aymanmh.semanticphotosearch.domain.IndexedFrame
import io.github.aymanmh.semanticphotosearch.domain.IndexedPhoto
import io.github.aymanmh.semanticphotosearch.domain.IndexedVideo
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import kotlin.random.Random

data class StorageUiState(
    val busy: Boolean = false,
    val rowCount: Int = 0,
    val frameCount: Int = 0,
    val dbSizeBytes: Long = 0,
    val rebuildMs: Long? = null,
    val queryMs: Long? = null,
    val resultCount: Int = 0,
    val topScore: Float? = null,
    val error: String? = null,
)

@HiltViewModel
class StorageViewModel
    @Inject
    constructor(
        private val maintenance: PhotoIndexMaintenance,
        private val vectorIndex: VectorIndex,
        private val searchCache: SearchCache,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(StorageUiState())
        val state: StateFlow<StorageUiState> = mutableState.asStateFlow()

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        init {
            scope.launch { withContext(Dispatchers.IO) { refresh() } }
        }

        fun insertFakeRows() {
            launchAction {
                val startedAt = System.nanoTime()
                val random = Random(42)
                val baseDate = 1_700_000_000_000L
                val rows =
                    (0 until FAKE_PHOTO_COUNT).map { index ->
                        IndexedPhoto(
                            id = MediaId(index.toLong() + 1),
                            volume = "devtools",
                            embedding = Embedding.of(randomUnitVector(random)),
                            backend = BackendKind.CPU,
                            generationModified = 1L,
                            dateTakenMs = baseDate - index * 60_000L,
                            bucketId = (index % 8).toLong(),
                            displayName = "fake_$index.jpg",
                        )
                    }
                vectorIndex.upsert(rows)
                val videos =
                    (0 until FAKE_VIDEO_COUNT).map { index ->
                        fakeVideo(
                            id = FAKE_PHOTO_COUNT + index + 1L,
                            dateTakenMs = baseDate - index * 60_000L,
                            bucketId = (index % 8).toLong(),
                            random = random,
                        )
                    }
                videos.forEach { vectorIndex.upsertVideo(it) }
                val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
                Timber.i(
                    "Dev storage: seeded %d photos and %d frames in %d videos in %d ms",
                    rows.size,
                    videos.sumOf { it.frames.size },
                    videos.size,
                    elapsedMs,
                )
                val count = vectorIndex.count()
                mutableState.update {
                    it.copy(
                        rowCount = count,
                        frameCount = vectorIndex.frameCount(),
                        dbSizeBytes = databaseSize(),
                        error = null,
                    )
                }
            }
        }

        fun rebuildCache() {
            launchAction {
                val start = System.nanoTime()
                searchCache.rebuild()
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                val rows = vectorIndex.count()
                val frames = vectorIndex.frameCount()
                Timber.i("Dev storage: cache rebuild %d ms for %d items and %d frame rows", elapsedMs, rows, frames)
                mutableState.update {
                    it.copy(
                        rebuildMs = elapsedMs,
                        rowCount = rows,
                        frameCount = frames,
                        dbSizeBytes = databaseSize(),
                    )
                }
            }
        }

        fun runQuery() {
            launchAction {
                // Keep the query timing to the ranking itself; rebuild is a separate measurement.
                searchCache.rebuild()
                val query = Embedding.of(randomUnitVector(Random(7)))
                val start = System.nanoTime()
                val results = searchCache.topK(query, SearchFilters(), k = 10)
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                Timber.i("Dev storage: search %d ms, %d results", elapsedMs, results.size)
                mutableState.update {
                    it.copy(
                        queryMs = elapsedMs,
                        resultCount = results.size,
                        topScore = results.firstOrNull()?.score,
                    )
                }
            }
        }

        fun clear() {
            launchAction {
                maintenance.clearAll()
                searchCache.rebuild()
                mutableState.update {
                    it.copy(
                        rowCount = vectorIndex.count(),
                        frameCount = vectorIndex.frameCount(),
                        dbSizeBytes = databaseSize(),
                        rebuildMs = null,
                        queryMs = null,
                        resultCount = 0,
                        topScore = null,
                    )
                }
            }
        }

        override fun onCleared() {
            scope.cancel()
        }

        private fun launchAction(block: suspend () -> Unit) {
            if (mutableState.value.busy) return
            scope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                try {
                    withContext(Dispatchers.IO) { block() }
                } catch (t: Throwable) {
                    mutableState.update { it.copy(error = t.message) }
                } finally {
                    mutableState.update { it.copy(busy = false) }
                }
            }
        }

        private suspend fun refresh() {
            val count = vectorIndex.count()
            mutableState.update {
                it.copy(
                    rowCount = count,
                    frameCount = vectorIndex.frameCount(),
                    dbSizeBytes = databaseSize(),
                )
            }
        }

        private fun fakeVideo(
            id: Long,
            dateTakenMs: Long,
            bucketId: Long,
            random: Random,
        ): IndexedVideo {
            val durationMs = FRAMES_PER_VIDEO * FrameSampler.INTERVAL_MS
            return IndexedVideo(
                id = MediaId(id),
                volume = "devtools",
                generationModified = 1L,
                dateTakenMs = dateTakenMs,
                bucketId = bucketId,
                displayName = "fake_video_$id.mp4",
                durationMs = durationMs,
                frames =
                    FrameSampler.times(durationMs).map { timeMs ->
                        IndexedFrame(
                            timeMs = timeMs,
                            embedding = Embedding.of(randomUnitVector(random)),
                            backend = BackendKind.CPU,
                        )
                    },
            )
        }

        private fun databaseSize(): Long {
            val base = context.getDatabasePath("photo_index.db")
            return listOf(base, File("${base.path}-wal"), File("${base.path}-shm"))
                .filter { it.isFile }
                .sumOf { it.length() }
        }

        private fun randomUnitVector(random: Random): FloatArray = FloatArray(768) { random.nextFloat() * 2f - 1f }

        private companion object {
            const val FAKE_PHOTO_COUNT = 10_000
            const val FAKE_VIDEO_COUNT = 1_000
            const val FRAMES_PER_VIDEO = 12
        }
    }
