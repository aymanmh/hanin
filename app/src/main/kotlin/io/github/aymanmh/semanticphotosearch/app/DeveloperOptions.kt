/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey

/**
 * The debug-only developer entry point. The release variant binds a no-op implementation so that
 * production code never references dev-tools screens.
 */
interface DeveloperOptions {
    val isAvailable: Boolean

    @Composable
    fun DeveloperEntry(onOpen: (NavKey) -> Unit)

    fun registerEntries(
        scope: EntryProviderScope<NavKey>,
        onBack: () -> Unit,
    )
}
