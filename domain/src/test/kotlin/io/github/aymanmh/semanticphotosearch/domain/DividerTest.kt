/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DividerTest {
    @Test
    fun emptyScoresHaveNoDivider() {
        assertNull(Divider.index(floatArrayOf(), ScoringConfig.DEFAULT))
    }

    @Test
    fun oneScoreHasNoDivider() {
        assertNull(Divider.index(floatArrayOf(0.8f), ScoringConfig.DEFAULT))
    }

    @Test
    fun specificQueryCliffGetsADivider() {
        val scores = floatArrayOf(0.82f, 0.75f, 0.74f, 0.70f)

        assertEquals(3, Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun typicalQueryUsesTheFloor() {
        val scores = floatArrayOf(0.70f, 0.68f, 0.65f, 0.63f, 0.55f)

        assertEquals(3, Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun genericQueryKeepsRelevantResultsAboveTheFloor() {
        val scores = floatArrayOf(0.69f, 0.68f, 0.66f, 0.62f)

        assertEquals(3, Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun topResultIsExemptBelowTheFloor() {
        val scores = floatArrayOf(0.60f, 0.58f)

        assertEquals(1, Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun documentedCliffGapStaysUndimmed() {
        val scores = floatArrayOf(0.728f, 0.66f)

        assertNull(Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun allScoresAboveTheDividerGiveNoIndex() {
        val scores = floatArrayOf(0.70f, 0.68f, 0.67f)

        assertNull(Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun scoreEqualToTheDividerCountsAsAbove() {
        val scores = floatArrayOf(0.70f, 0.64f)

        assertNull(Divider.index(scores, ScoringConfig.DEFAULT))
    }

    @Test
    fun firstScoreBelowTheDividerWins() {
        val scores = floatArrayOf(0.80f, 0.72f, 0.70f)

        assertEquals(2, Divider.index(scores, ScoringConfig.DEFAULT))
    }
}
