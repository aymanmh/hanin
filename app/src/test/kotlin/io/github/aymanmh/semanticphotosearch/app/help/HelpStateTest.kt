/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-HELP: Help section/deep-link state (slice 14.2). */
class HelpStateTest {
    @Test
    fun uHelp1DefaultOpensOnlyTheFirstSection() {
        val state = helpInitialState(sectionId = null)

        assertEquals(setOf(HelpSection.WHAT_HANIN_DOES), state.expanded)
        assertEquals(0, state.scrollToIndex)
    }

    @Test
    fun uHelp2DeepLinkExpandsTheTargetAndScrollsToIt() {
        val state = helpInitialState(HELP_SEARCHING_WELL_ID)

        assertEquals(setOf(HelpSection.WHAT_HANIN_DOES, HelpSection.SEARCHING_WELL), state.expanded)
        assertEquals(1, state.scrollToIndex)
    }

    @Test
    fun uHelp3DeepLinkToTheFirstSectionDoesNotChangeTheDefault() {
        val state = helpInitialState(HelpSection.WHAT_HANIN_DOES.id)

        assertEquals(setOf(HelpSection.WHAT_HANIN_DOES), state.expanded)
        assertEquals(0, state.scrollToIndex)
    }

    @Test
    fun uHelp4UnknownDeepLinkFallsBackToTheFirstSection() {
        val state = helpInitialState("not-a-section")

        assertEquals(setOf(HelpSection.WHAT_HANIN_DOES), state.expanded)
        assertEquals(0, state.scrollToIndex)
    }

    @Test
    fun uHelp5EverySectionHasAStableUniqueKeyAndTheLastOneScrolls() {
        assertEquals(HELP_SECTIONS.size, HELP_SECTIONS.map { it.id }.toSet().size)
        assertTrue(HELP_SECTIONS.all { it.id.isNotBlank() })

        val last = HELP_SECTIONS.last()
        val state = helpInitialState(last.id)

        assertEquals(HELP_SECTIONS.lastIndex, state.scrollToIndex)
        assertEquals(setOf(HelpSection.WHAT_HANIN_DOES, last), state.expanded)
    }
}
