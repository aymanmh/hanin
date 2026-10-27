/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-UI 6: banner pending/excluded counts (patch 6.1). */
class BannerCountsTest {
    @Test
    fun fTheQueuedRunHintIsShownOnlyWhileARunHoldsTheSlot() {
        assertTrue(queuedRunVisible(active = true, queued = IndexTrigger.APP_OPEN))
        assertTrue(queuedRunVisible(active = true, queued = IndexTrigger.FIRST_INDEX))
        assertFalse(queuedRunVisible(active = true, queued = null))
        assertFalse(queuedRunVisible(active = false, queued = IndexTrigger.APP_OPEN))
    }

    @Test
    fun uUi6ActiveRunUsesTotalMinusDone() {
        val counts =
            BannerCountsRule.derive(
                active = true,
                progress = progress(done = 40, total = 100),
                indexed = 500,
                eligible = 1_000,
                skipped = 3,
                excluded = 7,
            )

        assertEquals(60, counts.pending)
        assertEquals(500, counts.indexed)
        assertEquals(3, counts.skipped)
        assertEquals(7, counts.excluded)
    }

    @Test
    fun uUi6InactiveRunUsesEligibleMinusIndexedMinusSkipped() {
        val counts =
            BannerCountsRule.derive(
                active = false,
                progress = progress(done = 40, total = 100),
                indexed = 70,
                eligible = 100,
                skipped = 5,
                excluded = 7,
            )

        assertEquals(25, counts.pending)
    }

    @Test
    fun uUi6PendingIsNeverNegative() {
        val counts =
            BannerCountsRule.derive(
                active = false,
                progress = null,
                indexed = 8,
                eligible = 10,
                skipped = 5,
                excluded = 0,
            )

        assertEquals(0, counts.pending)
    }

    @Test
    fun uUi6ActiveWithoutProgressFallsBackAndNeverGoesNegative() {
        assertEquals(
            10,
            BannerCountsRule
                .derive(
                    active = true,
                    progress = null,
                    indexed = 40,
                    eligible = 50,
                    skipped = 0,
                    excluded = 0,
                ).pending,
        )
        assertEquals(
            0,
            BannerCountsRule
                .derive(
                    active = true,
                    progress = progress(done = 120, total = 100),
                    indexed = 0,
                    eligible = 0,
                    skipped = 0,
                    excluded = 0,
                ).pending,
        )
    }

    private fun progress(
        done: Int,
        total: Int,
    ): IndexProgress =
        IndexProgress(
            phase = IndexPhase.INDEXING,
            done = done,
            total = total,
            skipped = 0,
            backend = BackendKind.GPU,
            msPerPhoto = null,
            eta = Eta.Unknown,
            pause = null,
            abort = null,
        )
}
