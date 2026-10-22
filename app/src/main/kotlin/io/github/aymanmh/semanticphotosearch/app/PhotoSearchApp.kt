/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.aymanmh.semanticphotosearch.BuildConfig
import io.github.aymanmh.semanticphotosearch.app.logging.FileLogTree
import timber.log.Timber
import java.io.File

@HiltAndroidApp
class PhotoSearchApp : Application() {
    override fun onCreate() {
        super.onCreate()

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        Timber.plant(FileLogTree(File(filesDir, "logs/app.log")))
    }
}
