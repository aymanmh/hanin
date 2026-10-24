/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import io.github.aymanmh.semanticphotosearch.data.db.Float16Codec
import io.github.aymanmh.semanticphotosearch.data.db.IndexFailureDao
import io.github.aymanmh.semanticphotosearch.data.db.IndexMetadataDao
import io.github.aymanmh.semanticphotosearch.data.db.IndexMetadataEntity
import io.github.aymanmh.semanticphotosearch.data.db.PhotoIndexDatabase
import io.github.aymanmh.semanticphotosearch.data.db.PhotoVectorDao
import io.github.aymanmh.semanticphotosearch.data.db.PhotoVectorEntity
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.IndexMetadata
import io.github.aymanmh.semanticphotosearch.domain.IndexedPhoto
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VectorIndexImpl
    @Inject
    constructor(
        private val database: PhotoIndexDatabase,
        private val vectorDao: PhotoVectorDao,
        private val metadataDao: IndexMetadataDao,
        private val failureDao: IndexFailureDao,
        private val clock: Clock,
    ) : VectorIndex {
        override suspend fun metadata(): IndexMetadata? =
            metadataDao.get()?.let { entity ->
                IndexMetadata(
                    indexKey = entity.indexKey,
                    modelId = entity.modelId,
                    runtime = entity.runtime,
                    quantization = entity.quantization,
                    visionTokens = entity.visionTokens,
                    dims = entity.dims,
                    createdAtMs = entity.createdAtMs,
                )
            }

        override suspend fun resetFor(new: IndexMetadata) {
            inTransaction {
                vectorDao.clear()
                failureDao.clearAll()
                metadataDao.upsert(
                    IndexMetadataEntity(
                        indexKey = new.indexKey,
                        modelId = new.modelId,
                        runtime = new.runtime,
                        quantization = new.quantization,
                        visionTokens = new.visionTokens,
                        dims = new.dims,
                        createdAtMs = new.createdAtMs,
                    ),
                )
            }
        }

        override suspend fun upsert(photos: List<IndexedPhoto>) {
            if (photos.isEmpty()) return
            val indexedAtMs = clock.nowMs()
            val rows = photos.map { it.toEntity(indexedAtMs) }
            val ids = photos.map { it.id.value }
            inTransaction {
                vectorDao.upsert(rows)
                failureDao.delete(ids)
            }
        }

        override suspend fun delete(ids: Collection<MediaId>) {
            if (ids.isEmpty()) return
            vectorDao.delete(ids.map { it.value })
        }

        override suspend fun indexedGenerations(): Map<MediaId, Long> =
            vectorDao.generations().associate { MediaId(it.mediaId) to it.generationModified }

        override suspend fun indexedVolumes(): Map<MediaId, String> = vectorDao.volumes().associate { MediaId(it.mediaId) to it.volume }

        override suspend fun get(id: MediaId): IndexedPhoto? = vectorDao.get(id.value)?.toIndexedPhoto()

        override suspend fun count(): Int = vectorDao.count()

        override val changes: Flow<Unit> =
            database.invalidationTracker.createFlow("photo_vector").map { }

        private fun IndexedPhoto.toEntity(indexedAtMs: Long): PhotoVectorEntity =
            PhotoVectorEntity(
                mediaId = id.value,
                volume = volume,
                embedding = Float16Codec.encode(embedding.values),
                backend = backend.name,
                generationModified = generationModified,
                dateTakenMs = dateTakenMs,
                bucketId = bucketId,
                displayName = displayName,
                indexedAtMs = indexedAtMs,
            )

        private fun PhotoVectorEntity.toIndexedPhoto(): IndexedPhoto {
            val backend =
                BackendKind.entries.firstOrNull { it.name == this.backend } ?: BackendKind.CPU
            return IndexedPhoto(
                id = MediaId(mediaId),
                volume = volume,
                embedding = Embedding.of(Float16Codec.decode(embedding)),
                backend = backend,
                generationModified = generationModified,
                dateTakenMs = dateTakenMs,
                bucketId = bucketId,
                displayName = displayName,
            )
        }

        private suspend fun <T> inTransaction(block: suspend () -> T): T =
            database.useWriterConnection { transactor ->
                transactor.immediateTransaction { block() }
            }
    }
