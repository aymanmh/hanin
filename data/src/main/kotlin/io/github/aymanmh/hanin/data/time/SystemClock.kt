/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.data.time

import io.github.aymanmh.hanin.domain.Clock
import javax.inject.Inject

/** Production wall clock. All persisted `*_at_ms` values come from the injected Clock. */
class SystemClock
    @Inject
    constructor() : Clock {
        override fun nowMs(): Long = System.currentTimeMillis()
    }
