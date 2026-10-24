/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import io.github.aymanmh.semanticphotosearch.BuildConfig
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexingAppStartup
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexingNotifications
import io.github.aymanmh.semanticphotosearch.app.logging.FileLogTree
import timber.log.Timber
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class PhotoSearchApp :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var indexingStartup: IndexingAppStartup

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        Timber.plant(FileLogTree(File(filesDir, "logs/app.log")))
        IndexingNotifications.ensureChannels(this)

        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    indexingStartup.onAppStart()
                }
            },
        )
    }
}
