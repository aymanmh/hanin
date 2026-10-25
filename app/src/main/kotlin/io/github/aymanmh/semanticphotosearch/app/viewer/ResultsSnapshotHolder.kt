/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory snapshot of the result list a Viewer was opened from. Only the latest snapshot is
 * kept; it is gone after process death, and the Viewer falls back to the photo in its nav key.
 */
@Singleton
class ResultsSnapshotHolder
    @Inject
    constructor() {
        private var nextToken = 0L
        private var token = -1L
        private var ids: List<MediaId> = emptyList()

        @Synchronized
        fun put(ids: List<MediaId>): Long {
            nextToken += 1
            token = nextToken
            this.ids = ids.toList()
            return token
        }

        @Synchronized
        fun get(token: Long): List<MediaId>? = if (token == this.token) ids else null
    }
