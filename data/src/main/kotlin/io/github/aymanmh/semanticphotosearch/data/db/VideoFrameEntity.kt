/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity

/** One kept frame of an indexed video; the requested time is part of the key (rev. 4.0). */
@Entity(tableName = "video_frame", primaryKeys = ["media_id", "frame_ms"])
data class VideoFrameEntity(
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "frame_ms")
    val frameMs: Long,
    @ColumnInfo(name = "embedding")
    val embedding: ByteArray,
    @ColumnInfo(name = "backend")
    val backend: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VideoFrameEntity) return false
        return mediaId == other.mediaId &&
            frameMs == other.frameMs &&
            embedding.contentEquals(other.embedding) &&
            backend == other.backend
    }

    override fun hashCode(): Int {
        var result = mediaId.hashCode()
        result = 31 * result + frameMs.hashCode()
        result = 31 * result + embedding.contentHashCode()
        result = 31 * result + backend.hashCode()
        return result
    }
}
