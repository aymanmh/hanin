/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory snapshot of the result list a Viewer was opened from. Only the latest snapshot is
 * kept; it is gone after process death, and the Viewer falls back to the item in its nav key.
 */
@Singleton
class ResultsSnapshotHolder
    @Inject
    constructor() {
        private var nextToken = 0L
        private var token = -1L
        private var items: List<ViewerItem> = emptyList()

        @Synchronized
        fun put(items: List<ViewerItem>): Long {
            nextToken += 1
            token = nextToken
            this.items = items.toList()
            return token
        }

        @Synchronized
        fun get(token: Long): List<ViewerItem>? = if (token == this.token) items else null
    }
