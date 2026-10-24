/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.embedding.litert

import io.github.aymanmh.semanticphotosearch.domain.EmbedderDescriptor

internal object LiteRtDescriptors {
    const val MODEL_ID = "embeddinggemma-2-text-vision-440m"
    const val RUNTIME = "litert-lm"
    const val QUANTIZATION = "bundle"
    const val DIMS = 768
    const val QUERY_PREFIX = "task: search result | query: "
    const val CPU_THREADS = 4
    const val MAX_INPUT_LENGTH = 2048

    fun forTokens(visionTokens: Int): EmbedderDescriptor =
        EmbedderDescriptor(
            modelId = MODEL_ID,
            runtime = RUNTIME,
            runtimeVersion = BuildConfig.LITERTLM_VERSION,
            quantization = QUANTIZATION,
            visionTokens = visionTokens,
            dims = DIMS,
            queryPrefix = QUERY_PREFIX,
        )
}
