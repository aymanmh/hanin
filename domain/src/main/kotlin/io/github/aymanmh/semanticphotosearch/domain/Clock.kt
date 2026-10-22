/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** Wall-clock time in ms. `:data` binds the system clock; tests use FakeClock. */
fun interface Clock {
    fun nowMs(): Long
}
