/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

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
    constructor() {
        @Volatile
        var inForeground: Boolean = false
            private set

        fun onStart() {
            inForeground = true
        }

        fun onStop() {
            inForeground = false
        }
    }
