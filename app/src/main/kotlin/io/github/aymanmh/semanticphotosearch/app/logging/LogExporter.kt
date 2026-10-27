/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.logging

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Zips `filesDir/logs/` for sharing from About (`spec.md` §4.8). The log tree never writes photo
 * names, paths or queries (§7), so the archive needs no scrubbing. Only the file names inside the
 * logs directory become zip entry names.
 */
@Singleton
class LogExporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Returns a shareable content URI, or null when there is nothing to export. */
        suspend fun export(): Uri? =
            withContext(Dispatchers.IO) {
                val directory = File(context.filesDir, LOGS_DIRECTORY)
                val logs =
                    directory
                        .listFiles()
                        ?.filter { it.isFile }
                        ?.sortedBy { it.name }
                        .orEmpty()
                if (logs.isEmpty()) return@withContext null

                val exports = File(context.cacheDir, EXPORTS_DIRECTORY).apply { mkdirs() }
                val archive = File(exports, ARCHIVE_NAME)
                archive.delete()
                try {
                    ZipOutputStream(BufferedOutputStream(archive.outputStream())).use { output ->
                        for (log in logs) {
                            output.putNextEntry(ZipEntry(log.name))
                            log.inputStream().use { input -> input.copyTo(output) }
                            output.closeEntry()
                        }
                    }
                } catch (_: IOException) {
                    archive.delete()
                    return@withContext null
                }

                try {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archive)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }

        private companion object {
            const val LOGS_DIRECTORY = "logs"
            const val EXPORTS_DIRECTORY = "exports"
            const val ARCHIVE_NAME = "semantic-photo-search-logs.zip"
        }
    }
