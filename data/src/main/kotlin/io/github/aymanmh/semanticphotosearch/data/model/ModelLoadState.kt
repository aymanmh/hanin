/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/** The one model-import/load state every screen observes (13.5 E). */
enum class ModelLoadPhase { IDLE, LOADING, READY, FAILED }

data class ModelLoadState(
    val phase: ModelLoadPhase = ModelLoadPhase.IDLE,
    val bytesCopied: Long = 0,
    val totalBytes: Long = ModelArtifact.SIZE_BYTES,
    val result: ModelImportResult? = null,
) {
    val loading: Boolean get() = phase == ModelLoadPhase.LOADING
    val failed: Boolean get() = phase == ModelLoadPhase.FAILED

    /** Bytes copied as a fraction, or null while the size is unknown. */
    val progress: Float?
        get() {
            if (!loading || totalBytes <= 0) return null
            return (bytesCopied.toFloat() / totalBytes).coerceIn(0f, 1f)
        }
}

/**
 * Pure transitions for the model load state. A second start while loading returns null, which is
 * the no-op the controller enforces even when the UI misses a recomposition.
 */
internal object ModelLoadReducer {
    fun start(current: ModelLoadState): ModelLoadState? = if (current.loading) null else ModelLoadState(phase = ModelLoadPhase.LOADING)

    fun progress(
        current: ModelLoadState,
        copied: Long,
        total: Long,
    ): ModelLoadState =
        if (!current.loading) {
            current
        } else {
            current.copy(
                bytesCopied = copied.coerceAtLeast(0L),
                totalBytes = total.coerceAtLeast(0L),
            )
        }

    fun finish(
        current: ModelLoadState,
        result: ModelImportResult,
    ): ModelLoadState =
        if (result == ModelImportResult.INSTALLED) {
            ModelLoadState(phase = ModelLoadPhase.READY, result = result)
        } else {
            current.copy(phase = ModelLoadPhase.FAILED, result = result)
        }

    fun reset(): ModelLoadState = ModelLoadState()
}

/**
 * Serialises every "import or load a model" entry point. The in-memory state is shared by the
 * onboarding step, the Home model banner and Settings/Advanced, so a second tap from any of them
 * is a no-op while one load is running. The installed model is only replaced after the importer
 * has verified the new file, so a failure leaves the previous model untouched.
 */
@Singleton
class ModelImportController
    @Inject
    constructor(
        private val importer: ModelImporter,
    ) {
        private val guard = Mutex()
        private val mutableState = MutableStateFlow(ModelLoadState())
        val state: StateFlow<ModelLoadState> = mutableState.asStateFlow()

        /** Returns the state after the attempt; the current state when a load is already running. */
        suspend fun import(uri: android.net.Uri): ModelLoadState {
            if (!guard.tryLock()) return mutableState.value
            try {
                val started = ModelLoadReducer.start(mutableState.value) ?: return mutableState.value
                mutableState.value = started
                val result =
                    try {
                        importer.import(uri) { copied ->
                            mutableState.value =
                                ModelLoadReducer.progress(
                                    current = mutableState.value,
                                    copied = copied,
                                    total = ModelArtifact.SIZE_BYTES,
                                )
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ModelImportResult.IO_ERROR
                    }
                mutableState.value = ModelLoadReducer.finish(mutableState.value, result)
                return mutableState.value
            } finally {
                guard.unlock()
            }
        }

        /** Clears a failed/ready result so the normal screen is shown again. */
        fun reset() {
            if (!mutableState.value.loading) mutableState.value = ModelLoadReducer.reset()
        }
    }
