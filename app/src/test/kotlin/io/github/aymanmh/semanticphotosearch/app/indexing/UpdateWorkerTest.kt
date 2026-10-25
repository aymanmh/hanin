/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateWorkerTest {
    @Test
    fun pendingZeroStillRequestsARun() =
        runBlocking {
            var runs = 0
            var escalations = 0
            var foregrounds = 0

            runUpdate(
                pending = 0,
                requestPeriodic = { escalations++ },
                showForeground = { foregrounds++ },
                runPeriodic = {
                    runs++
                    true
                },
            )

            assertEquals(1, runs)
            assertEquals(0, escalations)
            assertEquals(0, foregrounds)
        }

    @Test
    fun largePendingCountEscalatesWithoutARun() =
        runBlocking {
            var runs = 0
            var escalations = 0

            runUpdate(
                pending = UPDATE_ESCALATION_THRESHOLD + 1,
                requestPeriodic = { escalations++ },
                showForeground = {},
                runPeriodic = {
                    runs++
                    true
                },
            )

            assertEquals(0, runs)
            assertEquals(1, escalations)
        }

    @Test
    fun moreThanFiftyPendingPhotosShowForegroundBeforeTheRun() =
        runBlocking {
            var foregrounds = 0
            var runs = 0

            runUpdate(
                pending = UPDATE_FOREGROUND_THRESHOLD + 1,
                requestPeriodic = {},
                showForeground = { foregrounds++ },
                runPeriodic = {
                    runs++
                    true
                },
            )

            assertEquals(1, foregrounds)
            assertEquals(1, runs)
        }
}
