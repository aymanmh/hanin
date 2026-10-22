/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EmbeddingTest {
    @Test
    fun ofNormalisesToUnitLength() {
        val embedding = Embedding.of(floatArrayOf(3f, 4f))

        assertEquals(2, embedding.dims)
        assertEquals(0.6f, embedding.values[0], 1e-5f)
        assertEquals(0.8f, embedding.values[1], 1e-5f)
        assertEquals(1f, embedding dot embedding, 1e-5f)
    }

    @Test
    fun ofAllZeroVectorThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            Embedding.of(floatArrayOf(0f, 0f, 0f))
        }
    }

    @Test
    fun ofNonFiniteValueThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            Embedding.of(floatArrayOf(1f, Float.NaN))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Embedding.of(floatArrayOf(1f, Float.POSITIVE_INFINITY))
        }
    }

    @Test
    fun dotOfDifferentDimsThrows() {
        val twoDims = Embedding.of(floatArrayOf(1f, 0f))
        val threeDims = Embedding.of(floatArrayOf(1f, 0f, 0f))

        assertThrows(IllegalArgumentException::class.java) {
            twoDims dot threeDims
        }
    }

    @Test
    fun dotOfIdenticalVectorsIsOne() {
        val embedding = Embedding.of(floatArrayOf(1f, 2f, 3f, 4f))

        assertEquals(1f, embedding dot embedding, 1e-5f)
    }

    @Test
    fun dotOfOrthogonalVectorsIsZero() {
        val x = Embedding.of(floatArrayOf(1f, 0f, 0f))
        val y = Embedding.of(floatArrayOf(0f, 1f, 0f))

        assertEquals(0f, x dot y, 1e-5f)
    }
}
