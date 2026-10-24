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
import io.github.aymanmh.semanticphotosearch.domain.IndexedPhoto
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
import java.io.File
import javax.inject.Inject
import kotlin.random.Random

data class StorageUiState(
    val busy: Boolean = false,
    val rowCount: Int = 0,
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
                val random = Random(42)
                val baseDate = 1_700_000_000_000L
                val rows =
                    (0 until FAKE_ROW_COUNT).map { index ->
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
                val count = vectorIndex.count()
                mutableState.update {
                    it.copy(rowCount = count, dbSizeBytes = databaseSize(), error = null)
                }
            }
        }

        fun rebuildCache() {
            launchAction {
                val start = System.nanoTime()
                searchCache.rebuild()
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                mutableState.update {
                    it.copy(rebuildMs = elapsedMs, rowCount = vectorIndex.count(), dbSizeBytes = databaseSize())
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
            mutableState.update { it.copy(rowCount = count, dbSizeBytes = databaseSize()) }
        }

        private fun databaseSize(): Long {
            val base = context.getDatabasePath("photo_index.db")
            return listOf(base, File("${base.path}-wal"), File("${base.path}-shm"))
                .filter { it.isFile }
                .sumOf { it.length() }
        }

        private fun randomUnitVector(random: Random): FloatArray = FloatArray(768) { random.nextFloat() * 2f - 1f }

        private companion object {
            const val FAKE_ROW_COUNT = 10_000
        }
    }
