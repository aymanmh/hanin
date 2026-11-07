/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.embedding.litert

import io.github.aymanmh.hanin.domain.BackendKind
import io.github.aymanmh.hanin.domain.Embedder
import io.github.aymanmh.hanin.domain.EmbedderDescriptor
import io.github.aymanmh.hanin.domain.EmbedderFactory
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
