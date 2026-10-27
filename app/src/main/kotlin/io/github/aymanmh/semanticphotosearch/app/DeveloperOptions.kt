/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.flow.StateFlow

/**
 * The debug-only developer entry point. The release variant binds a no-op implementation so that
 * production code never references dev-tools screens.
 */
interface DeveloperOptions {
    val isAvailable: Boolean

    /**
     * The similarity-score overlay toggle. Debug/benchmark builds persist it in a dev-only store;
     * the release implementation is always false and cannot be switched on.
     */
    val scoreOverlay: StateFlow<Boolean>

    fun setScoreOverlay(enabled: Boolean)

    @Composable
    fun DeveloperEntry(onOpen: (NavKey) -> Unit)

    /** The quick results-screen toggle; a no-op in release. */
    @Composable
    fun ScoreOverlayAction()

    fun registerEntries(
        scope: EntryProviderScope<NavKey>,
        onBack: () -> Unit,
    )
}
