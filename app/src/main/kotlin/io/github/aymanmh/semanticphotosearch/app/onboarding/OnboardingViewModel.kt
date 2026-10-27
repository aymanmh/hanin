/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.onboarding

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.work.WorkInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.app.permissions.isBatteryOptimizationExempt
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadScheduler
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadWork
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.data.model.ModelImporter
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.ModelDownloadPrefs
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.PhotoCatalog
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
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

enum class OnboardingStep {
    PHOTOS,
    MODEL,
    FOLDERS,
    NOTIFICATIONS,
    START,
}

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
    val modelStatus: ModelStatus = ModelStatus.MISSING,
    val mobileDataAllowed: Boolean = false,
    val download: ModelDownloadUiState = ModelDownloadUiState(),
    val folders: List<Folder> = emptyList(),
    val excludedBucketIds: Set<Long> = emptySet(),
    val notificationsGranted: Boolean = false,
    val batteryExempt: Boolean = false,
    val batteryExemptionAsked: Boolean = false,
    val importResult: ModelImportResult? = null,
    val starting: Boolean = false,
)

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val catalog: PhotoCatalog,
        private val modelFiles: ModelFiles,
        private val downloadPrefs: ModelDownloadPrefs,
        private val downloadScheduler: ModelDownloadScheduler,
        private val importer: ModelImporter,
        private val indexing: IndexingControl,
        private val runStore: IndexRunStore,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private val mutableState =
            MutableStateFlow(
                OnboardingUiState(
                    access = catalog.accessLevel(),
                    modelStatus = modelFiles.status(),
                    notificationsGranted = hasNotificationsPermission(),
                    batteryExempt = isBatteryOptimizationExempt(context),
                ),
            )
        val state: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

        init {
            scope.launch {
                settings.settings.collect { appSettings ->
                    mutableState.update { current ->
                        // This ViewModel outlives the onboarding screen (the activity scope), so
                        // the dev-tools reset (onboardingDone true -> false) must restart the
                        // flow at the first step instead of leaving it where it finished.
                        val restart = current.onboardingDone == true && !appSettings.onboardingDone
                        current.copy(
                            onboardingDone = appSettings.onboardingDone,
                            excludedBucketIds = appSettings.excludedBucketIds,
                            batteryExemptionAsked = appSettings.batteryExemptionAsked,
                            step = if (restart) OnboardingStep.PHOTOS else current.step,
                            starting = if (restart) false else current.starting,
                        )
                    }
                }
            }
            scope.launch {
                downloadPrefs.mobileDataAllowed.collect { allowed ->
                    mutableState.update { it.copy(mobileDataAllowed = allowed) }
                }
            }
            scope.launch {
                downloadScheduler.workInfo.collect { info -> applyWorkInfo(info) }
            }
            scope.launch { loadFolders() }
        }

        fun refresh() {
            mutableState.update {
                it.copy(
                    access = catalog.accessLevel(),
                    modelStatus = modelFiles.status(),
                    notificationsGranted = hasNotificationsPermission(),
                    batteryExempt = isBatteryOptimizationExempt(context),
                )
            }
            scope.launch { loadFolders() }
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
                    goTo(OnboardingStep.FOLDERS)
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
            val previous =
                when (mutableState.value.step) {
                    OnboardingStep.PHOTOS -> return
                    OnboardingStep.MODEL -> OnboardingStep.PHOTOS
                    OnboardingStep.FOLDERS -> OnboardingStep.MODEL
                    OnboardingStep.NOTIFICATIONS -> OnboardingStep.FOLDERS
                    OnboardingStep.START -> OnboardingStep.NOTIFICATIONS
                }
            goTo(previous)
        }

        fun toggleFolder(bucketId: Long) {
            val current = mutableState.value
            val excluded =
                if (bucketId in current.excludedBucketIds) {
                    current.excludedBucketIds - bucketId
                } else {
                    current.excludedBucketIds + bucketId
                }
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
                it.copy(download = it.download.copy(status = DownloadStatus.WAITING, error = null))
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
            mutableState.update { it.copy(download = it.download.copy(status = DownloadStatus.IDLE)) }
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
                val result = quietly { importer.import(uri) } ?: ModelImportResult.IO_ERROR
                mutableState.update {
                    it.copy(
                        importResult = result,
                        modelStatus = modelFiles.status(),
                    )
                }
            }
        }

        fun clearImportResult() {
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
                quietly { settings.update { it.copy(onboardingDone = true) } }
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
        }

        private fun markBatteryExemptionAsked() {
            mutableState.update { it.copy(batteryExemptionAsked = true) }
            scope.launch {
                quietly { settings.update { it.copy(batteryExemptionAsked = true) } }
            }
        }

        private suspend fun loadFolders() {
            if (catalog.accessLevel() == PhotoAccess.NONE) return
            val folders = quietly { catalog.folders() } ?: return
            mutableState.update { it.copy(folders = folders) }
        }

        private fun applyWorkInfo(info: WorkInfo?) {
            if (info == null) {
                mutableState.update { it.copy(download = it.download.copy(status = DownloadStatus.IDLE)) }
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
                )
            }
        }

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
    }
