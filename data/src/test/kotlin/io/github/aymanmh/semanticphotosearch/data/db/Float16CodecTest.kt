/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class Float16CodecTest {
    @Test
    fun roundTripsSevenHundredSixtyEightFloats() {
        val random = Random(42)
        val values = FloatArray(768) { random.nextFloat() * 2f - 1f }

        val encoded = Float16Codec.encode(values)
        val decoded = Float16Codec.decode(encoded)

        assertEquals(1536, encoded.size)
        assertEquals(values.size, decoded.size)
        var maximumError = 0f
        for (index in values.indices) {
            maximumError = maxOf(maximumError, abs(values[index] - decoded[index]))
        }
        assertTrue("max error was $maximumError", maximumError < 1e-3f)
    }

    @Test
    fun encodesLittleEndianHalfFloats() {
        assertArrayEquals(
            byteArrayOf(0x00, 0x3C.toByte()),
            Float16Codec.encode(floatArrayOf(1f)),
        )
        assertArrayEquals(
            byteArrayOf(0x00, 0xC0.toByte()),
            Float16Codec.encode(floatArrayOf(-2f)),
        )
        assertArrayEquals(
            floatArrayOf(1f),
            Float16Codec.decode(byteArrayOf(0x00, 0x3C.toByte())),
            0f,
        )
    }
}
