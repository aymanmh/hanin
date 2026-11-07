/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.SystemClock
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.aymanmh.hanin.data.model.HashDecision
import io.github.aymanmh.hanin.data.model.ModelDownloadNotifications
import io.github.aymanmh.hanin.data.model.ModelDownloadPhases
import io.github.aymanmh.hanin.data.model.ModelDownloadPolicy
import io.github.aymanmh.hanin.data.model.ModelDownloadWork
import io.github.aymanmh.hanin.data.model.ModelFilesImpl
import io.github.aymanmh.hanin.data.model.ModelStorage
import io.github.aymanmh.hanin.data.model.ResponseDecision
import io.github.aymanmh.hanin.data.model.SpaceDecision
import io.github.aymanmh.hanin.data.model.sha256Of
import io.github.aymanmh.hanin.domain.ModelStatus
import io.github.aymanmh.hanin.embedding.litert.ModelArtifact
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.NoSuchAlgorithmException
import kotlin.math.ceil

/**
 * Downloads the pinned model with resume support (`runtime-behaviour.md` §5.2). The network
 * decisions live in [ModelDownloadPolicy] so they can be tested without a server.
 */
@HiltWorker
class ModelDownloadWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val modelFiles: ModelFilesImpl,
    ) : CoroutineWorker(appContext, params) {
        private val client =
            OkHttpClient
                .Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

        override suspend fun doWork(): Result =
            withContext(Dispatchers.IO) {
                // 8.3 item B: one tag, two clocks, every phase from here to the first byte.
                ModelDownloadPhases.log("worker_start")
                // Settings "Replace model" asks for a fresh download even when a READY model is
                // installed; the verified .part is moved over the existing file atomically.
                val replace = inputData.getBoolean(ModelDownloadWork.KEY_REPLACE, false)
                if (!replace && modelFiles.status() == ModelStatus.READY) {
                    return@withContext Result.success()
                }

                val directory =
                    modelFiles.modelFile.parentFile
                        ?: return@withContext failure(ModelDownloadWork.Error.IO)
                if (!directory.isDirectory && !directory.mkdirs()) {
                    return@withContext failure(ModelDownloadWork.Error.IO)
                }

                ModelDownloadNotifications.ensureChannel(applicationContext)
                ModelDownloadPhases.log("foreground_set_start")
                setForeground(foregroundInfo(0))
                ModelDownloadPhases.log("foreground_set_done")

                ModelDownloadPhases.log("space_check_start")
                val space =
                    ModelDownloadPolicy.spaceDecision(
                        ModelStorage.freeBytes(applicationContext, directory),
                    )
                ModelDownloadPhases.log("space_check_done")
                if (space is SpaceDecision.Insufficient) {
                    val missingMb = ceil(space.shortfallBytes / MEGABYTE.toDouble()).toInt()
                    return@withContext failure(ModelDownloadWork.Error.SPACE, missingMb)
                }

                var sizeRestarts = 0
                var hashRetries = 0
                while (true) {
                    when (val attempt = attempt(sizeRestartAlreadyTried = sizeRestarts > 0)) {
                        Attempt.INSTALLED -> {
                            return@withContext Result.success()
                        }

                        Attempt.NETWORK_RETRY -> {
                            ModelDownloadPhases.log("retry_scheduled", "result=retry")
                            return@withContext Result.retry()
                        }

                        Attempt.IO_ERROR -> {
                            return@withContext failure(ModelDownloadWork.Error.IO)
                        }

                        Attempt.HASH_MISMATCH -> {
                            modelFiles.partFile.delete()
                            if (ModelDownloadPolicy.hashDecision(false, hashRetries > 0) == HashDecision.Fail) {
                                return@withContext failure(ModelDownloadWork.Error.HASH)
                            }
                            hashRetries++
                        }

                        Attempt.SIZE_RESTART -> {
                            modelFiles.partFile.delete()
                            if (sizeRestarts >= 1) {
                                return@withContext failure(ModelDownloadWork.Error.SIZE)
                            }
                            sizeRestarts++
                        }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                Result.failure(workDataOf(ModelDownloadWork.KEY_ERROR to ModelDownloadWork.Error.IO.name))
            }

        private suspend fun attempt(sizeRestartAlreadyTried: Boolean): Attempt {
            val part = modelFiles.partFile
            val partBytes = if (part.isFile) part.length() else 0L
            // B: the `.part` is only measured here; nothing hashes or scans it before the Range
            // request. Hashing happens once, in finish(), after the size matches.
            ModelDownloadPhases.log("part_length_read", "partBytes=$partBytes")
            val request = ModelDownloadPolicy.requestFor(partBytes)
            val httpRequest =
                Request
                    .Builder()
                    .url(ModelArtifact.URL)
                    .header("Accept-Encoding", "identity")
                    .apply {
                        ModelDownloadPolicy.rangeHeader(request)?.let { header("Range", it) }
                    }.build()

            ModelDownloadPhases.log(
                "request_sent",
                "range=${ModelDownloadPolicy.rangeHeader(request) ?: "none"}",
            )
            val response =
                try {
                    client.newCall(httpRequest).execute()
                } catch (_: IOException) {
                    ModelDownloadPhases.log("request_failed", "reason=io")
                    return Attempt.NETWORK_RETRY
                }
            ModelDownloadPhases.log("response_headers", "code=${response.code}")

            response.use {
                val total = responseTotal(it)
                return when (
                    val decision =
                        ModelDownloadPolicy.responseDecision(
                            request = request,
                            responseCode = it.code,
                            totalBytes = total,
                            restartAlreadyTried = sizeRestartAlreadyTried,
                        )
                ) {
                    is ResponseDecision.Append -> copyBody(it, part, decision.offset)
                    ResponseDecision.RestartFromZero -> copyBody(it, part, 0L)
                    ResponseDecision.RestartDownloadOnce -> Attempt.SIZE_RESTART
                    ResponseDecision.NetworkRetry -> Attempt.NETWORK_RETRY
                    ResponseDecision.Fail -> Attempt.IO_ERROR
                }
            }
        }

        private suspend fun copyBody(
            response: Response,
            part: File,
            offset: Long,
        ): Attempt {
            val body = response.body
            try {
                FileOutputStream(part, offset > 0).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var written = offset
                        var lastProgress = offset
                        var lastNotificationMs = 0L
                        var firstByteLogged = false
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            if (!firstByteLogged) {
                                firstByteLogged = true
                                ModelDownloadPhases.log("first_byte_written", "written=${written + read}")
                            }
                            written += read
                            if (written - lastProgress >= PROGRESS_STEP_BYTES) {
                                lastProgress = written
                                setProgress(
                                    workDataOf(
                                        ModelDownloadWork.KEY_BYTES to written,
                                        ModelDownloadWork.KEY_TOTAL to ModelArtifact.SIZE_BYTES,
                                    ),
                                )
                            }
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastNotificationMs >= NOTIFICATION_INTERVAL_MS) {
                                lastNotificationMs = now
                                setForeground(foregroundInfo(written))
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                return Attempt.NETWORK_RETRY
            }
            return finish(part)
        }

        private suspend fun finish(part: File): Attempt {
            val length = part.length()
            if (length > ModelArtifact.SIZE_BYTES) return Attempt.SIZE_RESTART
            if (length != ModelArtifact.SIZE_BYTES) return Attempt.NETWORK_RETRY
            ModelDownloadPhases.log("hash_start", "bytes=$length")
            val hash =
                try {
                    sha256Of(part)
                } catch (_: IOException) {
                    return Attempt.IO_ERROR
                } catch (_: NoSuchAlgorithmException) {
                    return Attempt.IO_ERROR
                }
            ModelDownloadPhases.log("hash_done")
            if (!hash.equals(ModelArtifact.SHA256, ignoreCase = true)) {
                return Attempt.HASH_MISMATCH
            }
            setProgress(
                workDataOf(
                    ModelDownloadWork.KEY_BYTES to ModelArtifact.SIZE_BYTES,
                    ModelDownloadWork.KEY_TOTAL to ModelArtifact.SIZE_BYTES,
                ),
            )
            return if (modelFiles.installVerifiedPart(hash)) {
                Attempt.INSTALLED
            } else {
                Attempt.IO_ERROR
            }
        }

        private fun responseTotal(response: Response): Long? =
            when (response.code) {
                HTTP_PARTIAL_CONTENT -> {
                    response
                        .header("Content-Range")
                        ?.substringAfterLast('/')
                        ?.trim()
                        ?.toLongOrNull()
                }

                else -> {
                    response.header("Content-Length")?.trim()?.toLongOrNull()
                }
            }

        private fun foregroundInfo(bytes: Long): ForegroundInfo =
            ForegroundInfo(
                ModelDownloadNotifications.id(),
                ModelDownloadNotifications.progress(applicationContext, bytes),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )

        private fun failure(
            error: ModelDownloadWork.Error,
            missingMb: Int? = null,
        ): Result {
            val data =
                if (missingMb == null) {
                    workDataOf(ModelDownloadWork.KEY_ERROR to error.name)
                } else {
                    workDataOf(
                        ModelDownloadWork.KEY_ERROR to error.name,
                        ModelDownloadWork.KEY_MISSING_MB to missingMb,
                    )
                }
            return Result.failure(data)
        }

        private enum class Attempt {
            INSTALLED,
            NETWORK_RETRY,
            IO_ERROR,
            HASH_MISMATCH,
            SIZE_RESTART,
        }

        private companion object {
            const val HTTP_PARTIAL_CONTENT = 206
            const val MEGABYTE = 1024L * 1024L
            const val PROGRESS_STEP_BYTES = 4L * 1024L * 1024L
            const val NOTIFICATION_INTERVAL_MS = 2_000L
        }
    }
