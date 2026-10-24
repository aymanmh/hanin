/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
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
    ) : IndexingRunner {
        override suspend fun pendingCount(): Int = runIndexing.pendingCount()

        override fun run(
            trigger: IndexTrigger,
            backend: BackendKind,
        ): Flow<IndexProgress> = runIndexing.run(trigger, backend)
    }
