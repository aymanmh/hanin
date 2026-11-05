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
        assertTrue(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.MODEL_MISSING, failureVisibleInUi = false))
        assertTrue(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.NO_PERMISSION, failureVisibleInUi = false))
    }

    @Test
    fun otherAbortsAndPhasesDoNotRequestIt() {
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.ENGINE_FAILED, failureVisibleInUi = false))
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.INDEX_MISMATCH, failureVisibleInUi = false))
        assertFalse(shouldNotifyFailure(IndexPhase.DONE, AbortReason.MODEL_MISSING, failureVisibleInUi = false))
        assertFalse(shouldNotifyFailure(IndexPhase.INDEXING, null, failureVisibleInUi = false))
    }

    @Test
    fun noFailureNotificationWhileTheBannerIsVisible() {
        // The app is in the foreground: the banner shows the same failure, so nothing is posted.
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.MODEL_MISSING, failureVisibleInUi = true))
        assertFalse(shouldNotifyFailure(IndexPhase.ABORTED, AbortReason.NO_PERMISSION, failureVisibleInUi = true))
    }

    @Test
    fun theCompletionMessageUsesTheSearchableTotalAndReportsUpToDate() {
        // H: a run that indexed nothing on an already-built index is not "0 photos".
        assertEquals(
            CompletionSummary.UpToDate(searchable = 100),
            completionSummary(searchable = 100, newPhotos = 0),
        )
        assertEquals(
            CompletionSummary.NewPhotos(searchable = 100),
            completionSummary(searchable = 100, newPhotos = 1),
        )
    }

    @Test
    fun uNotif3TheCompletionCopyFollowsTheVideoSetting() {
        // 13.4 B: the notification must not say "X photos" while video indexing is on.
        assertEquals(CompletionCopy.PHOTOS, completionCopy(indexVideos = false))
        assertEquals(CompletionCopy.PHOTOS_AND_VIDEOS, completionCopy(indexVideos = true))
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
