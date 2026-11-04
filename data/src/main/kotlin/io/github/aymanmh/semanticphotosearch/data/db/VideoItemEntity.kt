/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** One indexed video (rev. 4.0). Its frames live in `video_frame`. */
@Entity(tableName = "video_item")
data class VideoItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "volume")
    val volume: String,
    @ColumnInfo(name = "generation_modified")
    val generationModified: Long,
    @ColumnInfo(name = "date_taken_ms")
    val dateTakenMs: Long,
    @ColumnInfo(name = "bucket_id")
    val bucketId: Long,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "frame_count")
    val frameCount: Int,
    @ColumnInfo(name = "indexed_at_ms")
    val indexedAtMs: Long,
)
