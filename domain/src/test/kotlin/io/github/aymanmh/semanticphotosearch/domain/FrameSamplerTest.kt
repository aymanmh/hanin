/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSamplerTest {
    // U-SAMPLE 1
    @Test
    fun `zero and negative durations give no frames`() {
        assertEquals(0, FrameSampler.frameCount(0))
        assertEquals(0, FrameSampler.frameCount(-1))
        assertTrue(FrameSampler.times(0).isEmpty())
        assertTrue(FrameSampler.times(-5_000).isEmpty())
    }

    // U-SAMPLE 2
    @Test
    fun `short videos get one or two centred frames`() {
        assertEquals(1, FrameSampler.frameCount(3_000))
        assertEquals(listOf(1_500L), FrameSampler.times(3_000))

        assertEquals(2, FrameSampler.frameCount(7_000))
        assertEquals(listOf(1_750L, 5_250L), FrameSampler.times(7_000))
    }

    // U-SAMPLE 3
    @Test
    fun `one minute samples every five seconds starting at two and a half`() {
        assertEquals(12, FrameSampler.frameCount(60_000))
        val times = FrameSampler.times(60_000)
        assertEquals(12, times.size)
        assertEquals(2_500L, times.first())
        times.zipWithNext().forEach { (a, b) -> assertEquals(5_000L, b - a) }
    }

    // U-SAMPLE 4
    @Test
    fun `long videos are capped at thirty evenly spread frames`() {
        assertEquals(30, FrameSampler.frameCount(150_000))
        assertEquals(30, FrameSampler.frameCount(151_000))
        val twoHours = 2 * 60 * 60 * 1_000L
        val times = FrameSampler.times(twoHours)
        assertEquals(30, times.size)
        assertTrue(times.last() < twoHours)
        // Spread evenly: every gap is within 1 ms of 240 s.
        times.zipWithNext().forEach { (a, b) -> assertTrue(b - a in 239_999L..240_001L) }
    }

    // U-SAMPLE 5
    @Test
    fun `times are ascending and strictly before the end`() {
        for (duration in listOf(1L, 3_000L, 7_000L, 60_000L, 150_000L, 151_000L, 7_200_000L)) {
            val times = FrameSampler.times(duration)
            assertEquals(FrameSampler.frameCount(duration), times.size)
            assertTrue(times.all { it in 0 until duration })
            assertEquals(times.sorted(), times)
            assertEquals(times.distinct(), times)
        }
    }
}
