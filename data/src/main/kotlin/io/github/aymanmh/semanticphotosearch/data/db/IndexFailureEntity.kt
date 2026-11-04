/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "index_failure")
data class IndexFailureEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "attempts")
    val attempts: Int,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "generation_modified")
    val generationModified: Long,
    @ColumnInfo(name = "last_attempt_ms")
    val lastAttemptMs: Long,
)
