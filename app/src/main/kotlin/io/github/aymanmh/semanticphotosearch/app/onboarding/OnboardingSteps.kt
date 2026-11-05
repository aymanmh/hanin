/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.onboarding

import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.ONBOARDING_STEP_LEGACY_ORDINAL
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

enum class OnboardingStep {
    PHOTOS,
    MODEL,
    VIDEOS,
    FOLDERS,
    NOTIFICATIONS,
    START,
    ;

    /**
     * The persisted key of this step (patch 13.1). An explicit key per step, not `Enum.name`, so
     * renaming or reordering a step never changes what DataStore already holds.
     */
    val key: String
        get() =
            when (this) {
                PHOTOS -> "photos"
                MODEL -> "model"
                VIDEOS -> "videos"
                FOLDERS -> "folders"
                NOTIFICATIONS -> "notifications"
                START -> "start"
            }
}

/** The step for a persisted stable key, or null when the key is unknown. */
internal fun onboardingStepForKey(key: String): OnboardingStep? = OnboardingStep.entries.firstOrNull { it.key == key }

/** What a persisted (or saved-state) onboarding value decodes to (patch 13.1). */
internal sealed interface PersistedOnboardingStep {
    /** Nothing was persisted; derive from the prerequisites. */
    data object Absent : PersistedOnboardingStep

    data class Known(
        val step: OnboardingStep,
    ) : PersistedOnboardingStep

    /** A legacy ordinal or an unknown key: discard it and restart at the first step. */
    data object Invalid : PersistedOnboardingStep
}

/** Decodes the DataStore value: a stable key, the legacy-ordinal marker, or an unknown key. */
internal fun decodeOnboardingStep(raw: String?): PersistedOnboardingStep {
    if (raw == null) return PersistedOnboardingStep.Absent
    if (raw == ONBOARDING_STEP_LEGACY_ORDINAL) return PersistedOnboardingStep.Invalid
    return onboardingStepForKey(raw)
        ?.let(PersistedOnboardingStep::Known)
        ?: PersistedOnboardingStep.Invalid
}

/**
 * Decodes the in-session `SavedStateHandle` value. A String is a stable key; an Int is a legacy
 * ordinal from a process saved before patch 13.1 and restarts the flow.
 */
internal fun decodeSavedOnboardingStep(value: Any?): PersistedOnboardingStep =
    when (value) {
        null -> PersistedOnboardingStep.Absent
        is String -> decodeOnboardingStep(value)
        is Int -> PersistedOnboardingStep.Invalid
        else -> PersistedOnboardingStep.Invalid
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
    restart: Boolean = false,
): OnboardingStep {
    // A legacy ordinal or an unknown key is discarded: the flow restarts at the first step
    // (patch 13.1). There are no public installs, so no value is migrated.
    if (restart) return OnboardingStep.PHOTOS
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

/**
 * The furthest step is persisted as its stable key; going Back never lowers it (patch 8.3, item A).
 * An unknown persisted key is ignored and replaced by [step]'s key.
 */
internal fun furthestStep(
    persistedKey: String?,
    step: OnboardingStep,
): String {
    val persisted = persistedKey?.let(::onboardingStepForKey)
    return if (persisted != null && persisted.ordinal > step.ordinal) persistedKey else step.key
}

/** Adds [bucketId] to the excluded set, or removes it when it is already there. */
internal fun toggleExcluded(
    excluded: Set<Long>,
    bucketId: Long,
): Set<Long> = if (bucketId in excluded) excluded - bucketId else excluded + bucketId
