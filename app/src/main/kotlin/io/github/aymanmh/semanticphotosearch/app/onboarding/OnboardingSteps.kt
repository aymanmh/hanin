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
 * The step the onboarding screen shows after a recreation or a process restart (patch 8.3, item A).
 * It is a function of persisted state, not of ViewModel memory:
 *
 * - no permission → PHOTOS;
 * - model not READY → MODEL (the "returned mid-download" case);
 * - a restored in-session step (activity recreation / system process death) wins, clamped by the
 *   prerequisites, so Back still reaches PHOTOS;
 * - otherwise the furthest persisted step. A READY model never lands on MODEL: the persisted step
 *   at or below MODEL becomes FOLDERS.
 */
internal fun deriveOnboardingStep(
    access: PhotoAccess,
    modelStatus: ModelStatus,
    savedStep: OnboardingStep?,
    persistedStep: OnboardingStep?,
): OnboardingStep {
    if (access == PhotoAccess.NONE) return OnboardingStep.PHOTOS
    if (modelStatus != ModelStatus.READY) return OnboardingStep.MODEL
    if (savedStep != null) {
        val clamped = clampOnboardingStep(savedStep, access, modelStatus)
        return if (clamped == OnboardingStep.MODEL) OnboardingStep.FOLDERS else clamped
    }
    val furthest = persistedStep ?: OnboardingStep.MODEL
    return if (furthest.ordinal <= OnboardingStep.MODEL.ordinal) OnboardingStep.FOLDERS else furthest
}

/** The furthest step is persisted; going Back never lowers it (patch 8.3, item A). */
internal fun furthestStep(
    persistedOrdinal: Int,
    step: OnboardingStep,
): Int = maxOf(persistedOrdinal, step.ordinal)

/** Adds [bucketId] to the excluded set, or removes it when it is already there. */
internal fun toggleExcluded(
    excluded: Set<Long>,
    bucketId: Long,
): Set<Long> = if (bucketId in excluded) excluded - bucketId else excluded + bucketId
