/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.work.WorkInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.app.search.foldersOf
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadScheduler
import io.github.aymanmh.semanticphotosearch.data.model.ModelFilesImpl
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportController
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadPhase
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadState
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.ChangeModel
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.ModelVerificationException
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.RecheckAccess
import io.github.aymanmh.semanticphotosearch.domain.SearchHistory
import io.github.aymanmh.semanticphotosearch.domain.SetVideoIndexing
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import io.github.aymanmh.semanticphotosearch.domain.VideoIndexEstimate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val access: PhotoAccess = PhotoAccess.NONE,
    val selectedPhotoCount: Int = 0,
    val folders: List<Folder> = emptyList(),
    val modelStatus: ModelStatus = ModelStatus.MISSING,
    val modelSizeBytes: Long = 0,
    val databaseSizeBytes: Long = 0,
    val recentSearches: List<String> = emptyList(),
    val downloading: Boolean = false,
    val busy: Boolean = false,
    val importResult: ModelImportResult? = null,
    /** The one process-wide model load state (13.5 E). */
    val modelLoad: ModelLoadState = ModelLoadState(),
    /** Indexed video items. */
    val videoCount: Int = 0,
    /** Stored video frames; shown with the video index in "Storage used". */
    val frameCount: Int = 0,
    /** Eligible videos (catalog minus excluded folders); the toggle's estimate uses them. */
    val eligibleVideoCount: Int = 0,
    val eligibleVideoDurationMs: Long = 0,
    val videoEstimate: Eta.Range? = null,
)

sealed interface SettingsEffect {
    data object ModelVerificationFailed : SettingsEffect

    data object ChangeFailed : SettingsEffect

    data object IndexCleared : SettingsEffect

    data object ModelDeleted : SettingsEffect

    data object SkippedCleared : SettingsEffect

    data class ImportFinished(
        val result: ModelImportResult,
    ) : SettingsEffect

    data class VideoIndexUpdated(
        val enabled: Boolean,
    ) : SettingsEffect
}

