/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import androidx.work.WorkInfo
import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact

/**
 * The network decisions of `ModelDownloadWorker`, extracted so U-DL can be tested without a
 * server (`runtime-behaviour.md` §5.2). Nothing here performs I/O.
 */
internal object ModelDownloadPolicy {
    /** Free space required on top of the model itself (`runtime-behaviour.md` §5.2). */
    const val SPACE_MARGIN_BYTES: Long = 200L * 1024 * 1024

    fun spaceDecision(freeBytes: Long): SpaceDecision {
        val required = ModelArtifact.SIZE_BYTES + SPACE_MARGIN_BYTES
        return if (freeBytes >= required) {
            SpaceDecision.Proceed
        } else {
            SpaceDecision.Insufficient(required - freeBytes)
        }
    }

    fun requestFor(partBytes: Long): PartRequest = if (partBytes > 0) PartRequest.RangeFrom(partBytes) else PartRequest.NoRange

    fun rangeHeader(request: PartRequest): String? =
        when (request) {
            PartRequest.NoRange -> null
            is PartRequest.RangeFrom -> "bytes=${request.offset}-"
        }

    /**
     * How to handle the response to [request]. [totalBytes] is the total size the server reports
     * (Content-Length for `200`, the total in Content-Range for `206`), or null when unknown.
     * [restartAlreadyTried] is true after the one automatic restart allowed for a bad response.
     */
    fun responseDecision(
        request: PartRequest,
        responseCode: Int,
        totalBytes: Long?,
        restartAlreadyTried: Boolean,
    ): ResponseDecision =
        when {
            responseCode == HTTP_RANGE_NOT_SATISFIABLE -> {
                restartOrFail(restartAlreadyTried)
            }

            responseCode == HTTP_OK -> {
                if (totalBytes != null && totalBytes != ModelArtifact.SIZE_BYTES) {
                    restartOrFail(restartAlreadyTried)
                } else {
                    ResponseDecision.RestartFromZero
                }
            }

            responseCode == HTTP_PARTIAL_CONTENT -> {
                if (totalBytes != null && totalBytes != ModelArtifact.SIZE_BYTES) {
                    restartOrFail(restartAlreadyTried)
                } else {
                    val offset = (request as? PartRequest.RangeFrom)?.offset ?: 0L
                    ResponseDecision.Append(offset)
                }
            }

            responseCode in 500..599 -> {
                ResponseDecision.NetworkRetry
            }

            else -> {
                ResponseDecision.Fail
            }
        }

    /**
     * Whether a change of `mobileDataAllowed` should re-enqueue the download with the new network
     * constraint (`runtime-behaviour.md` §5.2). Only a download that is still waiting for its
     * constraint is restarted:
     * - `RUNNING` is left alone; `REPLACE` would cancel a healthy download, and one-time unique
     *   work has no `UPDATE` policy (`ExistingWorkPolicy`).
     * - `CANCELLED` is the user's pause and must stay paused.
     * - `FAILED`, `SUCCEEDED` and no work at all wait for the explicit Download/Retry action.
     */
    fun shouldReenqueueOnPreferenceChange(state: WorkInfo.State?): Boolean = state == WorkInfo.State.ENQUEUED

    fun hashDecision(
        matches: Boolean,
        retryAlreadyTried: Boolean,
    ): HashDecision =
        when {
            matches -> HashDecision.Install
            retryAlreadyTried -> HashDecision.Fail
            else -> HashDecision.RetryOnce
        }

    private fun restartOrFail(restartAlreadyTried: Boolean): ResponseDecision =
        if (restartAlreadyTried) ResponseDecision.Fail else ResponseDecision.RestartDownloadOnce

    private const val HTTP_OK = 200
    private const val HTTP_PARTIAL_CONTENT = 206
    private const val HTTP_RANGE_NOT_SATISFIABLE = 416
}

internal sealed interface SpaceDecision {
    data object Proceed : SpaceDecision

    data class Insufficient(
        val shortfallBytes: Long,
    ) : SpaceDecision
}

internal sealed interface PartRequest {
    data object NoRange : PartRequest

    data class RangeFrom(
        val offset: Long,
    ) : PartRequest
}

internal sealed interface ResponseDecision {
    /** Continue the response body into the `.part` file at [offset]. */
    data class Append(
        val offset: Long,
    ) : ResponseDecision

    /** The server ignored the range (or answered a fresh request); truncate and start at zero. */
    data object RestartFromZero : ResponseDecision

    /** Delete the `.part` file and request it again once, then fail. */
    data object RestartDownloadOnce : ResponseDecision

    /** A transient problem; keep `.part` and return `Result.retry()`. */
    data object NetworkRetry : ResponseDecision

    data object Fail : ResponseDecision
}

internal sealed interface HashDecision {
    data object Install : HashDecision

    /** Delete `.part` and download the whole file once more. */
    data object RetryOnce : HashDecision

    data object Fail : HashDecision
}
