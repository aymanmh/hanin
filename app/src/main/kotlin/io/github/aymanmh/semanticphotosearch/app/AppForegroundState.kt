/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import io.github.aymanmh.semanticphotosearch.data.index.ForegroundState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the app has a started activity. Failure notifications are suppressed while it does: the
 * banner already shows the same failure (`runtime-behaviour.md` §6.3, patch 8.1). Fed by the
 * `ProcessLifecycleOwner` observer in [PhotoSearchApp], one source for the service, the workers and
 * the in-process app-open run.
 */
@Singleton
class AppForegroundState
    @Inject
    constructor() : ForegroundState {
        private val mutableForeground = MutableStateFlow(false)
        override val foreground: StateFlow<Boolean> = mutableForeground

        @Volatile
        var inForeground: Boolean = false
            private set

        fun onStart() {
            inForeground = true
            mutableForeground.value = true
        }

        fun onStop() {
            inForeground = false
            mutableForeground.value = false
            homeVisible = false
        }

        @Volatile
        private var homeVisible: Boolean = false

        /** The Home/Results surface is resumed and its indexing banner is on screen. */
        fun setHomeVisible(value: Boolean) {
            homeVisible = value
        }

        /**
         * True when the failure is already visible in the UI: the app is in the foreground and the
         * screen that shows the indexing banner owns the window. On Settings or the Viewer the
         * banner is not on screen, so the failure notification is posted instead (patch 8.2, item I).
         */
        fun failureVisibleInUi(): Boolean = inForeground && homeVisible
    }
