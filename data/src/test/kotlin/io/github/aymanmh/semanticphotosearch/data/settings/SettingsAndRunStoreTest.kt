/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.EligibleCounts
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.ONBOARDING_STEP_LEGACY_ORDINAL
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsAndRunStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settings: SettingsRepositoryImpl
    private lateinit var runStore: IndexRunStoreImpl
    private lateinit var downloadPrefs: ModelDownloadPrefsImpl

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(temporaryFolder.root, "settings.preferences_pb") },
            )
        settings = SettingsRepositoryImpl(dataStore)
        runStore = IndexRunStoreImpl(dataStore)
        downloadPrefs = ModelDownloadPrefsImpl(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun defaultsEqualAppSettings() =
        runBlocking {
            assertEquals(AppSettings(), settings.settings.first())
            assertFalse(settings.settings.first().showMatchScores)
        }

    @Test
    fun eachSettingRoundTrips() =
        runBlocking {
            val expected =
                AppSettings(
                    excludedBucketIds = setOf(1L, -2L, 3L),
                    historyEnabled = false,
                    updatesOnlyWhileCharging = false,
                    backendMode = BackendMode.CPU,
                    visionTokens = 140,
                    onboardingDone = true,
                    batteryExemptionAsked = true,
                    photoPermissionAsked = true,
                    onboardingStep = "videos",
                    partialAccessIntroDismissed = true,
                    showMatchScores = true,
                    indexVideos = true,
                )

            settings.update { expected }

            assertEquals(expected, settings.settings.first())
        }

    @Test
    fun onboardingStepIsStoredAsItsStableKeyNotAnOrdinal() =
        runBlocking {
            settings.update { it.copy(onboardingStep = "folders") }

            assertEquals("folders", settings.settings.first().onboardingStep)
            assertEquals("folders", dataStore.data.first()[PreferencesKeys.onboardingStepKey])
            // The legacy Int key is never written by a 13.1 build.
            assertNull(dataStore.data.first()[PreferencesKeys.onboardingStepLegacyOrdinal])
        }

    @Test
    fun aLegacyOrdinalIsReportedForDiscardingAndRemovedByTheNextWrite() =
        runBlocking {
            dataStore.edit { it[PreferencesKeys.onboardingStepLegacyOrdinal] = 4 }

            assertEquals(ONBOARDING_STEP_LEGACY_ORDINAL, settings.settings.first().onboardingStep)

            settings.update { it.copy(onboardingDone = true) }

            assertNull(dataStore.data.first()[PreferencesKeys.onboardingStepLegacyOrdinal])
            // The marker survives until onboarding restarts and writes a real step key, so an
            // unrelated settings write cannot turn it into a normal resume.
            assertEquals(
                ONBOARDING_STEP_LEGACY_ORDINAL,
                dataStore.data.first()[PreferencesKeys.onboardingStepKey],
            )
        }

    @Test
    fun anUnknownStepKeyIsPassedThroughForTheAppToDiscard() =
        runBlocking {
            dataStore.edit { it[PreferencesKeys.onboardingStepKey] = "not-a-step" }

            assertEquals("not-a-step", settings.settings.first().onboardingStep)
        }

    @Test
    fun indexRunStoreValuesRoundTrip() =
        runBlocking {
            assertNull(runStore.pendingMassRemoval())
            assertEquals(emptyMap<String, String>(), runStore.mediaStoreVersions())
            assertNull(runStore.lastAccessLevel())
            assertEquals(EligibleCounts(), runStore.lastEligibleCounts())
            assertEquals(0, runStore.lastExcludedCount())
            assertEquals(0L, runStore.lastUpdateCompletedMs())

            runStore.setPendingMassRemoval(null)
            assertNull(runStore.pendingMassRemoval())
            assertEquals(0, dataStore.data.first()[PreferencesKeys.pendingMassRemoval])

            val pending =
                io.github.aymanmh.semanticphotosearch.domain
                    .PendingMassRemoval(12, 345L)
            runStore.setPendingMassRemoval(pending)
            assertEquals(pending, runStore.pendingMassRemoval())

            val versions = mapOf("external_primary" to "17", "volume-1" to "3")
            runStore.setMediaStoreVersions(versions)
            assertEquals(versions, runStore.mediaStoreVersions())

            runStore.setLastAccessLevel(PhotoAccess.PARTIAL)
            assertEquals(PhotoAccess.PARTIAL, runStore.lastAccessLevel())
            dataStore.edit { it[PreferencesKeys.lastAccessLevel] = "" }
            assertNull(runStore.lastAccessLevel())

            runStore.setLastEligibleCounts(EligibleCounts(photos = 40, videos = 2))
            assertEquals(EligibleCounts(photos = 40, videos = 2), runStore.lastEligibleCounts())
            assertEquals(42, runStore.lastEligibleCounts().total(indexVideos = true))
            assertEquals(40, runStore.lastEligibleCounts().total(indexVideos = false))

            runStore.setLastExcludedCount(7)
            assertEquals(7, runStore.lastExcludedCount())

            runStore.setLastUpdateCompletedMs(987654L)
            assertEquals(987654L, runStore.lastUpdateCompletedMs())

            assertEquals(false, runStore.bulkIndexInProgress.first())
            runStore.setBulkIndexInProgress(true)
            assertEquals(true, runStore.bulkIndexInProgress.first())

            assertEquals(false, runStore.userPaused.first())
            runStore.setUserPaused(true)
            assertEquals(true, runStore.userPaused.first())
        }

    @Test
    fun uSet4MobileDataAllowedDefaultsToFalseAndRoundTrips() =
        runBlocking {
            assertEquals(false, downloadPrefs.mobileDataAllowed.first())

            downloadPrefs.setMobileDataAllowed(true)
            assertEquals(true, downloadPrefs.mobileDataAllowed.first())
            assertEquals(true, dataStore.data.first()[PreferencesKeys.mobileDataAllowedForDownload])

            downloadPrefs.setMobileDataAllowed(false)
            assertEquals(false, downloadPrefs.mobileDataAllowed.first())
        }

    @Test
    fun uSet5BulkIndexTriggerRoundTripsAndDefaultsToEmpty() =
        runBlocking {
            assertEquals("", runStore.bulkIndexTrigger.first())

            runStore.setBulkIndexInProgress(true, IndexTrigger.FIRST_INDEX)
            assertEquals(true, runStore.bulkIndexInProgress.first())
            assertEquals(IndexTrigger.FIRST_INDEX.name, runStore.bulkIndexTrigger.first())

            runStore.setBulkIndexInProgress(false)
            assertFalse(runStore.bulkIndexInProgress.first())
            assertEquals("", runStore.bulkIndexTrigger.first())
        }
}
