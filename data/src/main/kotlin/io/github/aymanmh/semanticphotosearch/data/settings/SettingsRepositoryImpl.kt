/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.ONBOARDING_STEP_LEGACY_ORDINAL
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : SettingsRepository {
        override val settings: Flow<AppSettings> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) emit(emptyPreferences()) else throw error
                }.map { it.toAppSettings() }

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            dataStore.edit { preferences ->
                preferences.writeSettings(transform(preferences.toAppSettings()))
            }
        }
    }

internal fun Preferences.toAppSettings(): AppSettings =
    AppSettings(
        excludedBucketIds =
            this[PreferencesKeys.excludedBucketIds]
                .orEmpty()
                .mapNotNull { it.toLongOrNull() }
                .toSet(),
        historyEnabled = this[PreferencesKeys.historyEnabled] ?: true,
        updatesOnlyWhileCharging = this[PreferencesKeys.updatesOnlyWhileCharging] ?: true,
        backendMode =
            this[PreferencesKeys.backendMode]
                ?.let { stored -> BackendMode.entries.firstOrNull { it.name == stored } }
                ?: BackendMode.AUTO,
        visionTokens = this[PreferencesKeys.visionTokens] ?: 70,
        onboardingDone = this[PreferencesKeys.onboardingDone] ?: false,
        batteryExemptionAsked = this[PreferencesKeys.batteryExemptionAsked] ?: false,
        photoPermissionAsked = this[PreferencesKeys.photoPermissionAsked] ?: false,
        onboardingStep = readOnboardingStep(),
        partialAccessIntroDismissed = this[PreferencesKeys.partialAccessIntroDismissed] ?: false,
        showMatchScores = this[PreferencesKeys.showMatchScores] ?: false,
        indexVideos = this[PreferencesKeys.indexVideos] ?: false,
    )

/**
 * The new stable-key value when present. A legacy Int ordinal is reported as
 * [ONBOARDING_STEP_LEGACY_ORDINAL] so :app can discard it and restart onboarding; an unknown key
 * is passed through for the same decision on the :app side.
 */
private fun Preferences.readOnboardingStep(): String? =
    this[PreferencesKeys.onboardingStepKey]
        ?: if (this[PreferencesKeys.onboardingStepLegacyOrdinal] != null) {
            ONBOARDING_STEP_LEGACY_ORDINAL
        } else {
            null
        }

internal fun MutablePreferences.writeSettings(settings: AppSettings) {
    this[PreferencesKeys.excludedBucketIds] = settings.excludedBucketIds.map { it.toString() }.toSet()
    this[PreferencesKeys.historyEnabled] = settings.historyEnabled
    this[PreferencesKeys.updatesOnlyWhileCharging] = settings.updatesOnlyWhileCharging
    this[PreferencesKeys.backendMode] = settings.backendMode.name
    this[PreferencesKeys.visionTokens] = settings.visionTokens
    this[PreferencesKeys.onboardingDone] = settings.onboardingDone
    this[PreferencesKeys.batteryExemptionAsked] = settings.batteryExemptionAsked
    this[PreferencesKeys.photoPermissionAsked] = settings.photoPermissionAsked
    val onboardingStep = settings.onboardingStep
    if (onboardingStep != null) {
        this[PreferencesKeys.onboardingStepKey] = onboardingStep
    } else {
        remove(PreferencesKeys.onboardingStepKey)
    }
    // The legacy ordinal is discarded on the first write; there is nothing to migrate.
    remove(PreferencesKeys.onboardingStepLegacyOrdinal)
    this[PreferencesKeys.partialAccessIntroDismissed] = settings.partialAccessIntroDismissed
    this[PreferencesKeys.showMatchScores] = settings.showMatchScores
    this[PreferencesKeys.indexVideos] = settings.indexVideos
}
