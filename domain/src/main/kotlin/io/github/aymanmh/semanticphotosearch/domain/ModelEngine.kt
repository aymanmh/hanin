/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.StateFlow

sealed interface EngineState {
    data object Unloaded : EngineState

    data class Loading(
        val backend: BackendKind,
    ) : EngineState

    data class Ready(
        val backend: BackendKind,
        val users: Set<Engine>,
    ) : EngineState

    data class Failed(
        val backend: BackendKind,
        val error: Throwable,
    ) : EngineState
}

interface ModelEngine {
    val state: StateFlow<EngineState>

    /**
     * Runs [block] with the loaded embedder, loading [preferred] if nothing is loaded.
     * If another backend is loaded and in use, uses that one instead (the GPU serves
     * UI queries during the bulk index). Concurrent calls are allowed (the engine is thread-safe).
     */
    suspend fun <T> use(
        who: Engine,
        preferred: BackendKind,
        block: suspend (Embedder) -> T,
    ): T

    /** Marks [who] as no longer needing the engine; unloads when nobody does. */
    fun release(who: Engine)

    /** Unload whatever is loaded and load [backend] (end of bulk index: GPU -> CPU). */
    suspend fun switchTo(backend: BackendKind)

    /**
     * Closes the loaded embedder (exclusive lease: waits for in-flight calls) without
     * changing the set of users. The next `use` loads again. Used by ChangeModel.
     */
    suspend fun unload()
}
