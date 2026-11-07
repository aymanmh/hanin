/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import io.github.aymanmh.semanticphotosearch.app.DeveloperOptions
import io.github.aymanmh.semanticphotosearch.app.help.HelpScreen
import io.github.aymanmh.semanticphotosearch.app.onboarding.OnboardingScreen
import io.github.aymanmh.semanticphotosearch.app.onboarding.OnboardingViewModel
import io.github.aymanmh.semanticphotosearch.app.search.SearchViewModel
import io.github.aymanmh.semanticphotosearch.app.viewer.ViewerScreen
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import kotlinx.serialization.Serializable

@Serializable
data object Home : NavKey

@Serializable
data object Settings : NavKey

@Serializable
data object AdvancedSettings : NavKey

@Serializable
data object About : NavKey

@Serializable
data class Help(
    val sectionId: String? = null,
) : NavKey

@Serializable
data object ExcludedFolders : NavKey

@Serializable
data object SkippedPhotos : NavKey

@Serializable
data class Viewer(
    val snapshotToken: Long,
    val startId: Long,
) : NavKey

@Composable
fun PhotoSearchNavDisplay(developerOptions: DeveloperOptions) {
    val onboarding: OnboardingViewModel = hiltViewModel()
    val onboardingState by onboarding.state.collectAsState()
    when (onboardingState.onboardingDone) {
        false -> OnboardingScreen(onboarding)
        true -> PhotoSearchContent(developerOptions = developerOptions)
        null -> Unit
    }
}

@Composable
private fun PhotoSearchContent(developerOptions: DeveloperOptions) {
    val backStack = rememberNavBackStack(Home)
    // Hoisted above NavDisplay: the Home entry is disposed when Settings is on top, but this
    // ViewModel and its indexing/access state must survive the round trip (slice 9.2).
    val searchViewModel: SearchViewModel = hiltViewModel()

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        // Slice 9.1: no screen-to-screen flash; the app uses no navigation animation.
        transitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None) },
        popTransitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None) },
        predictivePopTransitionSpec = { _ ->
            ContentTransform(EnterTransition.None, ExitTransition.None)
        },
        entryProvider =
            entryProvider<NavKey> {
                entry<Home> {
                    SearchScreen(
                        viewModel = searchViewModel,
                        onOpenSettings = { backStack.add(Settings) },
                        onOpenSkippedPhotos = { backStack.add(SkippedPhotos) },
                        onOpenViewer = { snapshotToken, id ->
                            backStack.add(Viewer(snapshotToken = snapshotToken, startId = id.value))
                        },
                        onOpenHelp = { sectionId -> backStack.add(Help(sectionId)) },
                    )
                }
                entry<Settings> {
                    SettingsScreen(
                        developerOptions = developerOptions,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenDeveloperOptions = { key: NavKey -> backStack.add(key) },
                        onOpenAdvanced = { backStack.add(AdvancedSettings) },
                        onOpenAbout = { backStack.add(About) },
                        onOpenHelp = { backStack.add(Help()) },
                        onOpenExcludedFolders = { backStack.add(ExcludedFolders) },
                    )
                }
                entry<AdvancedSettings> {
                    AdvancedSettingsScreen(onBack = { backStack.removeLastOrNull() })
                }
                entry<About> {
                    AboutScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onOpenHelp = { backStack.add(Help()) },
                    )
                }
                entry<Help> { help ->
                    HelpScreen(
                        initialSectionId = help.sectionId,
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
                entry<ExcludedFolders> {
                    ExcludedFoldersScreen(onBack = { backStack.removeLastOrNull() })
                }
                entry<SkippedPhotos> {
                    SkippedPhotosScreen(onBack = { backStack.removeLastOrNull() })
                }
                entry<Viewer> { viewer ->
                    ViewerScreen(
                        snapshotToken = viewer.snapshotToken,
                        startId = MediaId(viewer.startId),
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
                developerOptions.registerEntries(scope = this, onBack = { backStack.removeLastOrNull() })
            },
    )
}
