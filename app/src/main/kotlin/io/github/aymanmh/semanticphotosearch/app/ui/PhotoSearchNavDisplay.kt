/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import io.github.aymanmh.semanticphotosearch.app.DeveloperOptions
import kotlinx.serialization.Serializable

@Serializable
data object Home : NavKey

@Serializable
data object Settings : NavKey

@Serializable
data object SkippedPhotos : NavKey

@Serializable
data class Viewer(
    val mediaId: Long,
) : NavKey

@Composable
fun PhotoSearchNavDisplay(developerOptions: DeveloperOptions) {
    val backStack = rememberNavBackStack(Home)

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider =
            entryProvider<NavKey> {
                entry<Home> {
                    SearchScreen(
                        onOpenSettings = { backStack.add(Settings) },
                        onOpenSkippedPhotos = { backStack.add(SkippedPhotos) },
                        onOpenViewer = { mediaId -> backStack.add(Viewer(mediaId.value)) },
                        showScores = developerOptions.isAvailable,
                    )
                }
                entry<Settings> {
                    SettingsScreen(
                        developerOptions = developerOptions,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenDeveloperOptions = { key: NavKey -> backStack.add(key) },
                    )
                }
                entry<SkippedPhotos> {
                    SkippedPhotosScreen(onBack = { backStack.removeLastOrNull() })
                }
                entry<Viewer> { viewer ->
                    ViewerPlaceholderScreen(
                        mediaId = viewer.mediaId,
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
                developerOptions.registerEntries(scope = this, onBack = { backStack.removeLastOrNull() })
            },
    )
}
