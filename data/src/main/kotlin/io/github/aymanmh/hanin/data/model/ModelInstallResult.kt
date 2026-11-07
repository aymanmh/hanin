/*
 * Hanin
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.data.model

enum class ModelInstallResult {
    INSTALLED,
    SOURCE_MISSING,
    SIZE_MISMATCH,
    HASH_MISMATCH,
    IO_ERROR,
}
