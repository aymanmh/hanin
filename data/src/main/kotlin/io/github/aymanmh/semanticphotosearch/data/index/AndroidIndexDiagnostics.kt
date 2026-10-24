/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import android.content.Context
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes one per-minute line during a run (spec §7): per-stage medians, ms/photo, thermal status
 * and `getThermalHeadroom(10)`, plus a line per pause/resume transition. No names, paths or photo
 * content. The same lines go to Timber (the app's rotating file log) and to a small dedicated file
 * the dev tools can show and export. The first line after a process restart carries `restart=true`.
 */
@Singleton
class AndroidIndexDiagnostics
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val clock: Clock,
        private val stageStats: IndexStageStats,
    ) : IndexDiagnostics {
        private val lock = Any()
        private val lines = ArrayDeque<String>()
        private val pauseLog = PauseTransitionLog()
        private var firstLineWritten = false

        private val logFile: File
            get() = File(context.filesDir, "logs/indexing-diagnostics.log")

        override suspend fun record(progress: IndexProgress) {
            val powerManager = context.getSystemService(PowerManager::class.java)
            val thermalStatus = powerManager?.currentThermalStatus ?: -1
            val headroom =
                try {
                    powerManager?.getThermalHeadroom(HEADROOM_SECONDS) ?: Float.NaN
                } catch (_: RuntimeException) {
                    Float.NaN
                }
            val stages = stageStats.snapshotAndReset()
            writeLine { restart ->
                IndexDiagnosticsFormat.minuteLine(
                    progress = progress,
                    stages = stages,
                    thermalStatus = thermalStatus,
                    thermalHeadroom = headroom,
                    nowMs = clock.nowMs(),
                    restart = restart,
                )
            }
        }

        override suspend fun recordPause(
            reasons: Set<PauseReason>,
            done: Int,
            total: Int,
        ) {
            if (!pauseLog.changed(reasons)) return
            writeLine { restart ->
                IndexDiagnosticsFormat.pauseLine(
                    reasons = reasons,
                    done = done,
                    total = total,
                    nowMs = clock.nowMs(),
                    restart = restart,
                )
            }
        }

        override suspend fun recentLines(limit: Int): List<String> =
            withContext(Dispatchers.IO) {
                synchronized(lock) {
                    val source =
                        if (lines.isEmpty() && logFile.isFile) {
                            logFile.readLines()
                        } else {
                            lines
                        }
                    source.takeLast(limit.coerceAtLeast(1))
                }
            }

        override suspend fun exportFile(): File? =
            withContext(Dispatchers.IO) {
                synchronized(lock) {
                    if (!logFile.isFile && lines.isEmpty()) return@synchronized null
                    val directory = File(context.cacheDir, "exports")
                    if (!directory.isDirectory && !directory.mkdirs()) return@synchronized null
                    val target = File(directory, "indexing-diagnostics.log")
                    if (logFile.isFile) {
                        logFile.copyTo(target, overwrite = true)
                    } else {
                        target.writeText(lines.joinToString(separator = "\n", postfix = "\n"))
                    }
                    target
                }
            }

        private suspend fun writeLine(build: (restart: Boolean) -> String) {
            val line =
                synchronized(lock) {
                    val restart = !firstLineWritten
                    firstLineWritten = true
                    build(restart)
                }
            withContext(Dispatchers.IO) {
                Timber.i("index-diag %s", line)
                synchronized(lock) {
                    lines.addLast(line)
                    while (lines.size > MAX_LINES) lines.removeFirst()
                    val file = logFile
                    file.parentFile?.mkdirs()
                    file.appendText(line + "\n")
                }
            }
        }

        private companion object {
            const val MAX_LINES = 200
            const val HEADROOM_SECONDS = 10
        }
    }
