/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import android.app.Application
import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import io.github.aymanmh.semanticphotosearch.BuildConfig
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexingAppStartup
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexingNotifications
import io.github.aymanmh.semanticphotosearch.app.indexing.MediaStoreCatalogObserver
import io.github.aymanmh.semanticphotosearch.app.logging.FileLogTree
import io.github.aymanmh.semanticphotosearch.app.ui.VideoThumbnailFetcher
import io.github.aymanmh.semanticphotosearch.data.index.PauseSignalSource
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadPhases
import io.github.aymanmh.semanticphotosearch.data.model.ModelFilesImpl
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class PhotoSearchApp :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var indexingStartup: IndexingAppStartup

    @Inject
    lateinit var pauseSignals: PauseSignalSource

    @Inject
    lateinit var engine: ModelEngine

    @Inject
    lateinit var modelFiles: ModelFilesImpl

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var appForeground: AppForegroundState

    @Inject
    lateinit var mediaStoreCatalogObserver: MediaStoreCatalogObserver

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    /** Slice 12: the one custom fetcher, for video thumbnails; photos stay on Coil's defaults. */
    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader
            .Builder(context)
            .components { add(VideoThumbnailFetcher.Factory(context)) }
            .build()

    override fun onCreate() {
        super.onCreate()

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        Timber.plant(FileLogTree(File(filesDir, "logs/app.log")))
        ModelDownloadPhases.log("process_start")
        IndexingNotifications.ensureChannels(this)
        // Item I: an import cannot survive the process, so a leftover part is stale.
        modelFiles.deleteStaleImportPart(importRunning = false)
        pauseSignals.start()
        ProcessLifecycleOwner.get().lifecycle.addObserver(mediaStoreCatalogObserver)

        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    appForeground.onStart()
                    indexingStartup.onAppStart()
                    registerUiEngineUser()
                }

                override fun onStop(owner: LifecycleOwner) {
                    appForeground.onStop()
                    engine.release(Engine.UI)
                }
            },
        )
    }

    /**
     * Registers the UI as an engine user while the app is in the foreground (`spec.md` §5.2): the
     * engine loads on app open and is released in [onStop] above. The preload is skipped when the
     * model file is not READY, and the preferred backend follows the Advanced backend mode
     * (GPU → GPU, CPU/AUTO → CPU). A failed load is not fatal here; search and indexing report it.
     */
    private fun registerUiEngineUser() {
        scope.launch {
            try {
                if (modelFiles.status() != ModelStatus.READY) return@launch
                val mode = settings.settings.first().backendMode
                val preferred =
                    when (mode) {
                        BackendMode.GPU -> BackendKind.GPU
                        BackendMode.CPU, BackendMode.AUTO -> BackendKind.CPU
                    }
                // E: the load path logs the backend it asked for; a failure is logged below.
                Timber.i("UI model preload: mode=%s backend=%s", mode, preferred)
                engine.use(Engine.UI, preferred) { }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Timber.w(t, "Could not preload the model engine")
            }
        }
    }
}
