/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.embedding.litert

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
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

        assertEquals(ModelArtifact.MODEL_ID, descriptor.modelId)
        assertEquals("litert-lm", descriptor.runtime)
        assertEquals(BuildConfig.LITERTLM_VERSION, descriptor.runtimeVersion)
        assertEquals("bundle-" + ModelArtifact.SHA256.take(12), descriptor.quantization)
        assertEquals("bundle-92dcbea10889", descriptor.quantization)
        assertEquals(768, descriptor.dims)
        assertEquals("task: search result | query: ", descriptor.queryPrefix)
    }

    @Test
    fun filesThatDifferOnlyAfterTheTagShareTheTag() {
        val first = ModelArtifact.SHA256
        val second = first.take(12) + "f".repeat(52)

        assertEquals(artifactTag(first), artifactTag(second))
        assertEquals(
            LiteRtDescriptors.forQuantization(70, artifactTag(first)).indexKey,
            LiteRtDescriptors.forQuantization(70, artifactTag(second)).indexKey,
        )
    }

    @Test
    fun filesThatDifferInsideTheTagHaveDifferentIndexKeys() {
        val first = ModelArtifact.SHA256
        val second = "a" + first.drop(1)

        assertNotEquals(artifactTag(first), artifactTag(second))
        assertNotEquals(
            LiteRtDescriptors.forQuantization(70, artifactTag(first)).indexKey,
            LiteRtDescriptors.forQuantization(70, artifactTag(second)).indexKey,
        )
    }

    @Test
    fun artifactTagRejectsMalformedSha256() {
        assertThrows(IllegalArgumentException::class.java) { artifactTag(ModelArtifact.SHA256.take(63)) }
        assertThrows(IllegalArgumentException::class.java) { artifactTag(ModelArtifact.SHA256.uppercase()) }
        assertThrows(IllegalArgumentException::class.java) { artifactTag("g" + ModelArtifact.SHA256.drop(1)) }
    }
}
