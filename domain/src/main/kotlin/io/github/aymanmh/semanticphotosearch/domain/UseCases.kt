/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class SearchPhotos
    @Inject
    constructor(
        private val engine: ModelEngine,
        private val vectorIndex: VectorIndex,
        private val vectorSearch: VectorSearch,
        private val runStore: IndexRunStore,
        private val settings: SettingsRepository,
        private val scoring: ScoringConfigProvider,
    ) {
        /** Caller debounces (~200 ms). Throws [IndexMismatchException] if engine and index keys differ. */
        suspend operator fun invoke(
            input: SearchInput,
            filters: SearchFilters,
        ): SearchResult = TODO("slice 6")
    }

class IndexMismatchException(
    val engineKey: String,
    val indexKey: String,
) : Exception()

class RunIndexing
    @Inject
    constructor(
        private val catalog: PhotoCatalog,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val engine: ModelEngine,
        private val embedderFactory: EmbedderFactory,
        private val modelFiles: ModelFiles,
        private val settings: SettingsRepository,
        private val runStore: IndexRunStore,
        private val pauses: PauseConditions,
        private val clock: Clock,
    ) {
        /** Catalog read + diff, no writes: size of toIndex + toReindex. Throws CatalogUnavailableException. Used for the > 500 escalation. */
        suspend fun pendingCount(): Int = TODO("slice 4")

        /** One run: diff, then embed in batches of [batchSize] on [backend], checkpointing after each batch. */
        fun run(
            trigger: IndexTrigger,
            backend: BackendKind,
            batchSize: Int = 16,
        ): Flow<IndexProgress> = TODO("slice 4")
    }

enum class IndexTrigger {
    FIRST_INDEX,
    APP_OPEN,
    PERIODIC,
    RETRY_SKIPPED,
    REINDEX,
}

data class IndexProgress(
    val phase: IndexPhase,
    val done: Int,
    val total: Int,
    val skipped: Int,
    val backend: BackendKind?,
    val msPerPhoto: Float?, // rolling median
    val eta: Eta,
    val pause: PauseReason?,
    val abort: AbortReason?, // non-null only when phase == ABORTED
)

enum class IndexPhase {
    DIFFING,
    INDEXING,
    PAUSED,
    SWITCHING_BACKEND,
    DONE,
    ABORTED,
}

enum class PauseReason {
    THERMAL,
    LOW_BATTERY,
    BATTERY_SAVER,
    USER,
}

enum class AbortReason {
    NO_PERMISSION,
    CATALOG_FAILED,
    MODEL_MISSING,
    ENGINE_FAILED,
    INDEX_MISMATCH,
}

class ChangeModel
    @Inject
    constructor(
        private val modelFiles: ModelFiles,
        private val embedderFactory: EmbedderFactory,
        private val vectorIndex: VectorIndex,
        private val settings: SettingsRepository,
        private val engine: ModelEngine,
        private val indexing: IndexingControl,
        private val clock: Clock,
    ) {
        /** Throws [ModelVerificationException] if the model file fails verification; nothing is changed then. */
        suspend operator fun invoke(newVisionTokens: Int): Unit = TODO("slice 9")
    }

class ModelVerificationException : Exception()
