/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.fake

import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Embedder
import io.github.aymanmh.semanticphotosearch.domain.EmbedderDescriptor
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.EncodedImage
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object FakeDescriptors {
    fun forTokens(visionTokens: Int): EmbedderDescriptor =
        EmbedderDescriptor(
            modelId = "test-model",
            runtime = "test-runtime",
            runtimeVersion = "0.0-test",
            quantization = "test",
            visionTokens = visionTokens,
            dims = 768,
            queryPrefix = "test: ",
        )
}

class FakeEmbedder(
    override val backend: BackendKind,
    val visionTokens: Int,
) : Embedder {
    override val descriptor: EmbedderDescriptor = FakeDescriptors.forTokens(visionTokens)

    var loadCalls: Int = 0
    var closeCalls: Int = 0
    var loadFailure: Throwable? = null
    var loadGate: CompletableDeferred<Unit>? = null

    override suspend fun load() {
        loadCalls++
        loadGate?.await()
        loadFailure?.let { throw it }
    }

    override suspend fun embedText(query: String): Embedding = Embedding.of(floatArrayOf(1f, 0f))

    override suspend fun embedImage(image: EncodedImage): Embedding = Embedding.of(floatArrayOf(0f, 1f))

    override fun close() {
        closeCalls++
    }
}

class FakeEmbedderFactory : EmbedderFactory {
    val created: MutableList<FakeEmbedder> = mutableListOf()
    var loadFailure: Throwable? = null
    var loadGate: CompletableDeferred<Unit>? = null

    override fun create(
        backend: BackendKind,
        visionTokens: Int,
    ): Embedder {
        val embedder =
            FakeEmbedder(backend, visionTokens).also {
                it.loadFailure = loadFailure
                it.loadGate = loadGate
            }
        created += embedder
        return embedder
    }

    override fun descriptorFor(visionTokens: Int): EmbedderDescriptor = FakeDescriptors.forTokens(visionTokens)
}

class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<AppSettings> = state.asStateFlow()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        state.update(transform)
    }
}
