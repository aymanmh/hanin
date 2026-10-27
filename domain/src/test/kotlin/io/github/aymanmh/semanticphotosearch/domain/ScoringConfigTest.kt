/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ScoringConfigTest {
    @Test
    fun defaultUsesTheCalibratedThresholds() {
        assertEquals(0.64f, ScoringConfig.DEFAULT.floor)
        assertEquals(0.09f, ScoringConfig.DEFAULT.gap)
        assertEquals(0.60f, ScoringConfig.DEFAULT.minScore)
        assertEquals(100, ScoringConfig.DEFAULT.topK)
        assertEquals(20, ScoringConfig.DEFAULT.nameMatchCap)
    }
}
