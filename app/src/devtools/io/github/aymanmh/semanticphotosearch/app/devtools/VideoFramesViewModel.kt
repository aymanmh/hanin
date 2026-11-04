/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.domain.FrameHash
import io.github.aymanmh.semanticphotosearch.domain.FrameSampler
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.VideoFrameSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.ceil

enum class VideoFramesError {
    NO_VIDEO_ACCESS,
    CATALOG_FAILED,
    NO_VIDEOS,
    WRITE_FAILED,
}

data class VideoFramesUiState(
    val running: Boolean = false,
    val videosTotal: Int = 0,
    val videosDone: Int = 0,
    val videosFailed: Int = 0,
    val framesTotal: Int = 0,
    val framesDone: Int = 0,
    val medianMs: Double? = null,
    val p95Ms: Double? = null,
    val outputDir: String? = null,
    val error: VideoFramesError? = null,
)

/** D-20: dump extracted frames and timings for up to 20 videos. Benchmark and debug builds only. */
@HiltViewModel
class VideoFramesViewModel
    @Inject
    constructor(
        private val catalog: MediaCatalog,
        private val frames: VideoFrameSource,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(VideoFramesUiState())
        val state: StateFlow<VideoFramesUiState> = mutableState.asStateFlow()

        fun start() {
            if (mutableState.value.running) return
            viewModelScope.launch {
                mutableState.value = VideoFramesUiState(running = true)
                if (!catalog.videoAccess()) {
                    fail(VideoFramesError.NO_VIDEO_ACCESS)
                    return@launch
                }
                val media =
                    withContext(Dispatchers.IO) {
                        attempt { catalog.allMedia(includeVideos = true) }
                    }
                if (media == null) {
                    fail(VideoFramesError.CATALOG_FAILED)
                    return@launch
                }
                val videos =
                    media
                        .filter { it.kind == MediaKind.VIDEO }
                        .sortedByDescending { it.dateTakenMs }
                        .take(MAX_VIDEOS)
                if (videos.isEmpty()) {
                    fail(VideoFramesError.NO_VIDEOS)
                    return@launch
                }

                val outputDir =
                    withContext(Dispatchers.IO) {
                        File(
                            context.getExternalFilesDir(null) ?: context.filesDir,
                            "video-frames/" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()),
                        ).also { it.mkdirs() }
                    }
                if (!withContext(Dispatchers.IO) { outputDir.isDirectory }) {
                    fail(VideoFramesError.WRITE_FAILED)
                    return@launch
                }

                mutableState.update {
                    it.copy(
                        videosTotal = videos.size,
                        framesTotal = videos.sumOf { video -> FrameSampler.times(video.durationMs).size },
                        outputDir = outputDir.absolutePath,
                    )
                }

                val power = context.getSystemService(PowerManager::class.java)
                val wakeLock =
                    power
                        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sps:video-frames")
                        ?.apply { acquire(WAKE_LOCK_TIMEOUT_MS) }
                try {
                    run(videos, outputDir)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    fail(VideoFramesError.WRITE_FAILED)
                } finally {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
            }
        }

        private suspend fun run(
            videos: List<MediaItem>,
            outputDir: File,
        ) {
            val frameDir = withContext(Dispatchers.IO) { File(outputDir, "frames").apply { mkdirs() } }
            val timings = mutableListOf<Double>()
            val csv = StringBuilder(CSV_HEADER).append('\n')

            for (video in videos) {
                val reader =
                    withContext(Dispatchers.IO) {
                        attempt { frames.open(video.id) }
                    }
                if (reader == null) {
                    mutableState.update { it.copy(videosFailed = it.videosFailed + 1) }
                    continue
                }
                try {
                    var lastKept: Long? = null
                    for ((index, timeMs) in FrameSampler.times(video.durationMs).withIndex()) {
                        var extractMs = 0.0
                        val frame =
                            withContext(Dispatchers.IO) {
                                val start = SystemClock.elapsedRealtimeNanos()
                                val extracted = attempt { reader.frameAt(timeMs) }
                                extractMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                                extracted
                            } ?: continue
                        timings += extractMs
                        val hash = FrameHash.dHash(frame.luma)
                        val distance = lastKept?.let { FrameHash.distance(hash, it) }
                        val dropped = distance != null && distance <= FrameHash.DEDUPE_MAX_DISTANCE
                        if (!dropped) lastKept = hash
                        val frameFile = File(frameDir, "${video.id.value}-$index.jpg")
                        withContext(Dispatchers.IO) { frameFile.writeBytes(frame.image.bytes) }
                        csv
                            .append(video.id.value)
                            .append(',')
                            .append(index)
                            .append(',')
                            .append(timeMs)
                            .append(',')
                            .append(String.format(Locale.US, "%.1f", extractMs))
                            .append(',')
                            .append(java.lang.Long.toHexString(hash))
                            .append(',')
                            .append(distance?.toString().orEmpty())
                            .append(',')
                            .append(dropped)
                            .append('\n')
                        mutableState.update { it.copy(framesDone = it.framesDone + 1) }
                    }
                } finally {
                    withContext(Dispatchers.IO) { runCatching { reader.close() } }
                }
                mutableState.update { it.copy(videosDone = it.videosDone + 1) }
            }

            val sorted = timings.sorted()
            val median = medianOf(sorted)
            val p95 = percentileOf(sorted, 0.95)
            withContext(Dispatchers.IO) {
                File(outputDir, "frames.csv").writeText(csv.toString())
                File(outputDir, "summary.txt").writeText(
                    "videos=${mutableState.value.videosDone} " +
                        "failed=${mutableState.value.videosFailed} " +
                        "frames=${timings.size} " +
                        "median_ms=" + String.format(Locale.US, "%.1f", median) + " " +
                        "p95_ms=" + String.format(Locale.US, "%.1f", p95) + "\n",
                )
            }
            mutableState.update {
                it.copy(running = false, medianMs = median, p95Ms = p95)
            }
        }

        private fun fail(error: VideoFramesError) {
            mutableState.update { it.copy(running = false, error = error) }
        }

        private suspend fun <T> attempt(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }

        private fun medianOf(sorted: List<Double>): Double {
            if (sorted.isEmpty()) return 0.0
            val middle = sorted.size / 2
            return if (sorted.size % 2 == 0) {
                (sorted[middle - 1] + sorted[middle]) / 2.0
            } else {
                sorted[middle]
            }
        }

        private fun percentileOf(
            sorted: List<Double>,
            fraction: Double,
        ): Double {
            if (sorted.isEmpty()) return 0.0
            val index = ceil((sorted.size - 1) * fraction).toInt().coerceIn(0, sorted.lastIndex)
            return sorted[index]
        }

        private companion object {
            const val MAX_VIDEOS = 20
            const val WAKE_LOCK_TIMEOUT_MS = 30 * 60 * 1_000L
            const val CSV_HEADER =
                "media_id,frame_index,requested_time_ms,extract_ms,hash,distance_to_last_kept,default_drop"
        }
    }
