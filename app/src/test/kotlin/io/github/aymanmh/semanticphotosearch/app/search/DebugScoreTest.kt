/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** U-DBG: the debug score overlay's pure label and visibility rules. */
class DebugScoreTest {
    @Test
    fun scoreLabelUsesTwoDecimalsAndADotInEveryLocale() {
        assertEquals("0.82", debugScoreLabel(0.8234f, overlayEnabled = true))
        assertEquals("0.80", debugScoreLabel(0.8f, overlayEnabled = true))
        assertEquals("1.00", debugScoreLabel(1.0f, overlayEnabled = true))

        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("0.82", debugScoreLabel(0.8234f, overlayEnabled = true))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun noLabelForFileNameRowsOrWhenTheToggleIsOff() {
        assertNull(debugScoreLabel(null, overlayEnabled = true))
        assertNull(debugScoreLabel(0.82f, overlayEnabled = false))
    }

    @Test
    fun theOverlayCannotBeOnInRelease() {
        assertFalse(scoreOverlayVisible(developerOptionsAvailable = false, enabled = true))
        assertTrue(scoreOverlayVisible(developerOptionsAvailable = true, enabled = true))
        assertFalse(scoreOverlayVisible(developerOptionsAvailable = true, enabled = false))
    }
}
