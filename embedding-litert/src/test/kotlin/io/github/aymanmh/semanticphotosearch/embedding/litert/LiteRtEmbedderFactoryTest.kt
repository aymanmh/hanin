/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.embedding.litert

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class LiteRtEmbedderFactoryTest {
    private val factory = LiteRtEmbedderFactory(modelFile = File("model.litertlm"), cacheRoot = File("cache"))

    @Test
    fun descriptorForMatchesCreatedEmbedders() {
        for (visionTokens in listOf(70, 140)) {
            val expected = factory.descriptorFor(visionTokens)

            assertEquals(expected, factory.create(BackendKind.GPU, visionTokens).descriptor)
            assertEquals(expected, factory.create(BackendKind.CPU, visionTokens).descriptor)
        }
    }

    @Test
    fun descriptorValuesMatchTheContract() {
        val descriptor = factory.descriptorFor(70)

        assertEquals("embeddinggemma-2-text-vision-440m", descriptor.modelId)
        assertEquals("litert-lm", descriptor.runtime)
        assertEquals(BuildConfig.LITERTLM_VERSION, descriptor.runtimeVersion)
        assertEquals("bundle", descriptor.quantization)
        assertEquals(768, descriptor.dims)
        assertEquals("task: search result | query: ", descriptor.queryPrefix)
    }
}
