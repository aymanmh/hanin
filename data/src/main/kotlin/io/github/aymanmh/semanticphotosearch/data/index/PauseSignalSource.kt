/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.PauseSignals
import kotlinx.coroutines.flow.Flow

/**
 * Platform source of pause signals. Implemented in `:app` over PowerManager and the battery
 * broadcasts; the service calls [start] when it starts and [stop] in `onDestroy`.
 */
interface PauseSignalSource {
    val signals: Flow<PauseSignals>

    fun start()

    fun stop()
}
