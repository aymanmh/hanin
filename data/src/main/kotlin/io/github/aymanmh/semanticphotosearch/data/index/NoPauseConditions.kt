/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

/** Slice-4 placeholder: indexing never pauses. Slice 5 binds the real pause rules. */
@Singleton
class NoPauseConditions
    @Inject
    constructor() : PauseConditions {
        override val active: Flow<Set<PauseReason>> = flowOf(emptySet())
    }
