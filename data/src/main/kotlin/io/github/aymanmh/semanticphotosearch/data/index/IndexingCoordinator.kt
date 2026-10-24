/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.RunIndexing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Slice-4 coordinator: one run at a time in an app-wide scope.
 *
 * It does not implement [io.github.aymanmh.semanticphotosearch.domain.IndexingControl] yet; slice 5
 * adds the trigger rules, the service and the workers.
 */
@Singleton
class IndexingCoordinator
    @Inject
    constructor(
        private val runIndexing: RunIndexing,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val mutex = Mutex()
        private val mutableProgress = MutableStateFlow<IndexProgress?>(null)
        val progress: StateFlow<IndexProgress?> = mutableProgress.asStateFlow()

        /** Starts a run unless one is already active. Never tied to a ViewModel or screen. */
        fun start(
            trigger: IndexTrigger,
            backend: BackendKind,
        ) {
            scope.launch {
                if (!mutex.tryLock()) return@launch
                try {
                    runIndexing.run(trigger, backend).collect { progress ->
                        mutableProgress.value = progress
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    mutableProgress.value = null
                } finally {
                    mutex.unlock()
                }
            }
        }
    }
