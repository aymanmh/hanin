/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.data.di.ProcessScope
import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PauseRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Applies the rules in `runtime-behaviour.md` §3 to the process-wide [PauseSignalSource].
 *
 * One [PauseRule] instance is shared by the whole process, and [active] is a hot [StateFlow]
 * started eagerly on the process scope. Every collector, including `RunIndexing`'s per-photo
 * `first()` calls, sees the same thermal / low-battery hysteresis.
 */
@Singleton
class PauseConditionsImpl
    @Inject
    constructor(
        private val source: PauseSignalSource,
        @ProcessScope private val scope: CoroutineScope,
    ) : PauseConditions {
        private val rule = PauseRule()

        override val active: StateFlow<Set<PauseReason>> =
            source.signals
                .map { rule.evaluate(it) }
                .distinctUntilChanged()
                .stateIn(
                    scope = scope,
                    started = SharingStarted.Eagerly,
                    initialValue = rule.evaluate(source.current),
                )
    }
