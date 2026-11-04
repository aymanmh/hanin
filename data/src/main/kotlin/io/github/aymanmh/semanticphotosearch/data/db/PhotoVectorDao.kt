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

data class MediaGenerationRow(
    @ColumnInfo(name = "media_id") val mediaId: Long,
    @ColumnInfo(name = "generation_modified") val generationModified: Long,
)

data class MediaVolumeRow(
    @ColumnInfo(name = "media_id") val mediaId: Long,
    @ColumnInfo(name = "volume") val volume: String,
)

@Dao
interface PhotoVectorDao {
    @Query("SELECT * FROM photo_vector WHERE media_id = :id")
    suspend fun get(id: Long): PhotoVectorEntity?

    @Query("SELECT * FROM photo_vector")
    suspend fun all(): List<PhotoVectorEntity>

    @Query("SELECT media_id, generation_modified FROM photo_vector")
    suspend fun generations(): List<MediaGenerationRow>

    @Query("SELECT media_id, volume FROM photo_vector")
    suspend fun volumes(): List<MediaVolumeRow>

    @Query("SELECT media_id FROM photo_vector WHERE media_id IN (:ids)")
    suspend fun existingIds(ids: List<Long>): List<Long>

    @Query("SELECT COUNT(*) FROM photo_vector")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<PhotoVectorEntity>)

    @Query("DELETE FROM photo_vector WHERE media_id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("DELETE FROM photo_vector")
    suspend fun clear()
}
