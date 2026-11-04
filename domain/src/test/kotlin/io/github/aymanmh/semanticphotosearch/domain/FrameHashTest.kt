/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameHashTest {
    // U-HASH 1
    @Test
    fun `flat luma hashes to zero and a darker-right ramp to all ones`() {
        assertEquals(0L, FrameHash.dHash(ByteArray(72) { 128.toByte() }))

        val ramp = ByteArray(72) { index -> (200 - (index % 9) * 10).toByte() }
        assertEquals(-1L, FrameHash.dHash(ramp))
    }

    // U-HASH 2
    @Test
    fun `distance counts differing bits and luma is unsigned`() {
        val hash = FrameHash.dHash(ByteArray(72) { index -> (index * 7).toByte() })
        assertEquals(0, FrameHash.distance(hash, hash))
        assertEquals(64, FrameHash.distance(hash, hash.inv()))

        // 200 > 100 only when read unsigned; as signed bytes -56 < 100 and the bit would stay 0.
        val brightLeft = ByteArray(72) { 100.toByte() }
        brightLeft[0] = 200.toByte()
        assertEquals(1L, FrameHash.dHash(brightLeft))
    }

    // U-HASH 3
    @Test
    fun `small noise is a near duplicate but a different scene is not`() {
        val base = ByteArray(72) { index -> (20 + (index % 9) * 18 + (index / 9)).toByte() }
        val noisy =
            ByteArray(72) { index ->
                val noise = (index * 37 % 7) - 3 // deterministic -3..3
                (base[index] + noise).toByte()
            }

        val baseHash = FrameHash.dHash(base)
        val noisyHash = FrameHash.dHash(noisy)
        assertTrue(FrameHash.distance(baseHash, noisyHash) <= FrameHash.DEDUPE_MAX_DISTANCE)
        assertTrue(FrameHash.isNearDuplicate(baseHash, noisyHash))

        val otherScene = ByteArray(72) { index -> (220 - (index % 9) * 18 - (index / 9)).toByte() }
        val otherHash = FrameHash.dHash(otherScene)
        assertFalse(FrameHash.isNearDuplicate(baseHash, otherHash))
    }

    // U-HASH 4
    @Test
    fun `wrong input sizes throw`() {
        assertThrows(IllegalArgumentException::class.java) { FrameHash.dHash(ByteArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { FrameHash.dHash(ByteArray(71)) }
        assertThrows(IllegalArgumentException::class.java) { FrameHash.dHash(ByteArray(73)) }
    }
}
