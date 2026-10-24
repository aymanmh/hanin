/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.settings.PreferencesKeys
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModelFilesImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val dataStore: DataStore<Preferences>,
    ) : ModelFiles {
        val modelFile: File = File(File(context.filesDir, "models"), ModelArtifact.FILE)

        override fun status(): ModelStatus =
            if (modelFile.isFile && modelFile.length() == ModelArtifact.SIZE_BYTES) {
                ModelStatus.READY
            } else {
                ModelStatus.MISSING
            }

        override suspend fun verify(): Boolean =
            withContext(Dispatchers.IO) {
                if (!modelFile.isFile || modelFile.length() != ModelArtifact.SIZE_BYTES) {
                    return@withContext false
                }
                val hash =
                    try {
                        sha256(modelFile)
                    } catch (_: IOException) {
                        return@withContext false
                    } catch (_: NoSuchAlgorithmException) {
                        return@withContext false
                    }
                val matches = hash.equals(ModelArtifact.SHA256, ignoreCase = true)
                if (matches) storeHash(hash)
                matches
            }

        suspend fun installFromExternal(): ModelInstallResult =
            withContext(Dispatchers.IO) {
                val externalRoot =
                    context.getExternalFilesDir(null) ?: return@withContext ModelInstallResult.SOURCE_MISSING
                val source = File(File(externalRoot, "models"), ModelArtifact.FILE)
                if (!source.isFile) return@withContext ModelInstallResult.SOURCE_MISSING
                if (source.length() != ModelArtifact.SIZE_BYTES) {
                    return@withContext ModelInstallResult.SIZE_MISMATCH
                }

                val destinationDir = modelFile.parentFile ?: return@withContext ModelInstallResult.IO_ERROR
                if (!destinationDir.isDirectory && !destinationDir.mkdirs()) {
                    return@withContext ModelInstallResult.IO_ERROR
                }
                val part = File(destinationDir, "${modelFile.name}.part")

                try {
                    source.inputStream().use { input ->
                        part.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                } catch (_: IOException) {
                    part.delete()
                    return@withContext ModelInstallResult.IO_ERROR
                }

                if (part.length() != ModelArtifact.SIZE_BYTES) {
                    part.delete()
                    return@withContext ModelInstallResult.SIZE_MISMATCH
                }

                val hash =
                    try {
                        sha256(part)
                    } catch (_: IOException) {
                        part.delete()
                        return@withContext ModelInstallResult.IO_ERROR
                    } catch (_: NoSuchAlgorithmException) {
                        part.delete()
                        return@withContext ModelInstallResult.IO_ERROR
                    }
                if (!hash.equals(ModelArtifact.SHA256, ignoreCase = true)) {
                    part.delete()
                    return@withContext ModelInstallResult.HASH_MISMATCH
                }

                try {
                    Files.move(part.toPath(), modelFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (_: IOException) {
                    return@withContext ModelInstallResult.IO_ERROR
                }
                storeHash(hash)
                ModelInstallResult.INSTALLED
            }

        private suspend fun storeHash(hash: String) {
            runCatching {
                dataStore.edit { preferences ->
                    preferences[PreferencesKeys.modelFileSha256] = hash
                }
            }
        }

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
