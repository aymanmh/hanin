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
)

/** AUTO = GPU for bulk index, CPU otherwise. */
enum class BackendMode {
    AUTO,
    GPU,
    CPU,
}
