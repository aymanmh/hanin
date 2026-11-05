/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.NoSuchAlgorithmException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies a user-picked model file into `.part` and applies the same size and SHA-256 check as a
 * download (`runtime-behaviour.md` §5.3). Only the pinned file is accepted.
 */
@Singleton
class ModelImporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val modelFiles: ModelFilesImpl,
    ) {
        suspend fun import(
            uri: Uri,
            onProgress: (copiedBytes: Long) -> Unit = {},
        ): ModelImportResult =
            withContext(Dispatchers.IO) {
                val directory = modelFiles.modelFile.parentFile ?: return@withContext ModelImportResult.IO_ERROR
                if (!directory.isDirectory && !directory.mkdirs()) {
                    return@withContext ModelImportResult.IO_ERROR
                }
                val space = ModelDownloadPolicy.spaceDecision(ModelStorage.freeBytes(context, directory))
                if (space is SpaceDecision.Insufficient) {
                    return@withContext ModelImportResult.NO_SPACE
                }

                val part = modelFiles.importPartFile
                // Start clean: a stale import left by a killed process must be overwritten, and it
                // is never the download's `.part`, so it cannot be resumed as a download.
                part.delete()
                onProgress(0L)
                try {
                    val input =
                        context.contentResolver.openInputStream(uri)
                            ?: return@withContext ModelImportResult.IO_ERROR
                    input.use { source ->
                        part.outputStream().use { destination ->
                            val buffer = ByteArray(COPY_BUFFER_BYTES)
                            var copied = 0L
                            while (true) {
                                val read = source.read(buffer)
                                if (read < 0) break
                                destination.write(buffer, 0, read)
                                copied += read
                                onProgress(copied)
                            }
                        }
                    }
                } catch (_: IOException) {
                    part.delete()
                    return@withContext ModelImportResult.IO_ERROR
                } catch (_: SecurityException) {
                    part.delete()
                    return@withContext ModelImportResult.IO_ERROR
                }

                if (part.length() != ModelArtifact.SIZE_BYTES) {
                    part.delete()
                    return@withContext ModelImportResult.SIZE_MISMATCH
                }

                val hash =
                    try {
                        sha256Of(part)
                    } catch (_: IOException) {
                        part.delete()
                        return@withContext ModelImportResult.IO_ERROR
                    } catch (_: NoSuchAlgorithmException) {
                        part.delete()
                        return@withContext ModelImportResult.IO_ERROR
                    }
                if (!hash.equals(ModelArtifact.SHA256, ignoreCase = true)) {
                    part.delete()
                    return@withContext ModelImportResult.HASH_MISMATCH
                }

                if (!modelFiles.installVerifiedImport(hash)) {
                    part.delete()
                    return@withContext ModelImportResult.IO_ERROR
                }
                ModelImportResult.INSTALLED
            }

        private companion object {
            const val COPY_BUFFER_BYTES = 64 * 1024
        }
    }
