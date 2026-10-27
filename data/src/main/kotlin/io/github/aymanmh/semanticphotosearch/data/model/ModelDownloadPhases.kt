/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.os.Process
import android.os.SystemClock
import timber.log.Timber

/**
 * One tag for the model-download timing phases (patch 8.3, item B). Every line carries the same two
 * clocks, so the owner can line up process start, WorkManager init, scheduling, worker start, the
 * `.part` read, the HTTP request, the response headers, the first byte, and the hash.
 */
object ModelDownloadPhases {
    const val TAG = "ModelDownloadPhases"

    fun elapsedSinceProcessStartMs(): Long = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()

    fun log(
        name: String,
        detail: String = "",
    ) {
        Timber.tag(TAG).i(
            "%s sinceProcessStartMs=%d elapsedRealtimeMs=%d %s",
            name,
            elapsedSinceProcessStartMs(),
            SystemClock.elapsedRealtime(),
            detail,
        )
    }
}
