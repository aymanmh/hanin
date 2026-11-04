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
    VIDEOS,
    FOLDERS,
    NOTIFICATIONS,
    START,
}

/**
 * The step the onboarding screen shows after a recreation or a process restart (patch 8.3, item A;
 * rev. 4.0). It is a function of persisted state, not of ViewModel memory:
 *
 * - no permission → PHOTOS;
 * - model not READY → MODEL (the "returned mid-download" case);
 * - a restored in-session step (activity recreation / system process death) wins, clamped by the
 *   prerequisites, so Back still reaches PHOTOS;
 * - otherwise the furthest persisted step. A READY model never lands on MODEL: the persisted step
 *   at or below MODEL becomes VIDEOS, or FOLDERS when the catalog has no videos.
 */
internal fun deriveOnboardingStep(
    access: PhotoAccess,
    modelStatus: ModelStatus,
    savedStep: OnboardingStep?,
    persistedStep: OnboardingStep?,
    hasVideos: Boolean = true,
): OnboardingStep {
    if (access == PhotoAccess.NONE) return OnboardingStep.PHOTOS
    if (modelStatus != ModelStatus.READY) return OnboardingStep.MODEL
    if (savedStep != null) {
        val clamped = clampOnboardingStep(savedStep, access, modelStatus)
        return if (clamped == OnboardingStep.MODEL) stepAfterModel(hasVideos) else skipVideos(clamped, hasVideos)
    }
    val furthest = persistedStep ?: OnboardingStep.MODEL
    return if (furthest.ordinal <= OnboardingStep.MODEL.ordinal) {
        stepAfterModel(hasVideos)
    } else {
        skipVideos(furthest, hasVideos)
    }
}

/** The step after MODEL: VIDEOS, or FOLDERS when there are no videos to offer. */
internal fun stepAfterModel(hasVideos: Boolean): OnboardingStep = if (hasVideos) OnboardingStep.VIDEOS else OnboardingStep.FOLDERS

/** The step the Continue button goes to (U-ONB 7–8). */
internal fun nextOnboardingStep(
    step: OnboardingStep,
    hasVideos: Boolean,
): OnboardingStep =
    when (step) {
        OnboardingStep.PHOTOS -> OnboardingStep.MODEL
        OnboardingStep.MODEL -> stepAfterModel(hasVideos)
        OnboardingStep.VIDEOS -> OnboardingStep.FOLDERS
        OnboardingStep.FOLDERS -> OnboardingStep.NOTIFICATIONS
        OnboardingStep.NOTIFICATIONS -> OnboardingStep.START
        OnboardingStep.START -> OnboardingStep.START
    }

/** The step Back goes to; VIDEOS is skipped backwards when the catalog has no videos. */
internal fun previousOnboardingStep(
    step: OnboardingStep,
    hasVideos: Boolean,
): OnboardingStep =
    when (step) {
        OnboardingStep.PHOTOS -> OnboardingStep.PHOTOS
        OnboardingStep.MODEL -> OnboardingStep.PHOTOS
        OnboardingStep.VIDEOS -> OnboardingStep.MODEL
        OnboardingStep.FOLDERS -> if (hasVideos) OnboardingStep.VIDEOS else OnboardingStep.MODEL
        OnboardingStep.NOTIFICATIONS -> OnboardingStep.FOLDERS
        OnboardingStep.START -> OnboardingStep.NOTIFICATIONS
    }

/** A visible step never sits on VIDEOS when there are no videos (U-ONB 8). */
internal fun skipVideos(
    step: OnboardingStep,
    hasVideos: Boolean,
): OnboardingStep = if (!hasVideos && step == OnboardingStep.VIDEOS) OnboardingStep.FOLDERS else step

/** The value written on the VIDEOS step: including videos only matters when there are any. */
internal fun chosenVideoIndexing(
    includeVideos: Boolean,
    hasVideos: Boolean,
): Boolean = includeVideos && hasVideos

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
