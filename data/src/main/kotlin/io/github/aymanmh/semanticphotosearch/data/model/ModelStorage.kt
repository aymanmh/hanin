/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.content.Context
import android.os.storage.StorageManager
import java.io.File
import java.io.IOException

/** Allocatable space on the volume that will hold the model (`runtime-behaviour.md` §5.2). */
internal object ModelStorage {
    fun freeBytes(
        context: Context,
        directory: File,
    ): Long {
        val storageManager = context.getSystemService(StorageManager::class.java)
        if (storageManager != null) {
            try {
                return storageManager.getAllocatableBytes(storageManager.getUuidForPath(directory))
            } catch (_: IOException) {
                // Fall back to the file system's own view below.
            } catch (_: IllegalArgumentException) {
                // A path outside the storage service's volumes; fall back below.
            } catch (_: SecurityException) {
                // Same fallback.
            }
        }
        return directory.usableSpace
    }
}
