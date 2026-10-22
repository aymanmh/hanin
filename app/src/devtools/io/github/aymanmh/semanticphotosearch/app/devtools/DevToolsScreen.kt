/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.DeveloperOptions
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data object DevTools : NavKey

class DevToolsDeveloperOptions
    @Inject
    constructor() : DeveloperOptions {
        override val isAvailable: Boolean = true

        @OptIn(ExperimentalMaterial3Api::class)
        @Composable
        override fun DeveloperEntry(onOpen: (NavKey) -> Unit) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.developer_options_entry)) },
                modifier = Modifier.clickable { onOpen(DevTools) },
            )
        }

        override fun registerEntries(
            scope: EntryProviderScope<NavKey>,
            onBack: () -> Unit,
        ) {
            scope.entry<DevTools> {
                DevToolsScreen(onBack = onBack)
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevToolsScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.developer_options_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.back_content_description),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.developer_options_placeholder))
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DevToolsModule {
    @Binds
    @Singleton
    abstract fun bindDeveloperOptions(impl: DevToolsDeveloperOptions): DeveloperOptions
}
