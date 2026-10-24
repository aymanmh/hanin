/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.embedding.litert

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.EmbeddingOptions
import com.google.ai.edge.litertlm.InputData
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Embedder
import io.github.aymanmh.semanticphotosearch.domain.EmbedderDescriptor
import io.github.aymanmh.semanticphotosearch.domain.EmbedderLoadException
import io.github.aymanmh.semanticphotosearch.domain.EmbedderUnavailableException
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.EncodedImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LiteRtEmbedder(
    private val modelFile: File,
    private val cacheRoot: File,
    override val backend: BackendKind,
    private val visionTokens: Int,
) : Embedder {
    override val descriptor: EmbedderDescriptor = LiteRtDescriptors.forTokens(visionTokens)

    @Volatile
    private var engine: EmbeddingEngine? = null

    override suspend fun load() {
        if (engine != null) return

        withContext(Dispatchers.IO) {
            if (engine != null) return@withContext

            val liteRtBackend =
                when (backend) {
                    BackendKind.GPU -> Backend.GPU()
                    BackendKind.CPU -> Backend.CPU(threadCount = LiteRtDescriptors.CPU_THREADS)
                }
            val cacheDir = File(cacheRoot, if (backend == BackendKind.GPU) "litert-gpu" else "litert-cpu")
            cacheDir.mkdirs()

            val config =
                EmbeddingEngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = liteRtBackend,
                    visionBackend = liteRtBackend,
                    audioBackend = Backend.CPU(threadCount = 1),
                    cacheDir = cacheDir.absolutePath,
                    maxInputLength = LiteRtDescriptors.MAX_INPUT_LENGTH,
                    visionTokensPerImage = visionTokens,
                )

            val created =
                try {
                    EmbeddingEngine(config)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    throw EmbedderLoadException("Could not create the LiteRT-LM embedding engine", t)
                }

            try {
                created.initialize()
            } catch (t: Throwable) {
                runCatching { created.close() }
                if (t is CancellationException) throw t
                throw EmbedderLoadException("Could not initialise the LiteRT-LM embedding engine", t)
            }

            engine = created
        }
    }

    override suspend fun embedText(query: String): Embedding =
        withContext(Dispatchers.IO) {
            val current = engine ?: throw EmbedderUnavailableException("Embedder is not loaded")
            toEmbedding(
                current
                    .computeEmbedding(
                        listOf(InputData.Text(descriptor.queryPrefix + query)),
                        options(),
                    ).embedding,
            )
        }

    override suspend fun embedImage(image: EncodedImage): Embedding =
        withContext(Dispatchers.IO) {
            val current = engine ?: throw EmbedderUnavailableException("Embedder is not loaded")
            toEmbedding(
                current
                    .computeEmbedding(
                        listOf(InputData.Image(image.bytes)),
                        options(),
                    ).embedding,
            )
        }

    override fun close() {
        val current = engine
        engine = null
        runCatching { current?.close() }
    }

    private fun options(): EmbeddingOptions =
        EmbeddingOptions(
            normalize = true,
            insertSpecialTokens = true,
            outputSize = LiteRtDescriptors.DIMS,
            visionTokensPerImage = visionTokens,
        )

    private fun toEmbedding(values: FloatArray): Embedding {
        check(values.size == descriptor.dims) {
            "Expected ${descriptor.dims} embedding dimensions, got ${values.size}"
        }
        return Embedding.of(values)
    }
}
