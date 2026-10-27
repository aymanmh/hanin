/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.onboarding

import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** A: the visible step is derived from persisted state, not ViewModel memory. */
class OnboardingStepsTest {
    @Test
    fun withoutPermissionTheFlowStartsAtPhotos() {
        assertEquals(
            OnboardingStep.PHOTOS,
            deriveOnboardingStep(PhotoAccess.NONE, ModelStatus.READY, savedStep = OnboardingStep.START),
        )
    }

    @Test
    fun returnedMidDownloadLandsOnTheModelStep() {
        // Model status is persisted in the file, the step was FOLDERS before the download began.
        assertEquals(
            OnboardingStep.MODEL,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.MISSING, savedStep = OnboardingStep.FOLDERS),
        )
        assertEquals(
            OnboardingStep.MODEL,
            deriveOnboardingStep(PhotoAccess.PARTIAL, ModelStatus.MISSING, savedStep = null),
        )
    }

    @Test
    fun aSavedLaterStepIsRestoredWhenItsPrerequisitesHold() {
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, OnboardingStep.FOLDERS),
        )
        assertEquals(
            OnboardingStep.NOTIFICATIONS,
            deriveOnboardingStep(PhotoAccess.PARTIAL, ModelStatus.READY, OnboardingStep.NOTIFICATIONS),
        )
        assertEquals(
            OnboardingStep.START,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, OnboardingStep.START),
        )
    }

    @Test
    fun aStalePhotoStepWithPermissionMovesToModel() {
        assertEquals(
            OnboardingStep.MODEL,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, OnboardingStep.PHOTOS),
        )
        assertEquals(
            OnboardingStep.MODEL,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null),
        )
    }

    @Test
    fun aRevokeMovesBackToPhotosAndAMissingModelBackToModel() {
        assertEquals(
            OnboardingStep.PHOTOS,
            clampOnboardingStep(OnboardingStep.START, PhotoAccess.NONE, ModelStatus.READY),
        )
        assertEquals(
            OnboardingStep.MODEL,
            clampOnboardingStep(OnboardingStep.START, PhotoAccess.FULL, ModelStatus.MISSING),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            clampOnboardingStep(OnboardingStep.FOLDERS, PhotoAccess.FULL, ModelStatus.READY),
        )
    }

    @Test
    fun aToggledFolderSurvivesAReload() =
        runBlocking {
            val repository = InMemorySettings()
            val toggled = toggleExcluded(emptySet(), bucketId = 7L)
            repository.update { it.copy(excludedBucketIds = toggled) }

            assertEquals(setOf(7L), repository.settings.first().excludedBucketIds)
            assertEquals(emptySet<Long>(), toggleExcluded(toggled, bucketId = 7L))
        }

    private class InMemorySettings : SettingsRepository {
        private val state = MutableStateFlow(AppSettings())
        override val settings = state

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            state.value = transform(state.value)
        }
    }
}
