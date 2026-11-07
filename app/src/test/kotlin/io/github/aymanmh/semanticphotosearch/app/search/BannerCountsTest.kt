/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** U-UI 6: banner pending/excluded counts (patch 6.1). */
class BannerCountsTest {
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
    fun uPending1EligibleBelowIndexedGivesPendingZero() {
        // Slice 14.3: the stored eligible count can lag the live indexed count after a
        // reconcile/removal. The display must read 0, never a negative pending.
        val counts =
            BannerCountsRule.derive(
                active = false,
                progress = null,
                indexed = 120,
                eligible = 100,
                skipped = 0,
                excluded = 0,
            )

        assertEquals(0, counts.pending)
        assertEquals(120, counts.indexed)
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

    @Test
    fun pendingCountsItemsWhileProgressAndEtaUseWorkUnits() {
        val counts =
            BannerCountsRule.derive(
                active = true,
                progress =
                    IndexProgress(
                        phase = IndexPhase.INDEXING,
                        done = 30,
                        total = 70,
                        skipped = 0,
                        backend = BackendKind.GPU,
                        msPerPhoto = null,
                        eta = Eta.Unknown,
                        pause = null,
                        abort = null,
                        kind = MediaKind.VIDEO,
                        photosDone = 2,
                        photosTotal = 5,
                        videosDone = 1,
                        videosTotal = 3,
                    ),
                indexed = 0,
                eligible = 0,
                skipped = 0,
                excluded = 0,
            )

        assertEquals(5, counts.pending)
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
            kind = MediaKind.PHOTO,
            photosDone = done,
            photosTotal = total,
        )
}
