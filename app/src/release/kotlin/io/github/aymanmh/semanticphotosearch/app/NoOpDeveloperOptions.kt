/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

class NoOpDeveloperOptions
    @Inject
    constructor() : DeveloperOptions {
        override val isAvailable: Boolean = false

        private val overlay = MutableStateFlow(false)
        override val scoreOverlay: StateFlow<Boolean> = overlay.asStateFlow()

        override fun setScoreOverlay(enabled: Boolean) = Unit

        @Composable
        override fun DeveloperEntry(onOpen: (NavKey) -> Unit) = Unit

        @Composable
        override fun ScoreOverlayAction() = Unit

        override fun registerEntries(
            scope: EntryProviderScope<NavKey>,
            onBack: () -> Unit,
        ) = Unit
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class ReleaseDeveloperOptionsModule {
    @Binds
    @Singleton
    abstract fun bindDeveloperOptions(impl: NoOpDeveloperOptions): DeveloperOptions
}
