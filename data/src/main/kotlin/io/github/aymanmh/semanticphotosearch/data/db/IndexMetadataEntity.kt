/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "index_metadata")
data class IndexMetadataEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = 1,
    @ColumnInfo(name = "index_key")
    val indexKey: String,
    @ColumnInfo(name = "model_id")
    val modelId: String,
    @ColumnInfo(name = "runtime")
    val runtime: String,
    @ColumnInfo(name = "quantization")
    val quantization: String,
    @ColumnInfo(name = "vision_tokens")
    val visionTokens: Int,
    @ColumnInfo(name = "dims")
    val dims: Int,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
)
