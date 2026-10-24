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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes one per-minute line during a run (spec §7): median ms/photo, thermal status and
 * `getThermalHeadroom(10)`. No names, paths or photo content. The same lines go to Timber (the
 * app's rotating file log) and to a small dedicated file the dev tools can show and export.
 */
@Singleton
class AndroidIndexDiagnostics
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val clock: Clock,
    ) : IndexDiagnostics {
        private val lock = Any()
        private val lines = ArrayDeque<String>()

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
            val line =
                buildString {
                    append("t=").append(clock.nowMs())
                    append(" phase=").append(progress.phase.name)
                    append(" backend=").append(progress.backend?.name ?: "-")
                    append(" done=").append(progress.done).append('/').append(progress.total)
                    append(" skipped=").append(progress.skipped)
                    append(" msPerPhoto=").append(
                        progress.msPerPhoto?.let { String.format(Locale.US, "%.1f", it) } ?: "-",
                    )
                    append(" thermal=").append(thermalStatus)
                    append(" headroom=").append(
                        if (headroom.isNaN()) "-" else String.format(Locale.US, "%.2f", headroom),
                    )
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

        private companion object {
            const val MAX_LINES = 200
            const val HEADROOM_SECONDS = 10
        }
    }
