/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.data.di.ProcessScope
import io.github.aymanmh.semanticphotosearch.domain.ChargingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** Process-wide charging state for the charging policy (slice 9.2). */
@Singleton
class ChargingStateImpl
    @Inject
    constructor(
        source: PauseSignalSource,
        @ProcessScope scope: CoroutineScope,
    ) : ChargingState {
        override val charging: StateFlow<Boolean> =
            source.signals
                .map { it.charging }
                .distinctUntilChanged()
                .stateIn(
                    scope = scope,
                    started = SharingStarted.Eagerly,
                    initialValue = source.current.charging,
                )
    }
