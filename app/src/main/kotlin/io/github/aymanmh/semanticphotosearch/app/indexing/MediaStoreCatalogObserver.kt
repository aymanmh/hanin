/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.index.ForegroundCatalogReconciler
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-lifecycle MediaStore observer (13.6 A). It is registered only while the process is
 * STARTED, so a split-screen app still sees deletions made by another app without an activity
 * resume. Images are always observed; videos only while `indexVideos` is on and video access
 * exists. The callback is debounced by [ForegroundCatalogReconciler].
 */
@Singleton
class MediaStoreCatalogObserver
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val reconciler: ForegroundCatalogReconciler,
    ) : DefaultLifecycleObserver {
        private val handler = Handler(Looper.getMainLooper())
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private val observer =
            object : ContentObserver(handler) {
                override fun onChange(
                    selfChange: Boolean,
                    uri: Uri?,
                ) {
                    reconciler.onCatalogChanged()
                }
            }

        private var started = false
        private var registeredVideos = false
        private var settingsJob: Job? = null

        override fun onStart(owner: LifecycleOwner) {
            if (started) return
            started = true
            reconciler.setForeground(true)
            register(includeVideos = false)
            settingsJob =
                scope.launch {
                    settings.settings
                        .map { it.indexVideos }
                        .distinctUntilChanged()
                        .collect { indexVideos ->
                            if (!started) return@collect
                            // Watch exactly the kinds in the current index scope; reconcile itself
                            // decides whether video access currently exposes any rows.
                            if (indexVideos != registeredVideos) register(includeVideos = indexVideos)
                        }
                }
        }

        override fun onStop(owner: LifecycleOwner) {
            if (!started) return
            started = false
            settingsJob?.cancel()
            settingsJob = null
            unregister()
            reconciler.setForeground(false)
        }

        private fun register(includeVideos: Boolean) {
            if (!started) return
            unregister()
            val resolver = context.contentResolver
            resolver.registerContentObserver(imagesUri(), true, observer)
            if (includeVideos) resolver.registerContentObserver(videosUri(), true, observer)
            registeredVideos = includeVideos
        }

        private fun unregister() {
            // Unregistering drops every URI registered for this observer; safe when nothing is.
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
            registeredVideos = false
        }

        private fun imagesUri(): Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        private fun videosUri(): Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    }
