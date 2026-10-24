/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.embedding.litert

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Embedder
import io.github.aymanmh.semanticphotosearch.domain.EmbedderDescriptor
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import java.io.File

class LiteRtEmbedderFactory(
    private val modelFile: File,
    private val cacheRoot: File,
) : EmbedderFactory {
    override fun create(
        backend: BackendKind,
        visionTokens: Int,
    ): Embedder = LiteRtEmbedder(modelFile, cacheRoot, backend, visionTokens)

    override fun descriptorFor(visionTokens: Int): EmbedderDescriptor = LiteRtDescriptors.forTokens(visionTokens)
}
