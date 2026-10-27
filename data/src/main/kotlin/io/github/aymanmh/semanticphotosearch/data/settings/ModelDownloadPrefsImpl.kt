/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import io.github.aymanmh.semanticphotosearch.domain.ModelDownloadPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The only reader and writer of `mobile_data_allowed_for_download` (`code-contracts.md` §4). */
@Singleton
class ModelDownloadPrefsImpl
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : ModelDownloadPrefs {
        override val mobileDataAllowed: Flow<Boolean> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) emit(emptyPreferences()) else throw error
                }.map { it[PreferencesKeys.mobileDataAllowedForDownload] ?: false }
                .distinctUntilChanged()

        override suspend fun setMobileDataAllowed(value: Boolean) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.mobileDataAllowedForDownload] = value
            }
        }
    }
