/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.onboarding

import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

enum class OnboardingStep {
    PHOTOS,
    MODEL,
    FOLDERS,
    NOTIFICATIONS,
    START,
}

/**
 * The step the onboarding screen shows after a recreation or a process restart (patch 8.2, item A).
 * It is a function of persisted state, not of ViewModel memory: no permission → PHOTOS, no model →
 * MODEL (this is the "returned mid-download" case), otherwise the farthest step the user had
 * reached, kept in `SavedStateHandle`. A stale saved step never moves backwards past an unmet
 * prerequisite, and a granted permission advances past the photo step.
 */
internal fun deriveOnboardingStep(
    access: PhotoAccess,
    modelStatus: ModelStatus,
    savedStep: OnboardingStep?,
): OnboardingStep =
    when {
        access == PhotoAccess.NONE -> OnboardingStep.PHOTOS
        modelStatus != ModelStatus.READY -> OnboardingStep.MODEL
        savedStep != null && savedStep.ordinal > OnboardingStep.MODEL.ordinal -> savedStep
        else -> OnboardingStep.MODEL
    }

/** Adds [bucketId] to the excluded set, or removes it when it is already there. */
internal fun toggleExcluded(
    excluded: Set<Long>,
    bucketId: Long,
): Set<Long> = if (bucketId in excluded) excluded - bucketId else excluded + bucketId
