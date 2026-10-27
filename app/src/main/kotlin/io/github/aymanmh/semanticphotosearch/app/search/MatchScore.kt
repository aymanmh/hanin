/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import java.util.Locale

/**
 * The numeric part of the match-score label: two decimals with a decimal point, never a comma, so
 * a screenshot means the same thing on every locale. A file-name-only row has no score and gets no
 * label. The caller adds the "Match" prefix from resources.
 */
internal fun matchScoreLabel(score: Float?): String? = score?.let { String.format(Locale.ROOT, "%.2f", it) }
