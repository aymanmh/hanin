/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PauseRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Combines the platform signals with the persisted user pause. The rule (and its thermal /
 * low-battery hysteresis) is created per collector, so the service and the run agree without
 * sharing mutable state.
 */
@Singleton
class PauseConditionsImpl
    @Inject
    constructor(
        private val source: PauseSignalSource,
        private val runStore: IndexRunStore,
    ) : PauseConditions {
        override val active: Flow<Set<PauseReason>> =
            flow {
                val rule = PauseRule()
                combine(source.signals, runStore.userPaused) { signals, userPaused ->
                    rule.evaluate(signals.copy(userPaused = userPaused))
                }.distinctUntilChanged().collect { emit(it) }
            }

        fun start() = source.start()

        fun stop() = source.stop()
    }
