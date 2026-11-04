/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        PhotoVectorEntity::class,
        IndexMetadataEntity::class,
        IndexFailureEntity::class,
        SearchHistoryEntity::class,
        VideoItemEntity::class,
        VideoFrameEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PhotoIndexDatabase : RoomDatabase() {
    abstract fun photoVectorDao(): PhotoVectorDao

    abstract fun indexMetadataDao(): IndexMetadataDao

    abstract fun indexFailureDao(): IndexFailureDao

    abstract fun searchHistoryDao(): SearchHistoryDao

    abstract fun videoItemDao(): VideoItemDao

    abstract fun videoFrameDao(): VideoFrameDao
}
