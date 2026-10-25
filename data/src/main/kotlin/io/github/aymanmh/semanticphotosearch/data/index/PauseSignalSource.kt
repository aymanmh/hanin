/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.flow.Flow

/**
 * Platform source of pause signals. Implemented in `:app` over PowerManager, the battery
 * broadcasts and `IndexRunStore.userPaused`. It is process-wide: `PhotoSearchApp` calls [start]
 * once in `onCreate`, and the receivers stay registered until the process dies.
 */
interface PauseSignalSource {
    val signals: Flow<PauseSignals>

    /** Current platform values, used as the synchronous seed of the hot pause state. */
    val current: PauseSignals

    fun start()
}
