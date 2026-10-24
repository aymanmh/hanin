/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import android.content.Context
import android.content.ContextWrapper
import java.io.File

/**
 * The smallest Context that Room's in-memory builder needs. No Robolectric or mocking library:
 * this is a handwritten test Context and only implements the paths Room touches on the JVM.
 */
internal class TestContext(
    private val root: File,
) : ContextWrapper(null) {
    override fun getApplicationContext(): Context = this

    override fun getPackageName(): String = "io.github.aymanmh.semanticphotosearch.test"

    override fun getDatabasePath(name: String): File = File(root, name)

    override fun getFilesDir(): File = root

    override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }

    override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }

    override fun getDir(
        name: String,
        mode: Int,
    ): File = File(root, name).apply { mkdirs() }
}
