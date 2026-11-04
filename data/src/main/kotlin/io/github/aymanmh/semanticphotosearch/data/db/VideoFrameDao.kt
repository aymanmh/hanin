/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface VideoFrameDao {
    @Query("SELECT * FROM video_frame WHERE media_id = :mediaId ORDER BY frame_ms ASC")
    suspend fun frames(mediaId: Long): List<VideoFrameEntity>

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
