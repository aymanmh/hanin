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

/**
 * U-WORK (slice 9.1): the "queued" line is derived from the active run's stored diff scope, not
 * from the mere presence of a deferred trigger. Covers access upgrade alone, exclusion alone, both
 * in either order, and both while idle.
 */
class QueuedRunTest {
    @Test
    fun idleNeverShowsTheQueuedLine() {
        assertFalse(
            queuedRunVisible(
                active = false,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 100,
            ),
        )
    }

    @Test
    fun aDeferredServiceRunAlwaysQueues() {
        assertTrue(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.FIRST_INDEX,
                activeAccess = PhotoAccess.FULL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 100,
                currentEligible = 100,
            ),
        )
        assertTrue(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.REINDEX,
                activeAccess = PhotoAccess.PARTIAL,
                currentAccess = PhotoAccess.PARTIAL,
                activeEligible = 10,
                currentEligible = 10,
            ),
        )
    }

    @Test
    fun anAccessUpgradeQueuesOnlyWhenTheActiveRunSawLimitedAccess() {
        assertTrue(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 10,
            ),
        )
        assertFalse(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.FULL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 10,
            ),
        )
    }

    @Test
    fun anExclusionQueuesOnlyWhenTheActiveRunSawTheOldEligibleSet() {
        assertTrue(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.FULL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 100,
                currentEligible = 97,
            ),
        )
        assertFalse(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.FULL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 97,
                currentEligible = 97,
            ),
        )
    }

    @Test
    fun bothChangesQueueIfEitherPartIsNotYetInTheRun() {
        // Upgrade first, then exclusion: the run saw limited access.
        assertTrue(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 97,
            ),
        )
        // Exclusion first, then upgrade: the run saw full access but the old eligible set.
        assertTrue(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.FULL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 100,
                currentEligible = 97,
            ),
        )
        // The run already picked up both: this is the reported false message.
        assertFalse(
            queuedRunVisible(
                active = true,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.FULL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 97,
                currentEligible = 97,
            ),
        )
    }

    @Test
    fun bothChangesWhileIdleDoNotQueue() {
        assertFalse(
            queuedRunVisible(
                active = false,
                queued = IndexTrigger.APP_OPEN,
                activeAccess = PhotoAccess.PARTIAL,
                currentAccess = PhotoAccess.FULL,
                activeEligible = 10,
                currentEligible = 97,
            ),
        )
    }
}
