/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexRunStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-PAUSE (13.5 F): the one persisted pause state and its single writer. */
class SetUserPausedTest {
    @Test
    fun uPause7OneUseCaseWritesThePersistedStateAndASecondInstanceReadsIt() =
        runTest {
            val store = FakeIndexRunStore()
            val set = SetUserPaused(store)

            assertTrue(set(true))
            assertTrue(store.userPaused.first())
            assertTrue(SetUserPaused(store).invoke(true))

            assertFalse(set(false))
            assertFalse(store.userPaused.first())
        }

    @Test
    fun uPause8ToggleFlipsTheObservedStateAndASecondTapIsConsistent() =
        runTest {
            val store = FakeIndexRunStore()
            val set = SetUserPaused(store)

            assertTrue(set.toggle())
            assertFalse(set.toggle())
            // Two taps end in the state the observed value says: running, never split.
            assertFalse(store.userPaused.first())
        }

    @Test
    fun uPause9RacingWritesAreSerialised() =
        runTest {
            val store = FakeIndexRunStore()
            val set = SetUserPaused(store)

            launch { set(true) }
            launch { set(true) }
            launch { set(true) }
            advanceUntilIdle()
            assertTrue(store.userPaused.first())

            // Whichever order the scheduler picks, the last completed write is the state.
            assertFalse(set(false))
            assertFalse(store.userPaused.first())

            val first = launch { set.toggle() }
            val second = launch { set.toggle() }
            first.join()
            second.join()
            advanceUntilIdle()
            assertFalse(store.userPaused.first())
        }
}
