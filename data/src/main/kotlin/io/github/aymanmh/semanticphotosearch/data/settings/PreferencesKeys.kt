/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey

internal object PreferencesKeys {
    val excludedBucketIds = stringSetPreferencesKey("excluded_bucket_ids")
    val historyEnabled = booleanPreferencesKey("history_enabled")
    val updatesOnlyWhileCharging = booleanPreferencesKey("updates_only_charging")
    val backendMode = stringPreferencesKey("backend_mode")
    val visionTokens = intPreferencesKey("vision_tokens")
    val onboardingDone = booleanPreferencesKey("onboarding_done")
    val batteryExemptionAsked = booleanPreferencesKey("battery_exemption_asked")
    val photoPermissionAsked = booleanPreferencesKey("photo_permission_asked")
    val onboardingStepKey = stringPreferencesKey("onboarding_step_key")

    /**
     * The old Int ordinal. Read only to detect (and discard) a value written by a pre-13.1 build;
     * never written. The new key lives under its own name because DataStore's key equality is by
     * name, so the same name cannot hold both types.
     */
    val onboardingStepLegacyOrdinal = intPreferencesKey("onboarding_step")
    val partialAccessIntroDismissed = booleanPreferencesKey("partial_access_intro_dismissed")
    val showMatchScores = booleanPreferencesKey("show_match_scores")
    val indexVideos = booleanPreferencesKey("index_videos")

    val bulkIndexInProgress = booleanPreferencesKey("bulk_index_in_progress")
    val bulkIndexTrigger = stringPreferencesKey("bulk_index_trigger")
    val userPaused = booleanPreferencesKey("user_paused")
    val modelFileSha256 = stringPreferencesKey("model_file_sha256")
    val mediaStoreVersions = stringSetPreferencesKey("mediastore_versions")
    val pendingMassRemoval = intPreferencesKey("pending_mass_removal")
    val pendingMassRemovalAtMs = longPreferencesKey("pending_mass_removal_at_ms")
    val lastAccessLevel = stringPreferencesKey("last_access_level")
    val lastEligiblePhotos = intPreferencesKey("last_eligible_photos")
    val lastEligibleVideos = intPreferencesKey("last_eligible_videos")
    val lastExcludedCount = intPreferencesKey("last_excluded_count")
    val lastUpdateCompletedMs = longPreferencesKey("last_update_completed_ms")
    val mobileDataAllowedForDownload = booleanPreferencesKey("mobile_data_allowed_for_download")
}
