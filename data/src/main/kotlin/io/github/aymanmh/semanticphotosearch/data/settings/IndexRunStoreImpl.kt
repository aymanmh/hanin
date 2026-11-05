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
import io.github.aymanmh.semanticphotosearch.domain.EligibleCounts
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PendingMassRemoval
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IndexRunStoreImpl
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : IndexRunStore {
        private val data: Flow<Preferences> =
            dataStore.data.catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }

        override suspend fun pendingMassRemoval(): PendingMassRemoval? {
            val preferences = data.first()
            val count = preferences[PreferencesKeys.pendingMassRemoval] ?: 0
            if (count <= 0) return null
            return PendingMassRemoval(
                count = count,
                firstSeenMs = preferences[PreferencesKeys.pendingMassRemovalAtMs] ?: 0,
            )
        }

        override suspend fun setPendingMassRemoval(value: PendingMassRemoval?) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.pendingMassRemoval] = value?.count ?: 0
                preferences[PreferencesKeys.pendingMassRemovalAtMs] = value?.firstSeenMs ?: 0
            }
        }

        override suspend fun mediaStoreVersions(): Map<String, String> {
            val stored = data.first()[PreferencesKeys.mediaStoreVersions] ?: emptySet()
            val versions = LinkedHashMap<String, String>()
            for (entry in stored) {
                val separator = entry.indexOf('=')
                if (separator <= 0) continue
                versions[entry.substring(0, separator)] = entry.substring(separator + 1)
            }
            return versions
        }

        override suspend fun setMediaStoreVersions(versions: Map<String, String>) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.mediaStoreVersions] =
                    versions.map { (volume, version) -> "$volume=$version" }.toSet()
            }
        }

        override suspend fun lastAccessLevel(): PhotoAccess? {
            val stored = data.first()[PreferencesKeys.lastAccessLevel].orEmpty()
            if (stored.isEmpty()) return null
            return PhotoAccess.entries.firstOrNull { it.name == stored }
        }

        override suspend fun setLastAccessLevel(access: PhotoAccess) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.lastAccessLevel] = access.name
            }
        }

        override suspend fun lastEligibleCounts(): EligibleCounts {
            val preferences = data.first()
            return EligibleCounts(
                photos = preferences[PreferencesKeys.lastEligiblePhotos] ?: 0,
                videos = preferences[PreferencesKeys.lastEligibleVideos] ?: 0,
            )
        }

        override suspend fun setLastEligibleCounts(counts: EligibleCounts) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.lastEligiblePhotos] = counts.photos
                preferences[PreferencesKeys.lastEligibleVideos] = counts.videos
            }
        }

        override suspend fun lastExcludedCount(): Int = data.first()[PreferencesKeys.lastExcludedCount] ?: 0

        override suspend fun setLastExcludedCount(count: Int) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.lastExcludedCount] = count
            }
        }

        override suspend fun lastUpdateCompletedMs(): Long = data.first()[PreferencesKeys.lastUpdateCompletedMs] ?: 0

        override suspend fun setLastUpdateCompletedMs(ms: Long) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.lastUpdateCompletedMs] = ms
            }
        }

        override val bulkIndexInProgress: Flow<Boolean> =
            data.map { it[PreferencesKeys.bulkIndexInProgress] ?: false }.distinctUntilChanged()

        override val bulkIndexTrigger: Flow<String> =
            data.map { it[PreferencesKeys.bulkIndexTrigger].orEmpty() }.distinctUntilChanged()

        override suspend fun setBulkIndexInProgress(
            value: Boolean,
            trigger: IndexTrigger?,
        ) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.bulkIndexInProgress] = value
                preferences[PreferencesKeys.bulkIndexTrigger] =
                    if (value) trigger?.name.orEmpty() else ""
            }
        }

        override val userPaused: Flow<Boolean> =
            data.map { it[PreferencesKeys.userPaused] ?: false }.distinctUntilChanged()

        override suspend fun setUserPaused(value: Boolean) {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.userPaused] = value
            }
        }
    }
