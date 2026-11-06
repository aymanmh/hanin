/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexReconciler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debounced foreground reconcile for MediaStore content changes (13.6 A).
 *
 * It only runs [IndexReconciler]; it never requests an indexing run. New or edited items therefore
 * follow the existing trigger rules (see `runtime-behaviour.md` §1): the next APP_OPEN from an
 * activity resume/app start/permission result, or the periodic worker; a user can also start a run
 * from the existing Index now/retry controls. The observer exists to prune removed rows and keep
 * the stored eligible scope (and therefore pending) fresh while the app stays in the foreground.
 */
@Singleton
class ForegroundCatalogReconciler
    internal constructor(
        private val reconcile: IndexReconciler,
        private val scope: CoroutineScope,
    ) {
        @Inject
        constructor(
            reconcile: IndexReconciler,
        ) : this(
            reconcile = reconcile,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )

        private val runMutex = Mutex()
        private val mutableRevision = MutableStateFlow(0L)

        /** Increments after each reconcile; the Home view refresh reads it (13.6 A). */
        val revision: StateFlow<Long> = mutableRevision.asStateFlow()

        @Volatile
        private var foreground = false

        private var scheduled: Job? = null

        /** Called from the process lifecycle: true on STARTED, false on STOPPED. */
        fun setForeground(value: Boolean) {
            if (foreground == value) return
            foreground = value
            if (!value) cancelScheduled()
        }

        /** A MediaStore content change; schedules one reconcile after the debounce window. */
        fun onCatalogChanged() {
            if (!foreground) return
            cancelScheduled()
            scheduled =
                scope.launch {
                    delay(DEBOUNCE_MS)
                    // From here the pass is running: never cancel it from another notification.
                    scheduled = null
                    runMutex.withLock {
                        try {
                            reconcile()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // A failed catalog read leaves everything untouched; the next change retries.
                            return@withLock
                        }
                        mutableRevision.update { it + 1 }
                    }
                }
        }

        private fun cancelScheduled() {
            scheduled?.cancel()
            scheduled = null
        }

        internal companion object {
            /** One burst of MediaStore notifications settles into one reconcile (13.6 A). */
            const val DEBOUNCE_MS: Long = 1_500L
        }
    }
