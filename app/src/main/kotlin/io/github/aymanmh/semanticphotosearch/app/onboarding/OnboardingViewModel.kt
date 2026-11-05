/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.onboarding

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.work.WorkInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.app.model.DownloadAction
import io.github.aymanmh.semanticphotosearch.app.model.DownloadWaiting
import io.github.aymanmh.semanticphotosearch.app.model.downloadAction
import io.github.aymanmh.semanticphotosearch.app.model.downloadWaiting
import io.github.aymanmh.semanticphotosearch.app.permissions.PhotoPermissionState
import io.github.aymanmh.semanticphotosearch.app.permissions.isBatteryOptimizationExempt
import io.github.aymanmh.semanticphotosearch.app.permissions.photoPermissionState
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadScheduler
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadWork
import io.github.aymanmh.semanticphotosearch.data.model.ModelFilesImpl
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportController
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadPhase
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadState
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.ModelDownloadPrefs
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.VideoIndexEstimate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DownloadStatus {
    IDLE,
    WAITING,
    RUNNING,
    FAILED,
    SUCCEEDED,
}

data class ModelDownloadUiState(
    val status: DownloadStatus = DownloadStatus.IDLE,
    val bytes: Long = 0,
    val total: Long = ModelDownloadWork.TOTAL_BYTES,
    val error: ModelDownloadWork.Error? = null,
    val missingMb: Int? = null,
)

