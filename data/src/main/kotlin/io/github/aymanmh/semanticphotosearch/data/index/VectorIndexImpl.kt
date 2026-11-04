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
import io.github.aymanmh.semanticphotosearch.data.db.VideoFrameDao
import io.github.aymanmh.semanticphotosearch.data.db.VideoFrameEntity
import io.github.aymanmh.semanticphotosearch.data.db.VideoItemDao
import io.github.aymanmh.semanticphotosearch.data.db.VideoItemEntity
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.IndexMetadata
import io.github.aymanmh.semanticphotosearch.domain.IndexedFrame
import io.github.aymanmh.semanticphotosearch.domain.IndexedPhoto
import io.github.aymanmh.semanticphotosearch.domain.IndexedVideo
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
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
        private val videoItemDao: VideoItemDao,
        private val videoFrameDao: VideoFrameDao,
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
                videoFrameDao.clear()
                videoItemDao.clear()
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
                failureDao.delete(ids, MediaKind.PHOTO.name)
            }
        }

        override suspend fun delete(ids: Collection<MediaId>) {
            if (ids.isEmpty()) return
            val values = ids.map { it.value }
            val photoIds = vectorDao.existingIds(values)
            val videoIds = videoItemDao.existingIds(values)
            inTransaction {
                if (photoIds.isNotEmpty()) {
                    vectorDao.delete(photoIds)
                    failureDao.delete(photoIds, MediaKind.PHOTO.name)
                }
                if (videoIds.isNotEmpty()) {
                    videoFrameDao.delete(videoIds)
                    videoItemDao.delete(videoIds)
                    failureDao.delete(videoIds, MediaKind.VIDEO.name)
                }
            }
        }

        override suspend fun indexedGenerations(): Map<MediaId, Long> {
            val photos = vectorDao.generations().associate { MediaId(it.mediaId) to it.generationModified }
            val videos = videoItemDao.generations().associate { MediaId(it.mediaId) to it.generationModified }
            return photos + videos
        }

        override suspend fun indexedVolumes(): Map<MediaId, String> {
            val photos = vectorDao.volumes().associate { MediaId(it.mediaId) to it.volume }
            val videos = videoItemDao.volumes().associate { MediaId(it.mediaId) to it.volume }
            return photos + videos
        }

        override suspend fun get(id: MediaId): IndexedPhoto? = vectorDao.get(id.value)?.toIndexedPhoto()

        override suspend fun count(): Int = vectorDao.count() + videoItemDao.count()

        override val changes: Flow<Unit> =
            database.invalidationTracker
                .createFlow("photo_vector", "video_item", "video_frame")
                .map { }

        override suspend fun upsertVideo(video: IndexedVideo) {
            require(video.frames.isNotEmpty()) { "A video must have at least one kept frame" }
            val indexedAtMs = clock.nowMs()
            val frames =
                video.frames.map { frame ->
                    VideoFrameEntity(
                        mediaId = video.id.value,
                        frameMs = frame.timeMs,
                        embedding = Float16Codec.encode(frame.embedding.values),
                        backend = frame.backend.name,
                    )
                }
            inTransaction {
                videoFrameDao.deleteFor(video.id.value)
                videoFrameDao.upsert(frames)
                videoItemDao.upsert(
                    VideoItemEntity(
                        mediaId = video.id.value,
                        volume = video.volume,
                        generationModified = video.generationModified,
                        dateTakenMs = video.dateTakenMs,
                        bucketId = video.bucketId,
                        displayName = video.displayName,
                        durationMs = video.durationMs,
                        frameCount = frames.size,
                        indexedAtMs = indexedAtMs,
                    ),
                )
                failureDao.delete(listOf(video.id.value), MediaKind.VIDEO.name)
            }
        }

        override suspend fun getVideo(id: MediaId): IndexedVideo? {
            val item = videoItemDao.get(id.value) ?: return null
            return IndexedVideo(
                id = MediaId(item.mediaId),
                volume = item.volume,
                generationModified = item.generationModified,
                dateTakenMs = item.dateTakenMs,
                bucketId = item.bucketId,
                displayName = item.displayName,
                durationMs = item.durationMs,
                frames = videoFrameDao.frames(id.value).map { it.toIndexedFrame() },
            )
        }

        override suspend fun frame(
            id: MediaId,
            timeMs: Long,
        ): IndexedFrame? {
            if (videoItemDao.get(id.value) == null) return null
            return videoFrameDao.closest(id.value, timeMs)?.toIndexedFrame()
        }

        override suspend fun videoCount(): Int = videoItemDao.count()

        override suspend fun frameCount(): Int = videoFrameDao.count()

        override suspend fun deleteAllVideos() {
            inTransaction {
                videoFrameDao.clear()
                videoItemDao.clear()
                // By kind, so failures of videos that never got an item row are removed too.
                failureDao.deleteByKind(MediaKind.VIDEO.name)
            }
        }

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

        private fun VideoFrameEntity.toIndexedFrame(): IndexedFrame {
            val backend =
                BackendKind.entries.firstOrNull { it.name == this.backend } ?: BackendKind.CPU
            return IndexedFrame(
                timeMs = frameMs,
                embedding = Embedding.of(Float16Codec.decode(embedding)),
                backend = backend,
            )
        }

        private suspend fun <T> inTransaction(block: suspend () -> T): T =
            database.useWriterConnection { transactor ->
                transactor.immediateTransaction { block() }
            }
    }
