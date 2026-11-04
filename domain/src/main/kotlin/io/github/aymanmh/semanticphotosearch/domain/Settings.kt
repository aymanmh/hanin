/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

data class AppSettings(
    val excludedBucketIds: Set<Long> = emptySet(),
    val historyEnabled: Boolean = true,
    val updatesOnlyWhileCharging: Boolean = true,
    val backendMode: BackendMode = BackendMode.AUTO,
    val visionTokens: Int = 70,
    val onboardingDone: Boolean = false,
    val batteryExemptionAsked: Boolean = false,
    val photoPermissionAsked: Boolean = false,
    /** Furthest-reached onboarding step ordinal (`OnboardingStep` in :app); 0 = PHOTOS. */
    val onboardingStep: Int = 0,
    /** The limited-access intro card was dismissed or acted on; cleared when access is FULL/NONE. */
    val partialAccessIntroDismissed: Boolean = false,
    /** Slice 9.1: draw the similarity score on result thumbnails (all builds, off by default). */
    val showMatchScores: Boolean = false,
    /** Rev. 4.0: index and search videos. Written by onboarding and SetVideoIndexing only. */
    val indexVideos: Boolean = false,
)

/** AUTO = GPU for bulk index, CPU otherwise. */
enum class BackendMode {
    AUTO,
    GPU,
    CPU,
}
