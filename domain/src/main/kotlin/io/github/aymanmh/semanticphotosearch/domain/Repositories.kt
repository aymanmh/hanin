/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.Flow

interface MediaCatalog {
    /**
     * Images and, when [includeVideos], videos, from one Files query. Throws
     * [CatalogUnavailableException] on missing permission or a failed query. Never returns an empty
     * list for a failure.
     */
    suspend fun allMedia(includeVideos: Boolean): List<MediaItem>

    suspend fun folders(includeVideos: Boolean): List<Folder>

    /**
     * Preprocessed (§0.1). Throws [ImageDecodeException] when the bytes were read but cannot be
     * decoded or re-encoded (including ImageDecoder's own DecodeException, which is an IOException
     * and must be wrapped); throws IOException when the file cannot be opened or read.
     */
    suspend fun readImage(id: MediaId): EncodedImage

    fun accessLevel(): PhotoAccess

    /**
     * True when READ_MEDIA_VIDEO or READ_MEDIA_VISUAL_USER_SELECTED is granted (under partial access
     * the selected videos are visible without READ_MEDIA_VIDEO). False otherwise; rare, since the
     * system groups videos with images.
     */
    fun videoAccess(): Boolean

    fun mountedVolumes(): Set<String>

    fun volumeVersions(): Map<String, String>
}

enum class PhotoAccess {
    FULL,
    PARTIAL,
    NONE,
}

class CatalogUnavailableException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** The bytes were read but cannot be decoded or re-encoded. Not an IOException. */
class ImageDecodeException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Implemented in `:data` with MediaMetadataRetriever. */
interface VideoFrameSource {
    /** Opens the video. Throws IOException when it cannot be opened, ImageDecodeException when it has no decodable video track. */
    suspend fun open(id: MediaId): VideoFrameReader
}

interface VideoFrameReader : AutoCloseable {
    /** Nearest keyframe to [timeMs], upright, long side ≤ 1024 px. Throws ImageDecodeException when no frame comes back. */
    suspend fun frameAt(timeMs: Long): VideoFrame

    override fun close()
}

class VideoFrame(
    val image: EncodedImage, // JPEG q90, as for photos
    val luma: ByteArray, // 9 wide × 8 high grayscale, row-major, for FrameHash
)

data class IndexedPhoto(
    val id: MediaId,
    /** MediaStore volume; maps to photo_vector.volume. */
    val volume: String,
    val embedding: Embedding,
    val backend: BackendKind,
    val generationModified: Long,
    val dateTakenMs: Long,
    val bucketId: Long,
    val displayName: String,
)

data class IndexedFrame(
    val timeMs: Long,
    val embedding: Embedding,
    val backend: BackendKind,
)

data class IndexedVideo(
    val id: MediaId,
    val volume: String,
    val generationModified: Long,
    val dateTakenMs: Long,
    val bucketId: Long,
    val displayName: String,
    val durationMs: Long,
    /** Kept frames, ascending [IndexedFrame.timeMs], never empty. */
    val frames: List<IndexedFrame>,
)

interface VectorIndex {
    suspend fun metadata(): IndexMetadata?

    /** One transaction: delete all vectors and failures, write [new] metadata. */
    suspend fun resetFor(new: IndexMetadata)

    suspend fun upsert(photos: List<IndexedPhoto>)

    suspend fun delete(ids: Collection<MediaId>)

    /** For the diff. */
    suspend fun indexedGenerations(): Map<MediaId, Long>

    /** Volume of every indexed row; used by the unmounted-volume guard. */
    suspend fun indexedVolumes(): Map<MediaId, String>

    /** One row, or null if not indexed. Source vector for Similar, Viewer info, "find similar" enablement. */
    suspend fun get(id: MediaId): IndexedPhoto?

    suspend fun count(): Int

    /** Emits whenever a table changes (photo, video or frame); the search cache uses it to mark itself stale. */
    val changes: Flow<Unit>

    /** One transaction: replace all frames of the video, then write its video_item row and clear its failure row. */
    suspend fun upsertVideo(video: IndexedVideo)

    suspend fun getVideo(id: MediaId): IndexedVideo?

    /** The stored frame closest to [timeMs] (ties: the earlier one), or null if the video is not indexed. */
    suspend fun frame(
        id: MediaId,
        timeMs: Long,
    ): IndexedFrame?

    suspend fun videoCount(): Int

    /** Total stored video frames (Advanced → Index status). */
    suspend fun frameCount(): Int

    /** One transaction: empty video_item and video_frame, and remove the index_failure rows of videos. */
    suspend fun deleteAllVideos()
}

data class IndexMetadata(
    val indexKey: String, // EmbedderDescriptor.indexKey
    val modelId: String,
    val runtime: String,
    val quantization: String,
    val visionTokens: Int,
    val dims: Int,
    val createdAtMs: Long,
) {
    companion object {
        fun from(
            d: EmbedderDescriptor,
            createdAtMs: Long,
        ): IndexMetadata =
            IndexMetadata(
                indexKey = d.indexKey,
                modelId = d.modelId,
                runtime = d.runtime,
                quantization = d.quantization,
                visionTokens = d.visionTokens,
                dims = d.dims,
                createdAtMs = createdAtMs,
            )
    }
}

interface FailureLog {
    suspend fun recordFailure(
        id: MediaId,
        kind: MediaKind,
        generationModified: Long,
        reason: FailureReason,
    )

    /**
     * Records a failure that is final on its first attempt (patch 13.4 C): a video with zero
     * decodable frames can never be indexed, so it is skipped at once instead of being retried
     * silently for three runs. The row still carries [reason].
     */
    suspend fun recordSkipped(
        id: MediaId,
        kind: MediaKind,
        generationModified: Long,
        reason: FailureReason,
    ) = repeat(MAX_ATTEMPTS) {
        recordFailure(id, kind, generationModified, reason)
    }

    /** Attempts >= MAX_ATTEMPTS. */
    suspend fun skipped(): Map<MediaId, SkippedPhoto>

    /**
     * Every `index_failure` row, skipped or not, with its kind. Reconcile and the run's removal
     * step use it to prune failure rows whose item is gone from MediaStore: an ID that has no
     * vector row has no other way to be found.
     */
    suspend fun failureKinds(): Map<MediaId, MediaKind>

    suspend fun clear(id: MediaId)

    /** "Retry skipped". */
    suspend fun clearAll()

    companion object {
        const val MAX_ATTEMPTS = 3
    }
}

enum class FailureReason {
    DECODE,
    EMBED,
    IO,
    UNKNOWN,
}

data class SkippedPhoto(
    val id: MediaId,
    val attempts: Int,
    val reason: FailureReason,
    val generationModified: Long,
)

interface SearchHistory {
    /** Newest first, max 20. */
    val recent: Flow<List<String>>

    /** No-op when history is off; de-duplicates. */
    suspend fun add(query: String)

    suspend fun remove(query: String)

    suspend fun clear()
}

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun update(transform: (AppSettings) -> AppSettings)
}
