/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-WORK (slice 9.4): the complete queued-line decision table. */
class QueuedRunTest {
    private fun line(
        active: Boolean = true,
        waiting: Boolean = false,
        access: PhotoAccess = PhotoAccess.FULL,
        queued: IndexTrigger? = IndexTrigger.APP_OPEN,
        activeAccess: PhotoAccess? = PhotoAccess.PARTIAL,
        activeEligible: Int? = 5,
        currentEligible: Int = 10,
    ): QueuedLine = queuedRunLine(active, waiting, access, queued, activeAccess, activeEligible, currentEligible)

    @Test
    fun idleNeverShowsTheLine() {
        assertFalse(line(active = false).visible)
    }

    @Test
    fun waitingNeverShowsTheQueuedLine() {
        assertFalse(line(waiting = true, access = PhotoAccess.PARTIAL).visible)
        assertFalse(line(waiting = true, access = PhotoAccess.FULL, queued = IndexTrigger.REINDEX).visible)
    }

    @Test
    fun runningFullFirstIndexWithAChangedScopeShowsFullLibrary() {
        val result = line(access = PhotoAccess.FULL, queued = IndexTrigger.FIRST_INDEX)
        assertTrue(result.visible)
        assertTrue(result.fullLibrary)
    }

    @Test
    fun runningFullFirstIndexWithTheSameScopeShowsNothing() {
        val result =
            line(
                access = PhotoAccess.FULL,
                queued = IndexTrigger.FIRST_INDEX,
                activeAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 10,
            )
        assertFalse(result.visible)
    }

    @Test
    fun runningPartialFirstIndexUsesNeutralWording() {
        val result =
            line(
                access = PhotoAccess.PARTIAL,
                queued = IndexTrigger.FIRST_INDEX,
                activeAccess = PhotoAccess.PARTIAL,
                activeEligible = 5,
                currentEligible = 8,
            )
        assertTrue(result.visible)
        assertFalse(result.fullLibrary)
    }

    @Test
    fun runningFullReindexShowsFullLibrary() {
        val result = line(access = PhotoAccess.FULL, queued = IndexTrigger.REINDEX)
        assertTrue(result.visible)
        assertTrue(result.fullLibrary)
    }

    @Test
    fun runningPartialReindexUsesNeutralWording() {
        val result = line(access = PhotoAccess.PARTIAL, queued = IndexTrigger.REINDEX)
        assertTrue(result.visible)
        assertFalse(result.fullLibrary)
    }

    @Test
    fun runningFullUpdateShowsNeutralWording() {
        val result =
            line(
                access = PhotoAccess.FULL,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                activeEligible = 5,
                currentEligible = 10,
            )
        assertTrue(result.visible)
        assertFalse(result.fullLibrary)
    }

    @Test
    fun runningPartialUpdateShowsNeutralWording() {
        val result =
            line(
                access = PhotoAccess.PARTIAL,
                queued = IndexTrigger.PERIODIC,
                activeAccess = PhotoAccess.PARTIAL,
                activeEligible = 5,
                currentEligible = 8,
            )
        assertTrue(result.visible)
        assertFalse(result.fullLibrary)
    }

    @Test
    fun anUpdateWithTheSameScopeShowsNothing() {
        val result =
            line(
                access = PhotoAccess.FULL,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 10,
            )
        assertFalse(result.visible)
    }

    @Test
    fun noneAccessShowsNothing() {
        assertFalse(line(access = PhotoAccess.NONE, activeAccess = PhotoAccess.NONE).visible)
    }

    @Test
    fun theLimitedAccessFirstIndexReproShowsNothing() {
        // Fresh grant: the active first index starts at PARTIAL/5; the deferred APP_OPEN would add
        // no work, so the old "full library queued" line was wrong.
        val result =
            line(
                access = PhotoAccess.PARTIAL,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                activeEligible = 5,
                currentEligible = 5,
            )
        assertFalse(result.visible)
    }

    @Test
    fun theReselectionReproShowsNeutralWordingOnly() {
        // The active run recorded the old 5-photo scope; reselection adds 3, so a second run
        // follows and the line is neutral in PARTIAL.
        val result =
            line(
                access = PhotoAccess.PARTIAL,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                activeEligible = 5,
                currentEligible = 8,
            )
        assertTrue(result.visible)
        assertFalse(result.fullLibrary)
    }

    @Test
    fun reselectionAndExclusionChangeShareTheUpdateRule() {
        for (trigger in listOf(IndexTrigger.APP_OPEN, IndexTrigger.PERIODIC, IndexTrigger.RETRY_SKIPPED)) {
            assertTrue(
                line(
                    access = PhotoAccess.FULL,
                    queued = trigger,
                    activeAccess = PhotoAccess.FULL,
                    activeEligible = 100,
                    currentEligible = 97,
                ).visible,
            )
            assertFalse(
                line(
                    access = PhotoAccess.FULL,
                    queued = trigger,
                    activeAccess = PhotoAccess.FULL,
                    activeEligible = 97,
                    currentEligible = 97,
                ).visible,
            )
        }
    }
}
