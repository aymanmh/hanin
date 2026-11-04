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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
            OnboardingStep.VIDEOS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.MODEL),
        )
        assertEquals(
            OnboardingStep.VIDEOS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = null),
        )
        assertEquals(
            OnboardingStep.VIDEOS,
            deriveOnboardingStep(PhotoAccess.FULL, ModelStatus.READY, savedStep = null, persistedStep = OnboardingStep.PHOTOS),
        )
        // A restored "model step" after the download finished also advances.
        assertEquals(
            OnboardingStep.VIDEOS,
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
        assertEquals(5, furthestStep(persistedOrdinal = 0, step = OnboardingStep.START))
        assertEquals(5, furthestStep(persistedOrdinal = 5, step = OnboardingStep.PHOTOS))
        assertEquals(3, furthestStep(persistedOrdinal = 3, step = OnboardingStep.PHOTOS))
        // Completion and reset write 0, which the next launch reads as "not reached".
        assertEquals(0, furthestStep(persistedOrdinal = 0, step = OnboardingStep.PHOTOS))
    }

    @Test
    fun uOnb7TheVideoStepSitsBetweenModelAndFoldersAndRestoresThere() {
        assertEquals(
            listOf(
                OnboardingStep.PHOTOS,
                OnboardingStep.MODEL,
                OnboardingStep.VIDEOS,
                OnboardingStep.FOLDERS,
                OnboardingStep.NOTIFICATIONS,
                OnboardingStep.START,
            ),
            OnboardingStep.entries,
        )
        // A persisted step at or below MODEL with a READY model restores to VIDEOS.
        assertEquals(
            OnboardingStep.VIDEOS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = null,
                persistedStep = OnboardingStep.MODEL,
                hasVideos = true,
            ),
        )
        assertEquals(
            OnboardingStep.VIDEOS,
            nextOnboardingStep(OnboardingStep.MODEL, hasVideos = true),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            nextOnboardingStep(OnboardingStep.VIDEOS, hasVideos = true),
        )
    }

    @Test
    fun uOnb8ZeroVideosSkipsTheVideoStepForwardsAndBackwards() {
        assertEquals(OnboardingStep.FOLDERS, nextOnboardingStep(OnboardingStep.MODEL, hasVideos = false))
        assertEquals(OnboardingStep.MODEL, previousOnboardingStep(OnboardingStep.FOLDERS, hasVideos = false))
        assertEquals(OnboardingStep.FOLDERS, nextOnboardingStep(OnboardingStep.VIDEOS, hasVideos = false))
        assertEquals(OnboardingStep.MODEL, previousOnboardingStep(OnboardingStep.VIDEOS, hasVideos = false))
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = OnboardingStep.VIDEOS,
                persistedStep = OnboardingStep.VIDEOS,
                hasVideos = false,
            ),
        )
        assertEquals(
            OnboardingStep.FOLDERS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = null,
                persistedStep = OnboardingStep.MODEL,
                hasVideos = false,
            ),
        )
        // The choice cannot turn video indexing on when there are no videos.
        assertFalse(chosenVideoIndexing(includeVideos = true, hasVideos = false))
    }

    @Test
    fun uOnb9TheChoiceIsWrittenOnTapAndTheStepSurvivesAProcessDeath() {
        // A process death before the tap restores to VIDEOS.
        assertEquals(
            OnboardingStep.VIDEOS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = null,
                persistedStep = OnboardingStep.VIDEOS,
                hasVideos = true,
            ),
        )
        assertEquals(
            OnboardingStep.VIDEOS,
            deriveOnboardingStep(
                PhotoAccess.FULL,
                ModelStatus.READY,
                savedStep = OnboardingStep.VIDEOS,
                persistedStep = null,
                hasVideos = true,
            ),
        )
        assertTrue(chosenVideoIndexing(includeVideos = true, hasVideos = true))

        runBlocking {
            val repository = InMemorySettings()
            repository.update { it.copy(indexVideos = chosenVideoIndexing(includeVideos = true, hasVideos = true)) }
            assertTrue(repository.settings.first().indexVideos)
        }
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
