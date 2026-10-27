/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import java.util.Locale

/** Debug/benchmark builds only: the overlay cannot be on in release even if a toggle says so. */
internal fun scoreOverlayVisible(
    developerOptionsAvailable: Boolean,
    enabled: Boolean,
): Boolean = developerOptionsAvailable && enabled

/**
 * The score label for the debug overlay: two decimals with a decimal point, never a comma, so a
 * screenshot means the same thing on every locale. A file-name-only row has no score and gets no
 * label. Nothing is formatted when the toggle is off.
 */
internal fun debugScoreLabel(
    score: Float?,
    overlayEnabled: Boolean,
): String? {
    if (!overlayEnabled) return null
    return score?.let { String.format(Locale.ROOT, "%.2f", it) }
}
