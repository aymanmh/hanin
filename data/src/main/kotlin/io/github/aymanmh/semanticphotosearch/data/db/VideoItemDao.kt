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
interface VideoItemDao {
    @Query("SELECT * FROM video_item WHERE media_id = :id")
    suspend fun get(id: Long): VideoItemEntity?

    @Query("SELECT * FROM video_item")
    suspend fun all(): List<VideoItemEntity>

    @Query("SELECT media_id, generation_modified FROM video_item")
    suspend fun generations(): List<MediaGenerationRow>

    @Query("SELECT media_id, volume FROM video_item")
    suspend fun volumes(): List<MediaVolumeRow>

    @Query("SELECT media_id FROM video_item WHERE media_id IN (:ids)")
    suspend fun existingIds(ids: List<Long>): List<Long>

    @Query("SELECT COUNT(*) FROM video_item")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: VideoItemEntity)

    @Query("DELETE FROM video_item WHERE media_id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("DELETE FROM video_item")
    suspend fun clear()
}
