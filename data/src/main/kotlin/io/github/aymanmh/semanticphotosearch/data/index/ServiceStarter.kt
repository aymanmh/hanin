/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger

/**
 * Starts [IndexingService]. Implemented in `:app`, which owns the Android component.
 * The coordinator uses this for update escalation and after an interrupted service run.
 */
interface ServiceStarter {
    fun start(
        trigger: IndexTrigger,
        forceNow: Boolean = false,
    )

    /** True when the app may start a foreground service from the background (battery exemption). */
    fun canStartFromBackground(): Boolean
}
