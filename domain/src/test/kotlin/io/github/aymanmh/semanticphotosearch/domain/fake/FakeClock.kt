/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain.fake

import io.github.aymanmh.semanticphotosearch.domain.Clock

class FakeClock(
    var currentMs: Long = 0L,
) : Clock {
    override fun nowMs(): Long = currentMs

    fun advanceBy(deltaMs: Long) {
        currentMs += deltaMs
    }

    fun setTo(ms: Long) {
        currentMs = ms
    }
}
