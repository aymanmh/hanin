/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A "find similar" request from the Viewer. A video carries the frame it was opened at; a video
 * name match carries none, and the search screen never turns it into `Similar(video, null)`.
 */
data class FindSimilarRequest(
    val id: MediaId,
    val kind: MediaKind,
    val frameMs: Long?,
)

/**
 * The entry point the Viewer uses to start "find similar" on the search screen. The SearchViewModel
 * observes it, so grid and Viewer go through the same rules (filters reset, source chip shown).
 */
@Singleton
class SearchActions
    @Inject
    constructor() {
        private val findSimilarRequests = MutableSharedFlow<FindSimilarRequest>(extraBufferCapacity = 1)
        val findSimilar: SharedFlow<FindSimilarRequest> = findSimilarRequests.asSharedFlow()

        fun requestFindSimilar(
            id: MediaId,
            kind: MediaKind,
            frameMs: Long?,
        ) {
            findSimilarRequests.tryEmit(FindSimilarRequest(id, kind, frameMs))
        }
    }
