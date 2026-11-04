/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import org.junit.Assert.assertEquals
import org.junit.Test

/** U-WORK (slice 9.5): a waiting background work is never downgraded. */
class BackgroundWaitMergeTest {
    @Test
    fun anUpdateCannotDowngradeAWaitingReindex() {
        val merged =
            mergeBackgroundWait(
                existing = BackgroundWait(IndexTrigger.REINDEX, 101),
                incoming = BackgroundWait(IndexTrigger.APP_OPEN, 5),
            )

        assertEquals(IndexTrigger.REINDEX, merged.trigger)
        assertEquals(101, merged.pendingCount)
    }

    @Test
    fun aReindexUpgradesAWaitingUpdate() {
        val merged =
            mergeBackgroundWait(
                existing = BackgroundWait(IndexTrigger.APP_OPEN, 101),
                incoming = BackgroundWait(IndexTrigger.REINDEX, 150),
            )

        assertEquals(IndexTrigger.REINDEX, merged.trigger)
        assertEquals(150, merged.pendingCount)
    }

    @Test
    fun anUpdateCannotDowngradeAWaitingFirstIndex() {
        val merged =
            mergeBackgroundWait(
                existing = BackgroundWait(IndexTrigger.FIRST_INDEX, 101),
                incoming = BackgroundWait(IndexTrigger.PERIODIC, 200),
            )

        assertEquals(IndexTrigger.FIRST_INDEX, merged.trigger)
        assertEquals(200, merged.pendingCount)
    }

    @Test
    fun uWork7TheMergeComparesWorkUnits() {
        val merged =
            mergeBackgroundWait(
                existing = BackgroundWait(IndexTrigger.APP_OPEN, 102),
                incoming = BackgroundWait(IndexTrigger.APP_OPEN, 90),
            )

        assertEquals(102, merged.pendingCount)
    }

    @Test
    fun equalRanksKeepTheLargerPendingScope() {
        val merged =
            mergeBackgroundWait(
                existing = BackgroundWait(IndexTrigger.APP_OPEN, 101),
                incoming = BackgroundWait(IndexTrigger.PERIODIC, 97),
            )

        assertEquals(IndexTrigger.APP_OPEN, merged.trigger)
        assertEquals(101, merged.pendingCount)
    }
}