/** Everything the Settings, Advanced and About-adjacent screens need (`spec.md` §4.7). */
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val catalog: MediaCatalog,
        private val modelFiles: ModelFilesImpl,
        private val modelEngine: ModelEngine,
        private val downloads: ModelDownloadScheduler,
        private val modelImport: ModelImportController,
        private val failureLog: FailureLog,
        private val searchHistory: SearchHistory,
        private val indexing: IndexingControl,
        private val changeModel: ChangeModel,
        private val recheckAccess: RecheckAccess,
        private val vectorIndex: VectorIndex,
        private val videoIndexing: SetVideoIndexing,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mutableState = MutableStateFlow(SettingsUiState())
        val state: StateFlow<SettingsUiState> = mutableState.asStateFlow()

        private val effectChannel = Channel<SettingsEffect>(Channel.BUFFERED)
        val effects: Flow<SettingsEffect> = effectChannel.receiveAsFlow()

        init {
            observeModelImport()
            observeSettings()
            observeHistory()
            observeDownloads()
            refresh()
        }

        fun refresh() {
            scope.launch {
                val access = catalog.accessLevel()
                val appSettings = quietly { settings.settings.first() } ?: mutableState.value.settings
                // Videos are read even while indexing them is off: the "on" dialog needs their
                // count and estimate before the setting flips. Rows and counts only show them when
                // indexVideos is on.
                val media =
                    if (access == PhotoAccess.NONE) {
                        emptyList()
                    } else {
                        quietly { catalog.allMedia(includeVideos = catalog.videoAccess()) }.orEmpty()
                    }
                val selected =
                    if (access == PhotoAccess.PARTIAL) {
                        media.count { it.kind == MediaKind.PHOTO || appSettings.indexVideos }
                    } else {
                        0
                    }
                val folders = if (access == PhotoAccess.NONE) emptyList() else foldersOf(media)
                val eligibleVideos =
                    media.filter {
                        it.kind == MediaKind.VIDEO && it.bucketId !in appSettings.excludedBucketIds
                    }
                val sizes = withContext(Dispatchers.IO) { storageSizes() }
                val indexedVideos = quietly { vectorIndex.videoCount() } ?: 0
                val frames = quietly { vectorIndex.frameCount() } ?: 0
                mutableState.update {
                    it.copy(
                        access = access,
                        selectedPhotoCount = selected,
                        folders = folders,
                        modelStatus = modelFiles.status(),
                        modelSizeBytes = sizes.first,
                        databaseSizeBytes = sizes.second,
                        videoCount = indexedVideos,
                        frameCount = frames,
                        eligibleVideoCount = eligibleVideos.size,
                        eligibleVideoDurationMs = eligibleVideos.sumOf { video -> video.durationMs },
                        videoEstimate =
                            if (eligibleVideos.isEmpty()) null else VideoIndexEstimate.range(eligibleVideos),
                    )
                }
            }
        }

        /**
         * The "Search videos" toggle. On goes through [SetVideoIndexing]'s normal start path; off
         * deletes the video index with indexing stopped, after the caller's confirmation.
         */
        fun setVideoIndexing(enabled: Boolean) {
            if (mutableState.value.busy) return
            scope.launch {
                mutableState.update { it.copy(busy = true) }
                try {
                    videoIndexing(enabled)
                    effectChannel.send(SettingsEffect.VideoIndexUpdated(enabled))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    effectChannel.send(SettingsEffect.ChangeFailed)
                } finally {
                    mutableState.update { it.copy(busy = false) }
                    refresh()
                }
            }
        }

        fun onPhotoAccessResult() {
            scope.launch {
                recheckAccess()
                refresh()
            }
        }

        fun setHistoryEnabled(enabled: Boolean) {
            scope.launch { quietly { settings.update { it.copy(historyEnabled = enabled) } } }
        }

        fun setShowMatchScores(enabled: Boolean) {
            scope.launch { quietly { settings.update { it.copy(showMatchScores = enabled) } } }
        }

        fun clearHistory() {
            scope.launch { quietly { searchHistory.clear() } }
        }

        fun toggleExcludedFolder(bucketId: Long) {
            val current = mutableState.value.settings.excludedBucketIds
            val next = if (bucketId in current) current - bucketId else current + bucketId
            scope.launch {
                quietly { settings.update { it.copy(excludedBucketIds = next) } }
                indexing.request(IndexTrigger.APP_OPEN)
            }
        }

        fun setChargingOnly(enabled: Boolean) {
            // The coordinator reads this setting at every run start and also while a run waits,
            // so no WorkManager re-enqueue is needed (slice 9.2).
            scope.launch { quietly { settings.update { it.copy(updatesOnlyWhileCharging = enabled) } } }
        }

        fun setBackendMode(mode: BackendMode) {
            scope.launch { quietly { settings.update { it.copy(backendMode = mode) } } }
        }

        fun setQuality(tokens: Int) {
            if (mutableState.value.busy) return
            if (mutableState.value.settings.visionTokens == tokens) return
            runChange(tokens)
        }

        fun clearIndex() {
            if (mutableState.value.busy) return
            val tokens = mutableState.value.settings.visionTokens
            runChange(tokens, effect = SettingsEffect.IndexCleared)
        }

        fun deleteModel() {
            if (mutableState.value.busy) return
            scope.launch {
                mutableState.update { it.copy(busy = true) }
                try {
                    downloads.cancel()
                    // Stop a run before the engine and the file go away; the index is untouched.
                    indexing.withIndexingStopped {
                        modelEngine.unload()
                        modelFiles.deleteModel()
                    }
                    effectChannel.send(SettingsEffect.ModelDeleted)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    effectChannel.send(SettingsEffect.ChangeFailed)
                } finally {
                    mutableState.update { it.copy(busy = false) }
                    refresh()
                }
            }
        }

        fun downloadModel(replace: Boolean = false) {
            // "Replace model" never wipes the index: download and import accept only the pinned
            // size + SHA-256, so the file (and the quantization tag in the index key) cannot
            // change. If a future build pins a different digest, the INDEX_MISMATCH guard makes
            // the user rebuild through ChangeModel instead of silently keeping old embeddings.
            scope.launch {
                try {
                    downloads.enqueue(replace = replace)
                } catch (_: Exception) {
                    effectChannel.send(SettingsEffect.ChangeFailed)
                }
            }
        }

        fun importModel(uri: Uri) {
            scope.launch {
                mutableState.update { it.copy(busy = true) }
                try {
                    val load = modelImport.import(uri)
                    // A second tap while a load runs is a no-op: no result, no error, no effect.
                    val result = load.result ?: return@launch
                    mutableState.update { it.copy(importResult = result) }
                    effectChannel.send(SettingsEffect.ImportFinished(result))
                } finally {
                    mutableState.update { it.copy(busy = false) }
                    refresh()
                }
            }
        }

        fun clearImportResult() {
            modelImport.reset()
            mutableState.update { it.copy(importResult = null) }
        }

        private fun observeModelImport() {
            scope.launch {
                modelImport.state.collect { load ->
                    mutableState.update {
                        it.copy(
                            modelLoad = load,
                            importResult =
                                when (load.phase) {
                                    ModelLoadPhase.READY, ModelLoadPhase.FAILED -> load.result
                                    ModelLoadPhase.LOADING -> null
                                    ModelLoadPhase.IDLE -> it.importResult
                                },
                            modelStatus = if (load.phase == ModelLoadPhase.READY) modelFiles.status() else it.modelStatus,
                        )
                    }
                }
            }
        }

        fun retrySkipped() {
            scope.launch {
                quietly { failureLog.clearAll() }
                indexing.request(IndexTrigger.RETRY_SKIPPED)
                effectChannel.send(SettingsEffect.SkippedCleared)
            }
        }

        override fun onCleared() {
            scope.cancel()
        }

        private fun runChange(
            tokens: Int,
            effect: SettingsEffect? = null,
        ) {
            scope.launch {
                mutableState.update { it.copy(busy = true) }
                try {
                    changeModel(tokens)
                    effect?.let { effectChannel.send(it) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: ModelVerificationException) {
                    effectChannel.send(SettingsEffect.ModelVerificationFailed)
                } catch (_: Exception) {
                    effectChannel.send(SettingsEffect.ChangeFailed)
                } finally {
                    mutableState.update { it.copy(busy = false) }
                    refresh()
                }
            }
        }

        private fun observeSettings() {
            scope.launch {
                settings.settings.collect { appSettings ->
                    val previous = mutableState.value.settings.indexVideos
                    mutableState.update { it.copy(settings = appSettings) }
                    if (previous != appSettings.indexVideos) refresh()
                }
            }
        }

        private fun observeHistory() {
            scope.launch {
                searchHistory.recent.collect { recent ->
                    mutableState.update { it.copy(recentSearches = recent) }
                }
            }
        }

        private fun observeDownloads() {
            scope.launch {
                downloads.workInfo.collect { info ->
                    val downloading =
                        info?.state == WorkInfo.State.ENQUEUED ||
                            info?.state == WorkInfo.State.RUNNING ||
                            info?.state == WorkInfo.State.BLOCKED
                    val ready = info?.state == WorkInfo.State.SUCCEEDED
                    mutableState.update {
                        it.copy(
                            downloading = downloading,
                            modelStatus = if (ready) modelFiles.status() else it.modelStatus,
                        )
                    }
                    if (ready) refresh()
                }
            }
        }

        private fun storageSizes(): Pair<Long, Long> {
            val modelSize = if (modelFiles.modelFile.isFile) modelFiles.modelFile.length() else 0L
            val database = context.getDatabasePath(DATABASE_NAME)
            val databaseSize =
                listOf(database, File("${database.path}-wal"), File("${database.path}-shm"))
                    .sumOf { if (it.isFile) it.length() else 0L }
            return modelSize to databaseSize
        }

        private suspend fun <T> quietly(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }

        private companion object {
            const val DATABASE_NAME = "photo_index.db"
        }
    }
