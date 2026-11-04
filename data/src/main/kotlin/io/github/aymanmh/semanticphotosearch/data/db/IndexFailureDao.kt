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

data class MediaFailureKindRow(
    @ColumnInfo(name = "media_id") val mediaId: Long,
    @ColumnInfo(name = "kind") val kind: String,
)

@Dao
interface IndexFailureDao {
    @Query("SELECT * FROM index_failure WHERE media_id = :id")
    suspend fun get(id: Long): IndexFailureEntity?

    @Query("SELECT * FROM index_failure WHERE attempts >= 3")
    suspend fun skipped(): List<IndexFailureEntity>

    @Query("SELECT media_id, kind FROM index_failure")
    suspend fun failureKinds(): List<MediaFailureKindRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: IndexFailureEntity)

    @Query("DELETE FROM index_failure WHERE media_id IN (:ids) AND kind = :kind")
    suspend fun delete(
        ids: List<Long>,
        kind: String,
    )

    /** Deletes by ID alone: media_id is unique across photos and videos. */
    @Query("DELETE FROM index_failure WHERE media_id IN (:ids)")
    suspend fun deleteAny(ids: List<Long>)

    @Query("DELETE FROM index_failure WHERE kind = :kind")
    suspend fun deleteByKind(kind: String)

    @Query("DELETE FROM index_failure")
    suspend fun clearAll()
}
