/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * The one writer of the persisted user pause (13.5 F). The in-app control, the notification action
 * and the dev-tools control all call this use case; every surface observes the same
 * `IndexRunStore.userPaused` flow. The mutex serialises a double tap or two racing actions.
 */
class SetUserPaused
    @Inject
    constructor(
        private val runStore: IndexRunStore,
    ) {
        private val mutex = Mutex()

        suspend operator fun invoke(paused: Boolean): Boolean =
            mutex.withLock {
                runStore.setUserPaused(paused)
                paused
            }

        /** Flips the persisted value and returns the new state, for a state-driven notification. */
        suspend fun toggle(): Boolean =
            mutex.withLock {
                val paused = !runStore.userPaused.first()
                runStore.setUserPaused(paused)
                paused
            }
    }