data class OnboardingUiState(
    val onboardingDone: Boolean? = null,
    val step: OnboardingStep = OnboardingStep.PHOTOS,
    val access: PhotoAccess = PhotoAccess.NONE,
    val permission: PhotoPermissionState? = null,
    val askedPhotoPermission: Boolean = false,
    val modelStatus: ModelStatus = ModelStatus.MISSING,
    val mobileDataAllowed: Boolean = false,
    val download: ModelDownloadUiState = ModelDownloadUiState(),
    val downloadAction: DownloadAction = DownloadAction.DOWNLOAD,
    val downloadWaiting: DownloadWaiting? = null,
    val folders: List<Folder> = emptyList(),
    val excludedBucketIds: Set<Long> = emptySet(),
    val indexVideos: Boolean = false,
    /** Videos the catalog exposes; 0 hides the VIDEOS step. */
    val videoCount: Int = 0,
    val videoDurationMs: Long = 0,
    /** Eligible videos' work units × 0.9 s, as a range up to 2x. */
    val videoEstimate: Eta.Range? = null,
    /** False until the catalog has been read once, so the step is not skipped on a guess. */
    val videosLoaded: Boolean = false,
    val notificationsGranted: Boolean = false,
    val batteryExempt: Boolean = false,
    val batteryExemptionAsked: Boolean = false,
    val importResult: ModelImportResult? = null,
    /** The one process-wide model load state (13.5 E). */
    val modelLoad: ModelLoadState = ModelLoadState(),
    val starting: Boolean = false,
)

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val catalog: MediaCatalog,
        private val modelFiles: ModelFilesImpl,
        private val downloadPrefs: ModelDownloadPrefs,
        private val downloadScheduler: ModelDownloadScheduler,
        private val modelImport: ModelImportController,
        private val indexing: IndexingControl,
        private val runStore: IndexRunStore,
        private val savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private val initialAccess = catalog.accessLevel()
        private val initialModel = modelFiles.status()
        private val initialPartBytes = partBytes()

        // Captured before this VM writes its own fallback, so a system-restored step is not lost.
        // A pre-13.1 Int ordinal is discarded and restarts the flow at the first step.
        private val restoredSaved = decodeSavedOnboardingStep(savedStateHandle.get<Any>(KEY_STEP))
        private val initialStep =
            deriveOnboardingStep(
                access = initialAccess,
                modelStatus = initialModel,
                savedStep = (restoredSaved as? PersistedOnboardingStep.Known)?.step,
                persistedStep = null,
                restart = restoredSaved is PersistedOnboardingStep.Invalid,
            )

        private var lastWorkState: WorkInfo.State? = null

        private val mutableState =
            MutableStateFlow(
                OnboardingUiState(
                    access = initialAccess,
                    modelStatus = initialModel,
                    step = initialStep,
                    downloadAction = downloadAction(state = null, partBytes = initialPartBytes),
                    notificationsGranted = hasNotificationsPermission(),
                    batteryExempt = isBatteryOptimizationExempt(context),
                ),
            )
        val state: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

        init {
            savedStateHandle[KEY_STEP] = initialStep.key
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
            scope.launch {
                settings.settings.collect { appSettings ->
                    mutableState.update { current ->
                        // This ViewModel outlives the onboarding screen (the activity scope), so
                        // the dev-tools reset (onboardingDone true -> false) must restart the
                        // flow at the first step instead of leaving it where it finished.
                        val restart = current.onboardingDone == true && !appSettings.onboardingDone
                        val firstLoad = current.onboardingDone == null
                        val persisted = decodeOnboardingStep(appSettings.onboardingStep)
                        val persistedInvalid = persisted is PersistedOnboardingStep.Invalid
                        val savedInvalid = restoredSaved is PersistedOnboardingStep.Invalid
                        val step =
                            when {
                                restart -> {
                                    OnboardingStep.PHOTOS
                                }

                                firstLoad -> {
                                    if (persistedInvalid || savedInvalid) {
                                        // A legacy ordinal or unknown key is discarded once;
                                        // the flow restarts at the first step.
                                        OnboardingStep.PHOTOS
                                    } else {
                                        // The persisted furthest step is what survives a
                                        // swipe-away, where there is no saved instance state.
                                        deriveOnboardingStep(
                                            access = current.access,
                                            modelStatus = current.modelStatus,
                                            savedStep = (restoredSaved as? PersistedOnboardingStep.Known)?.step,
                                            persistedStep = (persisted as? PersistedOnboardingStep.Known)?.step,
                                            hasVideos = if (current.videosLoaded) current.videoCount > 0 else true,
                                        )
                                    }
                                }

                                else -> {
                                    current.step
                                }
                            }
                        if (restart || firstLoad) savedStateHandle[KEY_STEP] = step.key
                        val videosKnown = current.videosLoaded
                        val visibleStep =
                            if (videosKnown) skipVideos(step, current.videoCount > 0) else step
                        if (visibleStep != step) savedStateHandle[KEY_STEP] = visibleStep.key
                        current.copy(
                            onboardingDone = appSettings.onboardingDone,
                            excludedBucketIds = appSettings.excludedBucketIds,
                            batteryExemptionAsked = appSettings.batteryExemptionAsked,
                            askedPhotoPermission = appSettings.photoPermissionAsked,
                            indexVideos = appSettings.indexVideos,
                            step = visibleStep,
                            starting = if (restart) false else current.starting,
                        )
                    }
                }
            }
            scope.launch {
                downloadPrefs.mobileDataAllowed.collect { allowed ->
                    mutableState.update {
                        it.copy(
                            mobileDataAllowed = allowed,
                            downloadWaiting = waitingFor(allowed),
                        )
                    }
                }
            }
            scope.launch {
                downloadScheduler.workInfo.collect { info -> applyWorkInfo(info) }
            }
            scope.launch {
                loadVideos()
                loadFolders()
            }
        }

        /**
         * Re-checks the permission, the model and the download after a resume (patch 8.2). A grant
         * that arrives while the app was away advances past the photo step, and a revoked or
         * missing prerequisite moves back to the step that can fix it.
         */
        fun refresh(canAskAgain: Boolean) {
            scope.launch { refreshNow(canAskAgain) }
        }

        private suspend fun refreshNow(canAskAgain: Boolean) {
            val current = mutableState.value
            val access = catalog.accessLevel()
            val modelStatus = modelFiles.status()
            val selectedCount = if (access == PhotoAccess.PARTIAL) selectedPhotoCount() else 0
            val permission =
                photoPermissionState(
                    access = access,
                    apiLevel = android.os.Build.VERSION.SDK_INT,
                    askedBefore = current.askedPhotoPermission,
                    canAskAgain = canAskAgain,
                    selectedPhotoCount = selectedCount,
                )
            val clamped = clampOnboardingStep(current.step, access, modelStatus)
            val step =
                if (current.access == PhotoAccess.NONE && access != PhotoAccess.NONE) {
                    OnboardingStep.MODEL
                } else {
                    clamped
                }
            val partBytes = partBytes()
            mutableState.update {
                it.copy(
                    access = access,
                    permission = permission,
                    modelStatus = modelStatus,
                    notificationsGranted = hasNotificationsPermission(),
                    batteryExempt = isBatteryOptimizationExempt(context),
                    step = step,
                    downloadAction = downloadAction(lastWorkState, partBytes),
                    downloadWaiting = waitingFor(it.mobileDataAllowed),
                )
            }
            loadVideos()
            val videosKnown = mutableState.value.videosLoaded
            val hasVideos = mutableState.value.videoCount > 0
            val visibleStep = if (videosKnown) skipVideos(mutableState.value.step, hasVideos) else mutableState.value.step
            mutableState.update { it.copy(step = visibleStep) }
            savedStateHandle[KEY_STEP] = visibleStep.key
            loadFolders()
        }

        fun next() {
            val current = mutableState.value
            when (current.step) {
                OnboardingStep.PHOTOS -> {
                    if (current.access == PhotoAccess.NONE) return
                    goTo(OnboardingStep.MODEL)
                }

                OnboardingStep.MODEL -> {
                    if (current.modelStatus != ModelStatus.READY) return
                    goTo(nextOnboardingStep(OnboardingStep.MODEL, hasVideos()))
                }

                OnboardingStep.VIDEOS -> {
                    chooseVideos(include = true)
                }

                OnboardingStep.FOLDERS -> {
                    goTo(OnboardingStep.NOTIFICATIONS)
                }

                OnboardingStep.NOTIFICATIONS -> {
                    markBatteryExemptionAsked()
                    goTo(OnboardingStep.START)
                }

                OnboardingStep.START -> {
                    start()
                }
            }
        }

        fun back() {
            val previous = previousOnboardingStep(mutableState.value.step, hasVideos())
            if (previous == mutableState.value.step) return
            goTo(previous)
        }

        /** The VIDEOS step writes the choice on tap, then moves to the folders step. */
        fun chooseVideos(include: Boolean) {
            val chosen = chosenVideoIndexing(include, hasVideos())
            mutableState.update { it.copy(indexVideos = chosen) }
            scope.launch {
                quietly { settings.update { it.copy(indexVideos = chosen) } }
                goTo(OnboardingStep.FOLDERS)
                loadFolders()
            }
        }

        /**
         * Records the completed permission dialog, not its launch (patch 8.3, item D3): a process
         * death while the dialog is showing must not look like a permanent denial. The rationale
         * flag is read after the result, so CAN_ASK/PERMANENT stay correct.
         */
        fun onPhotoPermissionResult(canAskAgain: Boolean) {
            scope.launch {
                mutableState.update { it.copy(askedPhotoPermission = true) }
                quietly { settings.update { it.copy(photoPermissionAsked = true) } }
                refreshNow(canAskAgain)
            }
        }

        fun toggleFolder(bucketId: Long) {
            val current = mutableState.value
            val excluded = toggleExcluded(current.excludedBucketIds, bucketId)
            mutableState.update { it.copy(excludedBucketIds = excluded) }
            scope.launch {
                quietly { settings.update { it.copy(excludedBucketIds = excluded) } }
            }
        }

        /** Skip leaves the default: no excluded folders. */
        fun skipFolders() {
            mutableState.update { it.copy(excludedBucketIds = emptySet()) }
            scope.launch {
                quietly { settings.update { it.copy(excludedBucketIds = emptySet()) } }
            }
            goTo(OnboardingStep.NOTIFICATIONS)
        }

        fun onNotificationsPermissionResult(granted: Boolean) {
            mutableState.update { it.copy(notificationsGranted = granted) }
        }

        fun onBatteryExemptionRequested() {
            markBatteryExemptionAsked()
        }

        fun onBatteryExemptionResult() {
            mutableState.update {
                it.copy(
                    batteryExempt = isBatteryOptimizationExempt(context),
                    batteryExemptionAsked = true,
                )
            }
            scope.launch {
                quietly { settings.update { it.copy(batteryExemptionAsked = true) } }
            }
        }

        fun download() {
            mutableState.update {
                it.copy(
                    download = it.download.copy(status = DownloadStatus.WAITING, error = null),
                    downloadWaiting = waitingFor(it.mobileDataAllowed),
                )
            }
            scope.launch {
                try {
                    downloadScheduler.enqueue()
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(
                            download =
                                it.download.copy(
                                    status = DownloadStatus.FAILED,
                                    error = ModelDownloadWork.Error.IO,
                                ),
                        )
                    }
                }
            }
        }

        fun pauseDownload() {
            downloadScheduler.cancel()
            val partBytes = partBytes()
            lastWorkState = WorkInfo.State.CANCELLED
            mutableState.update {
                it.copy(
                    download = it.download.copy(status = DownloadStatus.IDLE),
                    downloadAction = downloadAction(WorkInfo.State.CANCELLED, partBytes),
                    downloadWaiting = null,
                )
            }
        }

        /**
         * Stores the choice, then applies it to a download that is already waiting for a network
         * (`runtime-behaviour.md` §5.2). A paused, failed or never-started download keeps its state
         * and picks the preference up from the next Download/Retry tap.
         */
        fun allowMobileData() {
            scope.launch {
                try {
                    downloadPrefs.setMobileDataAllowed(true)
                    downloadScheduler.reenqueueIfWaiting()
                } catch (_: Exception) {
                    // The preference is stored by DataStore; the next Download/Retry applies it.
                }
            }
        }

        fun importModel(uri: Uri) {
            scope.launch {
                modelImport.import(uri)
                mutableState.update { it.copy(modelStatus = modelFiles.status()) }
            }
        }

        fun clearImportResult() {
            modelImport.reset()
            mutableState.update { it.copy(importResult = null) }
        }

        override fun onCleared() {
            scope.cancel()
        }

        private fun start() {
            if (mutableState.value.starting) return
            mutableState.update { it.copy(starting = true) }
            scope.launch {
                // Record the pending first index in the same persisted flag patch 6.6 resumes, so a
                // process death or a failed service start between here and the run still ends in a
                // FIRST_INDEX (and its completion notification) on the next app start.
                quietly { runStore.setBulkIndexInProgress(true, IndexTrigger.FIRST_INDEX) }
                // Completion clears the persisted step (patch 8.3, item A).
                quietly { settings.update { it.copy(onboardingDone = true, onboardingStep = null) } }
                // The UI only reaches this step with a READY model. If the model is not there yet
                // (for example an install that races the step), the request would abort with
                // MODEL_MISSING and clear the flag, so leave it pending: `IndexingAppStartup`
                // starts it as FIRST_INDEX once the download installs the model.
                if (modelFiles.status() == ModelStatus.READY) {
                    indexing.request(IndexTrigger.FIRST_INDEX)
                }
            }
        }

        private fun goTo(step: OnboardingStep) {
            mutableState.update { it.copy(step = step) }
            savedStateHandle[KEY_STEP] = step.key
            // Persist only forward: Back must not lower the furthest-reached step.
            scope.launch {
                quietly {
                    settings.update { appSettings ->
                        val furthest = furthestStep(appSettings.onboardingStep, step)
                        if (furthest != appSettings.onboardingStep) {
                            appSettings.copy(onboardingStep = furthest)
                        } else {
                            appSettings
                        }
                    }
                }
            }
        }

        private fun markBatteryExemptionAsked() {
            mutableState.update { it.copy(batteryExemptionAsked = true) }
            scope.launch {
                quietly { settings.update { it.copy(batteryExemptionAsked = true) } }
            }
        }

        /** Videos in the catalog, with the onboarding estimate (spec.md §4.2, U-ONB 8). */
        private suspend fun loadVideos() {
            if (catalog.accessLevel() == PhotoAccess.NONE || !catalog.videoAccess()) {
                mutableState.update {
                    it.copy(
                        videoCount = 0,
                        videoDurationMs = 0,
                        videoEstimate = null,
                        videosLoaded = true,
                    )
                }
                if (mutableState.value.step == OnboardingStep.VIDEOS) goTo(OnboardingStep.FOLDERS)
                return
            }
            val media = quietly { catalog.allMedia(includeVideos = true) } ?: return
            val videos = media.filter { it.kind == MediaKind.VIDEO }
            mutableState.update {
                it.copy(
                    videoCount = videos.size,
                    videoDurationMs = videos.sumOf { video -> video.durationMs },
                    videoEstimate = VideoIndexEstimate.range(videos),
                    videosLoaded = true,
                )
            }
            // A persisted or restored step at VIDEOS must skip forward when there is nothing to
            // offer (U-ONB 8), including on the first derivation before the catalog was read.
            val currentStep = mutableState.value.step
            if (videos.isEmpty() && currentStep == OnboardingStep.VIDEOS) {
                goTo(OnboardingStep.FOLDERS)
            }
        }

        private fun hasVideos(): Boolean = !mutableState.value.videosLoaded || mutableState.value.videoCount > 0

        private suspend fun loadFolders() {
            if (catalog.accessLevel() == PhotoAccess.NONE) return
            val includeVideos = mutableState.value.indexVideos && catalog.videoAccess()
            val folders = quietly { catalog.folders(includeVideos = includeVideos) } ?: return
            mutableState.update { it.copy(folders = folders) }
        }

        private fun applyWorkInfo(info: WorkInfo?) {
            lastWorkState = info?.state
            if (info == null) {
                mutableState.update {
                    it.copy(
                        download = it.download.copy(status = DownloadStatus.IDLE),
                        downloadAction = downloadAction(state = null, partBytes = partBytes()),
                        downloadWaiting = null,
                    )
                }
                return
            }
            val status =
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                        DownloadStatus.WAITING
                    }

                    WorkInfo.State.RUNNING -> {
                        DownloadStatus.RUNNING
                    }

                    WorkInfo.State.SUCCEEDED -> {
                        if (modelFiles.status() == ModelStatus.READY) {
                            DownloadStatus.SUCCEEDED
                        } else {
                            DownloadStatus.IDLE
                        }
                    }

                    WorkInfo.State.FAILED -> {
                        DownloadStatus.FAILED
                    }

                    WorkInfo.State.CANCELLED -> {
                        DownloadStatus.IDLE
                    }
                }
            val error = ModelDownloadWork.errorOf(info.outputData.getString(ModelDownloadWork.KEY_ERROR))
            val missingMb = info.outputData.getInt(ModelDownloadWork.KEY_MISSING_MB, 0)
            val partBytes = partBytes()
            mutableState.update {
                it.copy(
                    modelStatus = if (info.state == WorkInfo.State.SUCCEEDED) modelFiles.status() else it.modelStatus,
                    download =
                        it.download.copy(
                            status = status,
                            bytes = info.progress.getLong(ModelDownloadWork.KEY_BYTES, 0L),
                            total = info.progress.getLong(ModelDownloadWork.KEY_TOTAL, ModelDownloadWork.TOTAL_BYTES),
                            error = error,
                            missingMb = missingMb.takeIf { value -> value > 0 },
                        ),
                    downloadAction = downloadAction(info.state, partBytes),
                    downloadWaiting = waitingFor(it.mobileDataAllowed),
                )
            }
        }

        private fun waitingFor(mobileDataAllowed: Boolean): DownloadWaiting? {
            val (anyConnected, unmeteredConnected) = connectivity()
            return downloadWaiting(
                state = lastWorkState,
                mobileDataAllowed = mobileDataAllowed,
                unmeteredConnected = unmeteredConnected,
                anyConnected = anyConnected,
            )
        }

        private fun connectivity(): Pair<Boolean, Boolean> {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false to false
            val capabilities =
                manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }
                    ?: return false to false
            val any =
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val unmetered = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            return any to unmetered
        }

        private fun partBytes(): Long =
            try {
                val part = modelFiles.partFile
                if (part.isFile) part.length() else 0L
            } catch (_: SecurityException) {
                0L
            }

        private suspend fun selectedPhotoCount(): Int = quietly { catalog.allMedia(includeVideos = false).size } ?: 0

        private fun hasNotificationsPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        private suspend fun <T> quietly(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }

        private companion object {
            const val KEY_STEP = "onboarding_step"
        }
    }

/**
 * Moves a step back to the prerequisite it no longer satisfies; never moves it forward, so Back
 * still reaches the photo step.
 */
internal fun clampOnboardingStep(
    step: OnboardingStep,
    access: PhotoAccess,
    modelStatus: ModelStatus,
): OnboardingStep =
    when {
        access == PhotoAccess.NONE && step.ordinal > OnboardingStep.PHOTOS.ordinal -> OnboardingStep.PHOTOS
        modelStatus != ModelStatus.READY && step.ordinal > OnboardingStep.MODEL.ordinal -> OnboardingStep.MODEL
        else -> step
    }
