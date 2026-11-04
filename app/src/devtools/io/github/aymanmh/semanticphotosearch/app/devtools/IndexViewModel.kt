/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.app.permissions.isBatteryOptimizationExempt
import io.github.aymanmh.semanticphotosearch.data.index.IndexDiagnostics
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.data.index.IndexingRunner
import io.github.aymanmh.semanticphotosearch.data.index.ServiceStarter
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IndexUiState(
    val access: PhotoAccess = PhotoAccess.NONE,
    val videoAccess: Boolean = false,
    val catalogCount: Int? = null,
    val photoCount: Int? = null,
    val videoCount: Int? = null,
    val indexedCount: Int = 0,
    val skippedCount: Int = 0,
    val pendingCount: Int? = null,
    val progress: IndexProgress? = null,
    val active: Boolean = false,
    val phase: IndexPhase? = null,
    val backend: BackendKind? = null,
    val backendMode: BackendMode = BackendMode.AUTO,
    val indexVideos: Boolean = false,
    val activeTrigger: IndexTrigger? = null,
    val trigger: IndexTrigger = IndexTrigger.FIRST_INDEX,
    val pauseReasons: Set<PauseReason> = emptySet(),
    val userPaused: Boolean = false,
    val usingCpuFallback: Boolean = false,
    val escalationPostponed: Boolean = false,
    val samsungDelayHint: Boolean = false,
    val diagnosticsLines: List<String> = emptyList(),
    val batteryExempt: Boolean = false,
)

sealed interface IndexEffect {
    data class ShareDiagnostics(
        val uri: Uri,
    ) : IndexEffect

    data object NoDiagnostics : IndexEffect
}

@HiltViewModel
class IndexViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val catalog: MediaCatalog,
        private val coordinator: IndexingCoordinator,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val runner: IndexingRunner,
        private val serviceStarter: ServiceStarter,
        private val diagnostics: IndexDiagnostics,
        private val settings: SettingsRepository,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(IndexUiState())
        val state: StateFlow<IndexUiState> = mutableState.asStateFlow()

        private val mutableEffects = Channel<IndexEffect>(Channel.BUFFERED)
        val effects = mutableEffects.receiveAsFlow()

        init {
            viewModelScope.launch {
                coordinator.progress.collect { progress ->
                    mutableState.update { it.copy(progress = progress) }
                    refreshDiagnostics()
                    if (progress?.phase == IndexPhase.DONE || progress?.phase == IndexPhase.ABORTED) {
                        refresh()
                    }
                }
            }
            viewModelScope.launch {
                coordinator.state.collect { coordinatorState ->
                    mutableState.update {
                        it.copy(
                            active = coordinatorState.active,
                            phase = coordinatorState.phase,
                            backend = coordinatorState.backend,
                            activeTrigger = coordinatorState.trigger,
                            usingCpuFallback = coordinatorState.usingCpuFallback,
                            escalationPostponed = coordinatorState.escalationPostponed,
                            samsungDelayHint = coordinatorState.samsungDelayHint,
                        )
                    }
                }
            }
            viewModelScope.launch {
                coordinator.pauseReasons.collect { reasons ->
                    mutableState.update { it.copy(pauseReasons = reasons) }
                }
            }
            viewModelScope.launch {
                coordinator.userPaused.collect { paused ->
                    mutableState.update { it.copy(userPaused = paused) }
                }
            }
            refresh()
        }

        fun refresh() {
            viewModelScope.launch {
                val access = catalog.accessLevel()
                val videoAccess = catalog.videoAccess()
                val media =
                    if (access == PhotoAccess.NONE) {
                        null
                    } else {
                        quietly { catalog.allMedia(includeVideos = videoAccess) }
                    }
                val catalogCount = media?.size
                val photoCount = media?.count { it.kind == MediaKind.PHOTO }
                val videoCount = media?.count { it.kind == MediaKind.VIDEO }
                val indexed = quietly { vectorIndex.count() } ?: 0
                val skipped = quietly { failureLog.skipped().size } ?: 0
                val pending = quietly { runner.pendingCount() }
                val diagnosticsLines = quietly { diagnostics.recentLines(DIAGNOSTICS_LINES) }.orEmpty()
                val batteryExempt = quietly { isBatteryOptimizationExempt(context) } ?: false
                val appSettings = quietly { settings.settings.first() }
                val backendMode = appSettings?.backendMode ?: BackendMode.AUTO
                val indexVideos = appSettings?.indexVideos ?: false
                mutableState.update {
                    it.copy(
                        access = access,
                        videoAccess = videoAccess,
                        catalogCount = catalogCount,
                        photoCount = photoCount,
                        videoCount = videoCount,
                        indexedCount = indexed,
                        skippedCount = skipped,
                        pendingCount = pending,
                        diagnosticsLines = diagnosticsLines,
                        batteryExempt = batteryExempt,
                        backendMode = backendMode,
                        indexVideos = indexVideos,
                    )
                }
            }
        }


        /**
         * Dev-tools shortcut until slice 13 adds SetVideoIndexing and the Settings toggle. Enabling
         * also requests the normal update path, so a switch flipped after the automatic first index
         * does not leave the videos indexed only on the next unrelated run.
         */
        fun setIndexVideos(enabled: Boolean) {
            mutableState.update { it.copy(indexVideos = enabled) }
            viewModelScope.launch {
                val written = quietly { settings.update { it.copy(indexVideos = enabled) } }
                if (enabled && written != null) {
                    coordinator.request(IndexTrigger.APP_OPEN)
                }
            }
        }

        fun setTrigger(trigger: IndexTrigger) {
            mutableState.update { it.copy(trigger = trigger) }
        }

        /**
         * Dev-tools-only shortcut for D-6c: writes the same `AppSettings.backendMode` that slice 9's
         * Advanced screen will write. The coordinator already honours forced GPU/CPU for every run
         * (`runtime-behaviour.md` §1, "Backend modes").
         */
        fun setBackendMode(mode: BackendMode) {
            mutableState.update { it.copy(backendMode = mode) }
            viewModelScope.launch {
                quietly { settings.update { it.copy(backendMode = mode) } }
            }
        }

        fun startService() {
            serviceStarter.start(mutableState.value.trigger)
        }

        fun pause() {
            coordinator.pause()
        }

        fun resume() {
            coordinator.resume()
        }

        fun exportDiagnostics() {
            viewModelScope.launch {
                val file = quietly { diagnostics.exportFile() }
                if (file == null) {
                    mutableEffects.send(IndexEffect.NoDiagnostics)
                    return@launch
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                mutableEffects.send(IndexEffect.ShareDiagnostics(uri))
            }
        }

        private suspend fun <T> quietly(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }

        private suspend fun refreshDiagnostics() {
            val lines = quietly { diagnostics.recentLines(DIAGNOSTICS_LINES) } ?: return
            mutableState.update { it.copy(diagnosticsLines = lines) }
        }

        private companion object {
            const val DIAGNOSTICS_LINES = 20
        }
    }
