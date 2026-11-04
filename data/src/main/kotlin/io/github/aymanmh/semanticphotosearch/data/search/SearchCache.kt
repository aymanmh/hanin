/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.search

import io.github.aymanmh.semanticphotosearch.data.db.Float16Codec
import io.github.aymanmh.semanticphotosearch.data.db.PhotoVectorDao
import io.github.aymanmh.semanticphotosearch.data.db.VideoFrameDao
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.NameMatch
import io.github.aymanmh.semanticphotosearch.domain.ScoredItem
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import io.github.aymanmh.semanticphotosearch.domain.VectorSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SearchCache
    @Inject
    constructor(
        private val vectorDao: PhotoVectorDao,
        private val videoFrameDao: VideoFrameDao,
        vectorIndex: VectorIndex,
        runStore: IndexRunStore,
        coordinator: IndexingCoordinator,
        private val clock: Clock,
    ) : VectorSearch {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val snapshotRef = AtomicReference<CacheSnapshot?>(null)
        private val stale = AtomicBoolean(true)
        private val changeVersion = AtomicLong(0)
        private val rebuilding = AtomicBoolean(false)
        private val bulk = AtomicBoolean(false)
        private val lastRebuildAtMs = AtomicLong(0)
        private val rebuildMutex = Mutex()
        private val policy = RebuildPolicy()

        init {
            scope.launch {
                vectorIndex.changes.collect {
                    changeVersion.incrementAndGet()
                    stale.set(true)
                }
            }
            scope.launch {
                combine(runStore.bulkIndexInProgress, coordinator.state) { bulkFlag, run ->
                    bulkFlag || (run.active && run.backend == BackendKind.GPU)
                }.collect { inBulk -> bulk.set(inBulk) }
            }
        }

        override suspend fun topK(
            query: Embedding,
            filters: SearchFilters,
            k: Int,
            exclude: Set<MediaId>,
        ): List<ScoredItem> = currentSnapshot().topK(query, filters, k, exclude)

        override suspend fun nameMatches(
            queryWords: List<String>,
            filters: SearchFilters,
            cap: Int,
        ): List<NameMatch> = currentSnapshot().nameMatches(queryWords, filters, cap)

        /** Forces a fresh snapshot; used by the dev Storage panel for its timing. */
        suspend fun rebuild() {
            rebuildMutex.withLock { buildAndSet() }
        }

        private suspend fun currentSnapshot(): CacheSnapshot {
            val existing = snapshotRef.get()
            if (existing != null && !stale.get()) return existing
            if (existing != null && rebuilding.get()) return existing
            if (existing != null &&
                !policy.shouldRebuild(clock.nowMs(), lastRebuildAtMs.get(), bulk.get(), true)
            ) {
                return existing
            }

            return rebuildMutex.withLock {
                val current = snapshotRef.get()
                if (current != null && !stale.get()) return@withLock current
                if (current != null &&
                    !policy.shouldRebuild(clock.nowMs(), lastRebuildAtMs.get(), bulk.get(), true)
                ) {
                    return@withLock current
                }
                buildAndSet()
            }
        }

        private suspend fun buildAndSet(): CacheSnapshot {
            rebuilding.set(true)
            val version = changeVersion.get()
            try {
                val rows =
                    withContext(Dispatchers.IO) {
                        val photos =
                            vectorDao.all().map { entity ->
                                CacheRow(
                                    id = entity.mediaId,
                                    embedding = Float16Codec.decode(entity.embedding),
                                    dateTakenMs = entity.dateTakenMs,
                                    bucketId = entity.bucketId,
                                    displayName = entity.displayName,
                                    kind = MediaKind.PHOTO,
                                )
                            }
                        val frames =
                            videoFrameDao.allWithParent().map { row ->
                                CacheRow(
                                    id = row.mediaId,
                                    embedding = Float16Codec.decode(row.embedding),
                                    dateTakenMs = row.dateTakenMs,
                                    bucketId = row.bucketId,
                                    displayName = row.displayName,
                                    kind = MediaKind.VIDEO,
                                    frameMs = row.frameMs,
                                )
                            }
                        photos + frames
                    }
                val built = CacheSnapshot.from(rows)
                snapshotRef.set(built)
                lastRebuildAtMs.set(clock.nowMs())
                stale.set(changeVersion.get() != version)
                return built
            } finally {
                rebuilding.set(false)
            }
        }
    }
