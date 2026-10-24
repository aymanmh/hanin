/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

enum class ModelInstallResult {
    INSTALLED,
    SOURCE_MISSING,
    SIZE_MISMATCH,
    HASH_MISMATCH,
    IO_ERROR,
}
