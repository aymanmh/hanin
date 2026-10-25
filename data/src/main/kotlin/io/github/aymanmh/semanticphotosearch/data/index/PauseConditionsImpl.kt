/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PauseRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Applies the rules in `runtime-behaviour.md` §3 to the process-wide [PauseSignalSource]. The
 * source is seeded, registered and kept for the life of the process by `PhotoSearchApp`, so this
 * works for app-open runs that have no service.
 *
 * The rule is created per collector: the service/banner and a run evaluate the same raw signals
 * without sharing mutable hysteresis state.
 */
@Singleton
class PauseConditionsImpl
    @Inject
    constructor(
        private val source: PauseSignalSource,
    ) : PauseConditions {
        override val active: Flow<Set<PauseReason>> =
            flow {
                val rule = PauseRule()
                source.signals
                    .map { rule.evaluate(it) }
                    .distinctUntilChanged()
                    .collect { emit(it) }
            }
    }
