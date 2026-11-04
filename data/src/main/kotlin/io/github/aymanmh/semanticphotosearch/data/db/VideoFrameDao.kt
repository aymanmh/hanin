/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** One kept frame with its video parent's catalog values, for the search cache rebuild. */
data class VideoFrameWithParentRow(
    @ColumnInfo(name = "media_id") val mediaId: Long,
    @ColumnInfo(name = "frame_ms") val frameMs: Long,
    @ColumnInfo(name = "embedding") val embedding: ByteArray,
    @ColumnInfo(name = "date_taken_ms") val dateTakenMs: Long,
    @ColumnInfo(name = "bucket_id") val bucketId: Long,
    @ColumnInfo(name = "display_name") val displayName: String,
)

@Dao
interface VideoFrameDao {
    @Query("SELECT * FROM video_frame WHERE media_id = :mediaId ORDER BY frame_ms ASC")
    suspend fun frames(mediaId: Long): List<VideoFrameEntity>

    @Query(
        "SELECT f.media_id AS media_id, f.frame_ms AS frame_ms, f.embedding AS embedding, " +
            "i.date_taken_ms AS date_taken_ms, i.bucket_id AS bucket_id, i.display_name AS display_name " +
            "FROM video_frame AS f INNER JOIN video_item AS i ON i.media_id = f.media_id",
    )
    suspend fun allWithParent(): List<VideoFrameWithParentRow>

    /** Nearest requested time; ties go to the earlier frame. */
    @Query(
        "SELECT * FROM video_frame WHERE media_id = :mediaId " +
            "ORDER BY ABS(frame_ms - :timeMs) ASC, frame_ms ASC LIMIT 1",
    )
    suspend fun closest(
        mediaId: Long,
        timeMs: Long,
    ): VideoFrameEntity?

    @Query("SELECT COUNT(*) FROM video_frame")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<VideoFrameEntity>)

    @Query("DELETE FROM video_frame WHERE media_id = :mediaId")
    suspend fun deleteFor(mediaId: Long)

    @Query("DELETE FROM video_frame WHERE media_id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("DELETE FROM video_frame")
    suspend fun clear()
}
