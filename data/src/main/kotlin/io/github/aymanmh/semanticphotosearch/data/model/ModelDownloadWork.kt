/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact

/** Names shared by [ModelDownloadWorker], the scheduler and the onboarding UI. */
object ModelDownloadWork {
    const val UNIQUE_NAME = "model-download"

    const val KEY_BYTES = "bytes"
    const val KEY_TOTAL = "total"
    const val KEY_ERROR = "error"
    const val KEY_MISSING_MB = "missing_mb"

    /** Re-download even when a READY model is installed (Settings "Replace model"). */
    const val KEY_REPLACE = "replace"

    /** `WorkInfo.outputData[KEY_ERROR]`, one of [Error]. */
    enum class Error {
        SPACE,
        HASH,
        NETWORK,
        IO,
        SIZE,
    }

    val TOTAL_BYTES: Long = ModelArtifact.SIZE_BYTES

    fun errorOf(name: String?): Error? = Error.entries.firstOrNull { it.name == name }
}
