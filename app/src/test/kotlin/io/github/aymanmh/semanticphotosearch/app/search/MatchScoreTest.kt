/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** U-DBG (slice 9.1): the match-score label for the user-facing overlay. */
class MatchScoreTest {
    @Test
    fun scoreLabelUsesTwoDecimalsAndADotInEveryLocale() {
        assertEquals("0.82", matchScoreLabel(0.8234f))
        assertEquals("0.80", matchScoreLabel(0.8f))
        assertEquals("1.00", matchScoreLabel(1.0f))

        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("0.82", matchScoreLabel(0.8234f))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun fileNamesHaveNoScoreAndThereforeNoLabel() {
        assertNull(matchScoreLabel(null))
    }
}
