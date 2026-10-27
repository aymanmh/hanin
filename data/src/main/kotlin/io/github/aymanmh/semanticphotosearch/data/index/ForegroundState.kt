/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import kotlinx.coroutines.flow.StateFlow

/** Whether the app has a visible foreground UI. Implemented by the app's lifecycle observer. */
interface ForegroundState {
    val foreground: StateFlow<Boolean>
}
