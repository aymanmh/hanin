/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.model

import androidx.work.WorkInfo

/** The label/action the model-download button shows for a work state (patch 8.2, item G). */
enum class DownloadAction {
    DOWNLOAD,
    RESUME,
    PAUSE,
    RETRY,
    NONE,
}

/**
 * The primary action for a download, derived from the work state and the `.part` size. A paused
 * download is `CANCELLED` (or absent after pruning); with bytes on disk it offers Resume, because
 * the next attempt continues from the `.part` with a `Range` request.
 */
internal fun downloadAction(
    state: WorkInfo.State?,
    partBytes: Long,
): DownloadAction =
    when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> {
            DownloadAction.PAUSE
        }

        WorkInfo.State.FAILED -> {
            DownloadAction.RETRY
        }

        WorkInfo.State.SUCCEEDED -> {
            DownloadAction.NONE
        }

        WorkInfo.State.CANCELLED, null -> {
            if (partBytes > 0) DownloadAction.RESUME else DownloadAction.DOWNLOAD
        }
    }

/** Why an `ENQUEUED` download has not started (patch 8.2, item F). */
enum class DownloadWaiting {
    WAITING_FOR_WIFI,
    WAITING_FOR_NETWORK,
    RESUMING,
}

/**
 * `ENQUEUED` is not the same as "waiting for Wi-Fi": right after a process kill WorkManager has not
 * started the worker yet, and with an allowed mobile-data preference the constraint may already be
 * satisfied. Only call it waiting when the network really does not satisfy the constraint.
 */
internal fun downloadWaiting(
    state: WorkInfo.State?,
    mobileDataAllowed: Boolean,
    unmeteredConnected: Boolean,
    anyConnected: Boolean,
): DownloadWaiting? {
    if (state != WorkInfo.State.ENQUEUED && state != WorkInfo.State.BLOCKED) return null
    return when {
        !anyConnected -> DownloadWaiting.WAITING_FOR_NETWORK
        mobileDataAllowed || unmeteredConnected -> DownloadWaiting.RESUMING
        else -> DownloadWaiting.WAITING_FOR_WIFI
    }
}
