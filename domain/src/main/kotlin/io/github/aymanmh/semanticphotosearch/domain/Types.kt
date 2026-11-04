/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** MediaStore `_ID`. */
@JvmInline
value class MediaId(
    val value: Long,
)

/** Encoded image bytes (JPEG after preprocessing). Never a Bitmap. */
class EncodedImage(
    val bytes: ByteArray,
    val mimeType: String = "image/jpeg",
)

enum class BackendKind {
    GPU,
    CPU,
}

/** Who is asking for the model engine. */
enum class Engine {
    UI,
    INDEXER,
}

enum class MediaKind {
    PHOTO,
    VIDEO,
}

data class MediaItem(
    val id: MediaId,
    val kind: MediaKind,
    val volume: String, // MediaStore volume name; generation counters are per volume
    val displayName: String,
    val bucketId: Long, // folder
    val bucketName: String,
    val dateTakenMs: Long, // DATE_TAKEN, falling back to DATE_ADDED * 1000
    val generationModified: Long, // GENERATION_MODIFIED. Never DATE_MODIFIED
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long, // 0 for photos
)

data class Folder(
    val bucketId: Long,
    val name: String,
    val photoCount: Int,
    val videoCount: Int,
)
