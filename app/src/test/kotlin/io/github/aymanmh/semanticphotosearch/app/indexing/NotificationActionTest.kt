/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** U-NOTIF (slice 9.5): the notification action is derived from the real run state. */
class NotificationActionTest {
    @Test
    fun aRunningRunOffersPause() {
        val action =
            notificationAction(
                active = true,
                waitingForCharger = false,
                userPaused = false,
                phase = IndexPhase.INDEXING,
            )

        assertEquals(NotificationAction.PAUSE, action)
        assertEquals(false, action?.resume)
    }

    @Test
    fun aUserPausedRunOffersResume() {
        val action =
            notificationAction(
                active = true,
                waitingForCharger = false,
                userPaused = true,
                phase = IndexPhase.PAUSED,
            )

        assertEquals(NotificationAction.RESUME, action)
        assertEquals(true, action?.resume)
    }

    @Test
    fun waitingAndInactiveRunsOfferNoAction() {
        assertNull(notificationAction(active = false, waitingForCharger = false, userPaused = true, phase = null))
        assertNull(notificationAction(active = true, waitingForCharger = true, userPaused = true, phase = null))
    }

    @Test
    fun completedAndAbortedRunsOfferNoAction() {
        assertNull(notificationAction(active = false, waitingForCharger = false, userPaused = false, phase = IndexPhase.DONE))
        assertNull(notificationAction(active = false, waitingForCharger = false, userPaused = false, phase = IndexPhase.ABORTED))
    }
}
