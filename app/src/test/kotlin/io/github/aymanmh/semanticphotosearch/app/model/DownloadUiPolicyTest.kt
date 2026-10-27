/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.model

import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** F/G: the download button action and the "waiting" label (patch 8.2). */
class DownloadUiPolicyTest {
    @Test
    fun aPausedDownloadWithBytesOffersResume() {
        assertEquals(DownloadAction.RESUME, downloadAction(WorkInfo.State.CANCELLED, partBytes = 100))
        // WorkInfo may already be pruned after a long pause; the part on disk still means Resume.
        assertEquals(DownloadAction.RESUME, downloadAction(state = null, partBytes = 100))
    }

    @Test
    fun noPartMeansDownloadAndFinishedStatesHaveNoAction() {
        assertEquals(DownloadAction.DOWNLOAD, downloadAction(WorkInfo.State.CANCELLED, partBytes = 0))
        assertEquals(DownloadAction.DOWNLOAD, downloadAction(state = null, partBytes = 0))
        assertEquals(DownloadAction.NONE, downloadAction(WorkInfo.State.SUCCEEDED, partBytes = 0))
    }

    @Test
    fun runningWaitingAndFailedMapToPauseAndRetry() {
        assertEquals(DownloadAction.PAUSE, downloadAction(WorkInfo.State.RUNNING, 0))
        assertEquals(DownloadAction.PAUSE, downloadAction(WorkInfo.State.ENQUEUED, 0))
        assertEquals(DownloadAction.PAUSE, downloadAction(WorkInfo.State.BLOCKED, 0))
        assertEquals(DownloadAction.RETRY, downloadAction(WorkInfo.State.FAILED, 0))
    }

    @Test
    fun enqueuedWithTheConstraintMetIsResumingNotWaitingForWifi() {
        assertEquals(
            DownloadWaiting.RESUMING,
            downloadWaiting(
                state = WorkInfo.State.ENQUEUED,
                mobileDataAllowed = false,
                unmeteredConnected = true,
                anyConnected = true,
            ),
        )
        assertEquals(
            DownloadWaiting.RESUMING,
            downloadWaiting(
                state = WorkInfo.State.ENQUEUED,
                mobileDataAllowed = true,
                unmeteredConnected = false,
                anyConnected = true,
            ),
        )
    }

    @Test
    fun enqueuedWithoutTheConstraintIsWaiting() {
        assertEquals(
            DownloadWaiting.WAITING_FOR_WIFI,
            downloadWaiting(
                state = WorkInfo.State.ENQUEUED,
                mobileDataAllowed = false,
                unmeteredConnected = false,
                anyConnected = true,
            ),
        )
        assertEquals(
            DownloadWaiting.WAITING_FOR_NETWORK,
            downloadWaiting(
                state = WorkInfo.State.ENQUEUED,
                mobileDataAllowed = false,
                unmeteredConnected = false,
                anyConnected = false,
            ),
        )
    }

    @Test
    fun aRunningOrFinishedDownloadHasNoWaitingLabel() {
        assertNull(downloadWaiting(WorkInfo.State.RUNNING, false, true, true))
        assertNull(downloadWaiting(WorkInfo.State.SUCCEEDED, false, true, true))
        assertNull(downloadWaiting(null, false, true, true))
    }
}
