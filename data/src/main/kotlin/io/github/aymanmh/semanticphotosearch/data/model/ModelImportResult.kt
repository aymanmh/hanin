/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

enum class ModelImportResult {
    INSTALLED,
    SIZE_MISMATCH,
    HASH_MISMATCH,
    NO_SPACE,
    IO_ERROR,
}
