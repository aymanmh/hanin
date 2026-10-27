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
            deriveOnboardingStep(
                PhotoAccess.NONE,
                ModelStatus.READY,
                savedStep = OnboardingStep.START,
                persistedStep = OnboardingStep.START,
            ),
        )
        assertEquals(
            OnboardingStep.PHOTOS,
            deriveOnboardingStep(PhotoAccess.NONE, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.START),
        )
    }

    @Test
    fun returnedMidDownloadLandsOnTheModelStep() {
        assertEquals(
            OnboardingStep.MODEL,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.MISSING, OnboardingStep.FOLDERS, OnboardingStep.START),
        )
        assertEquals(
            OnboardingStep.MODEL,
            deriveOnboardingStep(PhotoAccess.PARTIAL, ModelStatus.MISSING, null, null),
        )
    }

    @Test
    fun aColdStartWithAReadyModelResumesAtThePersistedStep() {
        // Swipe-away: no saved instance state, but the furthest step was persisted.
        assertEquals(
            OnboardingStep.START,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.START),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(PhotoAccess.PARTIAL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.FOLDERS),
        )
        assertEquals(
            OnboardingStep.NOTIFICATIONS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.NOTIFICATIONS),
        )
    }

    @Test
    fun aReadyModelNeverLandsOnTheModelStep() {
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.MODEL),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = null),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.PHOTOS),
        )
        // A restored "model step" after the download finished also advances.
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = OnboardingStep.MODEL, persistedStep = null),
        )
    }

    @Test
    fun aRecreatedActivityKeepsTheCurrentStepEvenAfterGoingBack() {
        assertEquals(
            OnboardingStep.PHOTOS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = OnboardingStep.PHOTOS,
                persistedStep = OnboardingStep.START,
            ),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = OnboardingStep.FOLDERS,
                persistedStep = OnboardingStep.START,
            ),
        )
    }

    @Test
    fun aRevokedOrMissingPrerequisiteClampsBack() {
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
    fun thePersistedStepOnlyMovesForward() {
        assertEquals(4, furthestStep(persistedOrdinal = 0, step = OnboardingStep.START))
        assertEquals(4, furthestStep(persistedOrdinal = 4, step = OnboardingStep.PHOTOS))
        assertEquals(2, furthestStep(persistedOrdinal = 2, step = OnboardingStep.PHOTOS))
        // Completion and reset write 0, which the next launch reads as "not reached".
        assertEquals(0, furthestStep(persistedOrdinal = 0, step = OnboardingStep.PHOTOS))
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

    @Test
    fun thePersistedStepSurvivesReloadAndIsClearedByACompletionWrite() =
        runBlocking {
            val repository = InMemorySettings()
            repository.update { it.copy(onboardingStep = OnboardingStep.START.ordinal) }
            assertEquals(OnboardingStep.START.ordinal, repository.settings.first().onboardingStep)

            repository.update { it.copy(onboardingDone = true, onboardingStep = 0) }
            assertEquals(0, repository.settings.first().onboardingStep)
        }

    private class InMemorySettings : SettingsRepository {
        private val state = MutableStateFlow(AppSettings())
        override val settings = state

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            state.value = transform(state.value)
        }
    }
}
