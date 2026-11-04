/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.RunIndexing
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The coordinator's view of one use case. Keeping the use case behind this small port lets the
 * coordinator's scheduling rules be tested without a real MediaStore or embedder.
 */
interface IndexingRunner {
    suspend fun pendingCount(): Int

    /** All eligible photos, regardless of what is already indexed; drives FIRST_INDEX/REINDEX. */
    suspend fun eligibleCount(): Int

    /** Cheap permission check, used for the backend log line (patch 8.2, item E). */
    fun accessLevel(): PhotoAccess

    fun run(
        trigger: IndexTrigger,
        backend: BackendKind,
    ): Flow<IndexProgress>
}

@Singleton
class RunIndexingRunner
    @Inject
    constructor(
        private val runIndexing: RunIndexing,
        private val catalog: MediaCatalog,
    ) : IndexingRunner {
        override suspend fun pendingCount(): Int = runIndexing.pendingCount()

        override suspend fun eligibleCount(): Int = runIndexing.eligibleCount()

        override fun accessLevel(): PhotoAccess = catalog.accessLevel()

        override fun run(
            trigger: IndexTrigger,
            backend: BackendKind,
        ): Flow<IndexProgress> = runIndexing.run(trigger, backend)
    }
