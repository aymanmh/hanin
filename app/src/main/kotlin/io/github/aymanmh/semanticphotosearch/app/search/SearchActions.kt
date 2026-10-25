/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The entry point the Viewer uses to start "find similar" on the search screen. The SearchViewModel
 * observes it, so grid and Viewer go through the same rules (filters reset, source chip shown).
 */
@Singleton
class SearchActions
    @Inject
    constructor() {
        private val findSimilarRequests = MutableSharedFlow<MediaId>(extraBufferCapacity = 1)
        val findSimilar: SharedFlow<MediaId> = findSimilarRequests.asSharedFlow()

        fun requestFindSimilar(id: MediaId) {
            findSimilarRequests.tryEmit(id)
        }
    }
