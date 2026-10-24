/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.data.db.PhotoIndexDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Dev-tools-only maintenance; keeps Room types out of :app. */
@Singleton
class PhotoIndexMaintenance
    @Inject
    constructor(
        private val database: PhotoIndexDatabase,
    ) {
        suspend fun clearAll() {
            withContext(Dispatchers.IO) { database.clearAllTables() }
        }
    }
