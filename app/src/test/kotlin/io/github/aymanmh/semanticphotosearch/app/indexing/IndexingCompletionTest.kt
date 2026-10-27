/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import io.github.aymanmh.semanticphotosearch.data.index.AppOpenDecision
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexingCompletionTest {
    @Test
    fun firstIndexDoneRequestsTheCompletionNotification() {
        assertTrue(shouldNotifyCompletion(IndexTrigger.FIRST_INDEX, IndexPhase.DONE))
    }

    @Test
    fun otherTriggersAndPhasesDoNotRequestIt() {
        assertFalse(shouldNotifyCompletion(IndexTrigger.APP_OPEN, IndexPhase.DONE))
        assertFalse(shouldNotifyCompletion(IndexTrigger.FIRST_INDEX, IndexPhase.ABORTED))
        assertFalse(shouldNotifyCompletion(IndexTrigger.FIRST_INDEX, IndexPhase.PAUSED))
    }

    @Test
    fun modelMissingAndPermissionLostAbortsNeedTheFailureNotification() {
        assertTrue(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.MODEL_MISSING, appInForeground = false))
        assertTrue(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.NO_PERMISSION, appInForeground = false))
    }

    @Test
    fun otherAbortsAndPhasesDoNotRequestIt() {
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.ENGINE_FAILED, appInForeground = false))
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.INDEX_MISMATCH, appInForeground = false))
        assertFalse(shouldNotifyFailure(IndexPhase.DONE, AbortReason.MODEL_MISSING, appInForeground = false))
        assertFalse(shouldNotifyFailure(IndexPhase.INDEXING, null, appInForeground = false))
    }

    @Test
    fun noFailureNotificationWhileTheBannerIsVisible() {
        // The app is in the foreground: the banner shows the same failure, so nothing is posted.
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.MODEL_MISSING, appInForeground = true))
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.NO_PERMISSION, appInForeground = true))
    }

    @Test
    fun aCompletedDownloadStartsThePendingFirstIndex() {
        assertEquals(
            IndexTrigger.FIRST_INDEX,
            modelReadyTrigger(
                onboardingDone = true,
                modelReady = true,
                decision = AppOpenDecision.ResumeService(IndexTrigger.FIRST_INDEX),
            ),
        )
        assertEquals(
            IndexTrigger.REINDEX,
            modelReadyTrigger(
                onboardingDone = true,
                modelReady = true,
                decision = AppOpenDecision.ResumeService(IndexTrigger.REINDEX),
            ),
        )
    }

    @Test
    fun aCompletedDownloadStartsNothingWithoutAPendingRun() {
        assertNull(modelReadyTrigger(true, true, AppOpenDecision.RequestAppOpen))
        assertNull(modelReadyTrigger(true, true, AppOpenDecision.RunActive))
        assertNull(modelReadyTrigger(true, true, AppOpenDecision.Stopped))
        assertNull(
            modelReadyTrigger(
                onboardingDone = false,
                modelReady = true,
                decision = AppOpenDecision.ResumeService(IndexTrigger.FIRST_INDEX),
            ),
        )
        assertNull(
            modelReadyTrigger(
                onboardingDone = true,
                modelReady = false,
                decision = AppOpenDecision.ResumeService(IndexTrigger.FIRST_INDEX),
            ),
        )
    }
}
