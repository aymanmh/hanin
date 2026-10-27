/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** U-WORK (slice 9.4): the waiting line wins over every queued line. */
class BannerStateTest {
    @Test
    fun waitingWithLimitedAccessShowsOnlyTheWaitingText() {
        val banner =
            IndexingBannerState(
                active = false,
                waitingForCharger = true,
                waitingPending = 5,
                queuedVisible = true,
                queuedFullLibrary = false,
            )

        assertNull(banner.queuedText)
    }

    @Test
    fun aFullQueuedRunUsesTheFullLibraryText() {
        val banner = IndexingBannerState(active = true, queuedVisible = true, queuedFullLibrary = true)

        assertEquals(QueuedBannerText.FULL_LIBRARY, banner.queuedText)
    }

    @Test
    fun aLimitedQueuedRunUsesTheNeutralText() {
        val banner = IndexingBannerState(active = true, queuedVisible = true, queuedFullLibrary = false)

        assertEquals(QueuedBannerText.MORE_PHOTOS, banner.queuedText)
    }
}
