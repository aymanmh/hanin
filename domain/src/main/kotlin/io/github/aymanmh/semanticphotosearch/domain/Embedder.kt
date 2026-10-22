/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

data class EmbedderDescriptor(
    val modelId: String, // "embeddinggemma-2-text-vision-440m"
    val runtime: String, // "litert-lm"
    val runtimeVersion: String, // "0.18.1"
    val quantization: String, // from the model artifact config
    val visionTokens: Int, // 70 or 140
    val dims: Int, // 768
    val queryPrefix: String, // "task: search result | query: "
) {
    /** What the index metadata row must match. Backend is deliberately excluded. */
    val indexKey: String
        get() = "$modelId|$runtime|$quantization|$visionTokens|$dims"
}

interface Embedder : AutoCloseable {
    val descriptor: EmbedderDescriptor
    val backend: BackendKind

    /** Idempotent; throws [EmbedderLoadException]. */
    suspend fun load()

    /** Applies [EmbedderDescriptor.queryPrefix]. */
    suspend fun embedText(query: String): Embedding

    suspend fun embedImage(image: EncodedImage): Embedding

    override fun close()
}

interface EmbedderFactory {
    fun create(
        backend: BackendKind,
        visionTokens: Int,
    ): Embedder

    /** Equal to create(any backend, visionTokens).descriptor, without building an engine. */
    fun descriptorFor(visionTokens: Int): EmbedderDescriptor
}

class EmbedderLoadException(
    message: String,
    cause: Throwable?,
) : Exception(message, cause)

/** Wrong state or a missing model. */
class EmbedderUnavailableException(
    message: String,
) : Exception(message)
