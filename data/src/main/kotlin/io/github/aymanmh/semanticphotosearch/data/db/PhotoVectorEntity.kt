/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "photo_vector")
data class PhotoVectorEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "volume")
    val volume: String,
    @ColumnInfo(name = "embedding")
    val embedding: ByteArray,
    @ColumnInfo(name = "backend")
    val backend: String,
    @ColumnInfo(name = "generation_modified")
    val generationModified: Long,
    @ColumnInfo(name = "date_taken_ms")
    val dateTakenMs: Long,
    @ColumnInfo(name = "bucket_id")
    val bucketId: Long,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "indexed_at_ms")
    val indexedAtMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhotoVectorEntity) return false
        return mediaId == other.mediaId &&
            volume == other.volume &&
            embedding.contentEquals(other.embedding) &&
            backend == other.backend &&
            generationModified == other.generationModified &&
            dateTakenMs == other.dateTakenMs &&
            bucketId == other.bucketId &&
            displayName == other.displayName &&
            indexedAtMs == other.indexedAtMs
    }

    override fun hashCode(): Int {
        var result = mediaId.hashCode()
        result = 31 * result + volume.hashCode()
        result = 31 * result + embedding.contentHashCode()
        result = 31 * result + backend.hashCode()
        result = 31 * result + generationModified.hashCode()
        result = 31 * result + dateTakenMs.hashCode()
        result = 31 * result + bucketId.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + indexedAtMs.hashCode()
        return result
    }
}
