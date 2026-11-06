/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.work.WorkInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.app.AppForegroundState
import io.github.aymanmh.semanticphotosearch.app.indexing.IndexingNotifications
import io.github.aymanmh.semanticphotosearch.app.model.DownloadAction
import io.github.aymanmh.semanticphotosearch.app.model.downloadAction
import io.github.aymanmh.semanticphotosearch.app.permissions.isBatteryOptimizationExempt
import io.github.aymanmh.semanticphotosearch.app.viewer.ResultsSnapshotHolder
import io.github.aymanmh.semanticphotosearch.data.index.ForegroundCatalogReconciler
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinatorState
import io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadScheduler
import io.github.aymanmh.semanticphotosearch.data.model.ModelFilesImpl
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportController
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadPhase
import io.github.aymanmh.semanticphotosearch.domain.ChangeModel
import io.github.aymanmh.semanticphotosearch.domain.EligibleCounts
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.IndexMismatchException
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.ModelVerificationException
import io.github.aymanmh.semanticphotosearch.domain.NameMatch
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.RecheckAccess
import io.github.aymanmh.semanticphotosearch.domain.ReconcileIndex
import io.github.aymanmh.semanticphotosearch.domain.ReconcileResult
import io.github.aymanmh.semanticphotosearch.domain.SearchHistory
import io.github.aymanmh.semanticphotosearch.domain.SearchInput
import io.github.aymanmh.semanticphotosearch.domain.SearchPhotos
import io.github.aymanmh.semanticphotosearch.domain.SearchableCount
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import io.github.aymanmh.semanticphotosearch.domain.mostImportantPause
import io.github.aymanmh.semanticphotosearch.domain.partialAccessIntroDismissedAfterRecheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel
    @Inject
    constructor(
        private val searchPhotos: SearchPhotos,
        private val catalog: MediaCatalog,
        private val vectorIndex: VectorIndex,
        private val runStore: IndexRunStore,
        private val failureLog: FailureLog,
        private val searchHistory: SearchHistory,
        private val modelFiles: ModelFilesImpl,
        private val coordinator: IndexingCoordinator,
        private val snapshots: ResultsSnapshotHolder,
        private val searchActions: SearchActions,
        private val settings: SettingsRepository,
        private val modelDownloadScheduler: ModelDownloadScheduler,
        private val modelImport: ModelImportController,
        private val appForeground: AppForegroundState,
        private val reconcileIndex: ReconcileIndex,
        private val foregroundReconciler: ForegroundCatalogReconciler,
        private val recheckAccess: RecheckAccess,
        private val searchableCount: SearchableCount,
        private val changeModel: ChangeModel,
        @ApplicationContext context: Context,
    ) : ViewModel() {
        private val powerManager = context.getSystemService(PowerManager::class.java)
        private val appContext = context
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private val mutableState =
            MutableStateFlow(
                SearchUiState(
                    access = catalog.accessLevel(),
                    modelStatus = modelFiles.status(),
                    batteryExempt = isBatteryOptimizationExempt(context),
                ),
            )
        val state: StateFlow<SearchUiState> = mutableState.asStateFlow()

        private val uiEffectChannel = Channel<SearchUiEffect>(Channel.BUFFERED)
        val uiEffects: Flow<SearchUiEffect> = uiEffectChannel.receiveAsFlow()

        private var searchJob: Job? = null
        private var debounceJob: Job? = null
        private var lastDownloadState: WorkInfo.State? = null

        @Volatile
        private var photosCache: Map<MediaId, MediaItem>? = null

        init {
            observeHistory()
            observeIndexing()
            observeVectorChanges()
            observeForegroundReconcile()
            observeSearchActions()
            observeExclusions()
            observeAccessSettings()
            observeModelDownload()
            observeModelImport()
            scope.launch {
                ensurePhotos()
                refreshCounts()
            }
        }

        /** The Home/Results banner is on screen while this screen is resumed (patch 8.2, item I). */
        fun onScreenPaused() {
            appForeground.setHomeVisible(false)
        }

        /**
         * Refreshes the visible state and reconciles the index on resume. The app-wide
         * `RecheckAccess` (app start / permission result) owns the update trigger; Home does not
         * request a second run from this path (slice 9.4). A revoke purges, a narrowed selection
         * prunes, and added photos are picked up by the app-wide re-check.
         */
        fun onAppResumed() {
            appForeground.setHomeVisible(true)
            scope.launch { refreshAccessAndReconcile() }
        }

        /**
         * The permission dialog returned (Search or the photo-access sheet). Refresh access and
         * the selection, and dismiss the intro card once either actually changed (slice 9).
         */
        fun onPhotoPermissionResult() {
            scope.launch {
                val beforeAccess = mutableState.value.access
                val beforeCount = mutableState.value.selectedPhotoCount
                recheckAccess()
                refreshAccessAndReconcile()
                val after = mutableState.value
                val changed = after.access != beforeAccess || after.selectedPhotoCount != beforeCount
                if (changed && after.access == PhotoAccess.PARTIAL && after.selectedPhotoCount > 0) {
                    quietly { settings.update { it.copy(partialAccessIntroDismissed = true) } }
                }
            }
        }

        fun dismissPartialAccessIntro() {
            mutableState.update { it.copy(partialAccessIntroDismissed = true) }
            scope.launch { quietly { settings.update { it.copy(partialAccessIntroDismissed = true) } } }
        }

        /** The slice-6 rebuild stub is now `ChangeModel(current visionTokens)` (slice 9). */
        fun rebuildIndex() {
            if (mutableState.value.rebuildingIndex) return
            mutableState.update { it.copy(rebuildingIndex = true) }
            scope.launch {
                try {
                    val tokens = quietly { settings.settings.first().visionTokens } ?: DEFAULT_VISION_TOKENS
                    changeModel(tokens)
                    mutableState.update { it.copy(error = null) }
                    refreshAccessAndReconcile()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: ModelVerificationException) {
                    mutableState.update { it.copy(error = SearchError.Failure) }
                } catch (_: Exception) {
                    mutableState.update { it.copy(error = SearchError.Failure) }
                } finally {
                    mutableState.update { it.copy(rebuildingIndex = false) }
                }
            }
        }

        private suspend fun refreshAccessAndReconcile() {
            val previousAccess = mutableState.value.access
            val access = catalog.accessLevel()
            val modelStatus = modelFiles.status()
            val batteryExempt = isBatteryOptimizationExempt(appContext)
            mutableState.update {
                it.copy(
                    access = access,
                    modelStatus = modelStatus,
                    batteryExempt = batteryExempt,
                    modelDownloadAction = downloadAction(lastDownloadState, partBytes()),
                )
            }
            // Slice 9.2: read the intro flag before the catalog load. The load sets
            // photosLoaded=true; setting it first would flash the Home intro card from the default
            // false value on a recreated state.
            val flagged = quietly { settings.settings.first().partialAccessIntroDismissed } ?: false
            mutableState.update {
                it.copy(
                    partialAccessIntroDismissed = flagged,
                    accessStateLoaded = true,
                )
            }
            // Refresh the catalog whenever the visible set can have changed (selection or
            // access level), so the limits and counts never use an outdated cache (8.4).
            val catalogChanged =
                when {
                    access == PhotoAccess.NONE -> false
                    access == PhotoAccess.PARTIAL || previousAccess != access -> reloadPhotosAndCheckChange()
                    else -> false
                }
            // A full revoke leaves rows the app can no longer open. Drop them from the grid
            // before the purge finishes; the reconcile below decides the index itself.
            if (access == PhotoAccess.NONE) {
                reduce(SearchEvent.PhotosReloaded(emptyMap()))
            }
            val selected = if (access == PhotoAccess.PARTIAL) (photosCache?.size ?: 0) else 0
            val loaded = access == PhotoAccess.NONE || photosCache != null
            // Reset rule: FULL/NONE/0-selected clears the intro flag, so a later downgrade to
            // partial access shows the intro card once more (slice 9). A failed catalog read is
            // not "0 selected", so a PARTIAL re-check without a catalog leaves the flag alone.
            val afterRecheck =
                if (access == PhotoAccess.PARTIAL && !loaded) {
                    flagged
                } else {
                    partialAccessIntroDismissedAfterRecheck(flagged, access, selected)
                }
            if (afterRecheck != flagged) {
                quietly { settings.update { it.copy(partialAccessIntroDismissed = afterRecheck) } }
            }
            mutableState.update {
                it.copy(
                    selectedPhotoCount = selected,
                    photosLoaded = loaded,
                    partialAccessIntroDismissed = afterRecheck,
                )
            }
            val reconciled = quietly { reconcileIndex() }
            // 13.4 A/C: reconcile refreshes the stored eligible scope even when it pruned nothing,
            // and a changed catalog also invalidates the cached names behind the skipped count.
            // Reload before reading the counts so the Home skipped link and the Skipped screen
            // cannot disagree about an item that was just deleted or revoked.
            if (reconciled is ReconcileResult.Changed || reconciled is ReconcileResult.PruneDeferred) {
                ensurePhotos(force = true)
            }
            if (reconciled != null && reconciled != ReconcileResult.Unavailable) refreshCounts()
            val indexingNeeded =
                (reconciled as? ReconcileResult.Changed)?.indexingNeeded == true
            if (previousAccess != access || catalogChanged || indexingNeeded) {
                refreshCounts()
            }
        }

        fun onQueryChange(value: String) {
            reduce(SearchEvent.QueryChanged(value))
            debounceJob?.cancel()
            if (mutableState.value.query.isBlank()) {
                searchJob?.cancel()
                return
            }
            debounceJob =
                scope.launch {
                    delay(DEBOUNCE_MS)
                    runSearch(SearchInput.Text(value))
                }
        }

        fun onSearchSubmit() {
            val current = mutableState.value
            if (current.similarSource != null) return
            val text = current.query.trim()
            if (text.isEmpty()) return
            debounceJob?.cancel()
            reduce(SearchEvent.SearchSubmitted)
            runSearch(SearchInput.Text(text))
        }

        fun onClearQuery() {
            cancelPendingSearches()
            reduce(SearchEvent.QueryCleared)
        }

        fun goHome() {
            cancelPendingSearches()
            reduce(SearchEvent.BackToHome)
        }

        fun onRecentSearch(query: String) {
            debounceJob?.cancel()
            reduce(SearchEvent.RecentSearchTapped(query))
            runSearch(SearchInput.Text(query))
        }

        /**
         * Starts find similar for a result or a Viewer page. The shared rule disables a video
         * without a matching moment (a name match), so `Similar(video, null)` is never sent
         * (U-SEARCH 19, U-VIEW 13).
         */
        fun onFindSimilar(
            id: MediaId,
            kind: MediaKind,
            frameMs: Long? = null,
        ) {
            val item = mutableState.value.allItems.firstOrNull { it.id == id }
            val firstFrame = mutableState.value.firstFrameMs[id]
            // Resolve the source frame before building Similar, so a video name match uses its
            // earliest indexed frame and Similar(video, null) is never built (B4).
            val frame = frameMs ?: item?.frameMs ?: firstFrame
            val input = findSimilarInput(kind, id, frame, indexed = true, firstFrameMs = firstFrame) ?: return
            debounceJob?.cancel()
            reduce(SearchEvent.FindSimilarStarted(SimilarSource(id = id, photo = item?.photo, frameMs = frame)))
            runSearch(input)
        }

        fun onResultOpened() {
            reduce(SearchEvent.ResultOpened)
        }

        /** A result tile tap: a photo opens the Viewer, a video opens in another app (slice 12.1). */
        fun onResultTapped(id: MediaId) {
            reduce(SearchEvent.ResultTapped(id))
        }

        /** Stores every result item for the Viewer, photos and videos alike (slice 13). */
        private fun viewerSnapshotToken(): Long = snapshots.put(viewerItems(mutableState.value.allItems))

        fun onDeleteRecentSearch(query: String) {
            scope.launch { searchHistory.remove(query) }
        }

        fun onClearRecentSearches() {
            scope.launch { searchHistory.clear() }
        }

        fun setDatePreset(preset: DatePreset) {
            if (preset == DatePreset.CUSTOM) return
            reduce(SearchEvent.DatePresetSelected(preset, System.currentTimeMillis()))
            refreshSearch()
        }

        fun setCustomDateRange(
            fromUtcMs: Long,
            toUtcMs: Long,
        ) {
            reduce(SearchEvent.CustomDateSelected(fromUtcMs, toUtcMs))
            refreshSearch()
        }

        fun clearDateFilter() {
            reduce(SearchEvent.DateCleared)
            refreshSearch()
        }

        fun toggleFolder(bucketId: Long) {
            reduce(SearchEvent.FolderToggled(bucketId))
            refreshSearch()
        }

        fun clearFolders() {
            reduce(SearchEvent.FoldersCleared)
            refreshSearch()
        }

        fun setKindFilter(kind: MediaKind?) {
            reduce(SearchEvent.KindFilterSelected(kind))
            refreshSearch()
        }

        fun applyYearSuggestion() {
            if (mutableState.value.yearSuggestion == null) return
            val reduced = reduce(SearchEvent.YearSuggestionApplied)
            if (reduced.yearSuggestion != null) return
            if (reduced.similarSource != null || reduced.query.isBlank()) return
            debounceJob?.cancel()
            runSearch(SearchInput.Text(reduced.query))
        }

        fun toggleSelection(id: MediaId) {
            reduce(SearchEvent.SelectionToggled(id))
        }

        fun clearSelection() {
            reduce(SearchEvent.SelectionCleared)
        }

        fun pauseIndexing() = coordinator.pause()

        fun resumeIndexing() = coordinator.resume()

        /** Slice 9.2: start the waiting run immediately; the setting stays on. */
        fun indexNow() = coordinator.indexNow()

        fun retryIndexing() {
            coordinator.request(IndexTrigger.APP_OPEN)
        }

        fun refresh() {
            scope.launch { refreshAccessAndReconcile() }
        }

        fun downloadModel() {
            scope.launch {
                try {
                    modelDownloadScheduler.enqueue()
                } catch (_: Exception) {
                    mutableState.update { it.copy(modelDownloading = false) }
                }
            }
        }

        fun importModel(uri: Uri) {
            scope.launch {
                modelImport.import(uri)
                mutableState.update { it.copy(modelStatus = modelFiles.status()) }
            }
        }

        fun clearModelImportResult() {
            modelImport.reset()
            mutableState.update { it.copy(modelImportResult = null) }
        }

        fun onBatteryExemptionRequested() {
            scope.launch {
                quietly { settings.update { it.copy(batteryExemptionAsked = true) } }
            }
        }

        fun onBatteryExemptionResult() {
            scope.launch {
                mutableState.update { it.copy(batteryExempt = isBatteryOptimizationExempt(appContext)) }
                quietly { settings.update { it.copy(batteryExemptionAsked = true) } }
            }
        }

        override fun onCleared() {
            uiEffectChannel.close()
            scope.cancel()
        }

        private fun cancelPendingSearches() {
            debounceJob?.cancel()
            searchJob?.cancel()
        }

        private fun reduce(event: SearchEvent): SearchUiState {
            var reduced = mutableState.value
            var effects: List<SearchEffect> = emptyList()
            mutableState.update { current ->
                val reduction = SearchReducer.reduce(current, event)
                reduced = reduction.state
                effects = reduction.effects
                reduction.state
            }
            for (effect in effects) {
                when (effect) {
                    is SearchEffect.SaveHistory -> {
                        scope.launch { searchHistory.add(effect.query) }
                    }

                    is SearchEffect.NavigateToViewer -> {
                        uiEffectChannel.trySend(
                            SearchUiEffect.NavigateToViewer(
                                snapshotToken = viewerSnapshotToken(),
                                id = effect.id,
                            ),
                        )
                    }
                }
            }
            return reduced
        }

        private fun observeHistory() {
            scope.launch {
                searchHistory.recent.collect { recent ->
                    mutableState.update { it.copy(recentSearches = recent, historyLoaded = true) }
                }
            }
        }

        private fun observeIndexing() {
            scope.launch {
                coordinator.state.collect { applyCoordinatorState(it) }
            }
            scope.launch {
                coordinator.progress.collect { applyProgress(it) }
            }
            scope.launch {
                coordinator.pauseReasons.collect { reasons ->
                    mutableState.update {
                        val pauseReason =
                            if (it.banner.active) mostImportantPause(reasons) else null
                        it.copy(banner = it.banner.copy(pauseReason = pauseReason))
                    }
                }
            }
            scope.launch {
                coordinator.userPaused.collect { paused ->
                    mutableState.update { it.copy(banner = it.banner.copy(userPaused = paused)) }
                }
            }
        }

        /**
         * 8.4: the banner count must follow exclusions, the selected set, the access level and the
         * index. Exclusions come from settings; the other three arrive via resume/vector changes.
         * The cached catalog is refreshed before the count is recomputed.
         */
        private fun observeExclusions() {
            scope.launch {
                settings.settings
                    .map { it.excludedBucketIds }
                    .distinctUntilChanged()
                    .collect { excluded ->
                        mutableState.update { it.copy(excludedBucketIds = excluded) }
                        refreshCounts()
                        refreshSearch()
                    }
            }
        }

        /** The slice-9 intro flag, the "asked before" fact and the slice-9.1 score setting. */
        private fun observeAccessSettings() {
            scope.launch {
                settings.settings.collect { appSettings ->
                    val previousIndexVideos = mutableState.value.indexVideos
                    val hadSettings = mutableState.value.accessStateLoaded
                    mutableState.update {
                        it.copy(
                            partialAccessIntroDismissed = appSettings.partialAccessIntroDismissed,
                            askedPhotoPermission = appSettings.photoPermissionAsked,
                            showMatchScores = appSettings.showMatchScores,
                            indexVideos = appSettings.indexVideos,
                            accessStateLoaded = true,
                        )
                    }
                    if (hadSettings && previousIndexVideos != appSettings.indexVideos) {
                        // Turning videos off deletes their rows with indexing stopped and
                        // requests no trigger (SetVideoIndexing), so nothing else would refresh
                        // the badge: recompute the scope now rather than wait for a run.
                        scope.launch {
                            ensurePhotos(force = true)
                            refreshCounts()
                        }
                    }
                }
            }
        }

        /**
         * A foreground MediaStore change was reconciled (13.6 A). The row prune emits a vector
         * change too, but reloading the catalog here keeps the skipped rows and the Home counts in
         * step even when reconcile only refreshed the eligible scope.
         */
        private fun observeForegroundReconcile() {
            scope.launch {
                foregroundReconciler.revision.drop(1).collect {
                    reloadPhotosAndCheckChange()
                    refreshCounts()
                    refreshSearch()
                }
            }
        }

        private fun observeVectorChanges() {
            scope.launch {
                vectorIndex.changes.debounce(COUNT_REFRESH_MS).collect { refreshCounts() }
            }
        }

        private fun observeSearchActions() {
            scope.launch {
                searchActions.findSimilar.collect { request ->
                    onFindSimilar(request.id, request.kind, request.frameMs)
                }
            }
        }

        /** One process-wide loading state, shared with onboarding and Settings (13.5 E). */
        private fun observeModelImport() {
            scope.launch {
                modelImport.state.collect { load ->
                    mutableState.update {
                        it.copy(
                            modelLoad = load,
                            modelImportResult =
                                when (load.phase) {
                                    ModelLoadPhase.READY, ModelLoadPhase.FAILED -> load.result
                                    ModelLoadPhase.LOADING -> null
                                    ModelLoadPhase.IDLE -> it.modelImportResult
                                },
                            modelStatus =
                                if (load.phase == ModelLoadPhase.READY) modelFiles.status() else it.modelStatus,
                        )
                    }
                }
            }
        }

        private fun observeModelDownload() {
            scope.launch {
                modelDownloadScheduler.workInfo.collect { info ->
                    lastDownloadState = info?.state
                    val downloading =
                        info?.state == WorkInfo.State.ENQUEUED ||
                            info?.state == WorkInfo.State.RUNNING ||
                            info?.state == WorkInfo.State.BLOCKED
                    val partBytes = partBytes()
                    mutableState.update {
                        it.copy(
                            modelDownloading = downloading,
                            modelDownloadAction = downloadAction(info?.state, partBytes),
                            modelStatus =
                                if (info?.state == WorkInfo.State.SUCCEEDED) {
                                    modelFiles.status()
                                } else {
                                    it.modelStatus
                                },
                        )
                    }
                }
            }
        }

        private fun partBytes(): Long =
            try {
                val part = modelFiles.partFile
                if (part.isFile) part.length() else 0L
            } catch (_: SecurityException) {
                0L
            }

        private fun applyCoordinatorState(state: IndexingCoordinatorState) {
            var runEnded = false
            var queuedChanged = false
            mutableState.update {
                runEnded = it.banner.active && !state.active
                queuedChanged = it.banner.queuedTrigger != state.queuedTrigger
                val banner =
                    it.banner.copy(
                        active = state.active,
                        phase = state.phase,
                        backend = state.backend,
                        usingCpuFallback = state.usingCpuFallback,
                        samsungDelayHint = state.samsungDelayHint,
                        escalationPostponed = state.escalationPostponed,
                        queuedTrigger = state.queuedTrigger,
                        queuedVisible =
                            if (state.active && !state.waitingForCharger) it.banner.queuedVisible else false,
                        queuedFullLibrary = it.banner.queuedFullLibrary,
                        waitingForCharger = state.waitingForCharger,
                        waitingPending = state.waitingPending,
                        waitingItems = state.waitingItems,
                        waitingHasVideos = state.waitingHasVideos,
                        // A real run/wait is known state even before its first counts land.
                        indexingStateKnown =
                            it.banner.indexingStateKnown || state.active || state.waitingForCharger,
                        pauseReason =
                            if (state.active) {
                                mostImportantPause(coordinator.pauseReasons.value)
                            } else {
                                null
                            },
                        thermalStatus = thermalStatus(),
                    )
                it.copy(
                    banner =
                        banner.copy(
                            pending =
                                banner.pendingFor(
                                    progress = coordinator.progress.value,
                                    active = banner.active,
                                ),
                        ),
                )
            }
            if (queuedChanged) scope.launch { refreshCounts() }
            if (runEnded) {
                // 8.4: a run may have indexed photos the cached catalog lacks. Reload before the
                // count so the limited-access banner never lags behind the index.
                scope.launch {
                    ensurePhotos(force = true)
                    refreshCounts()
                }
                // Service and worker runs post their own failures; the in-process APP_OPEN run
                // has no other notification site (`runtime-behaviour.md` §6.3). The shared
                // predicate decides, including the "app is in the foreground" suppression.
                if (state.trigger == IndexTrigger.APP_OPEN) {
                    val progress = coordinator.progress.value
                    IndexingNotifications.notifyFailureIfNeeded(
                        context = appContext,
                        phase = progress?.phase,
                        abort = progress?.abort,
                        failureVisibleInUi = appForeground.failureVisibleInUi(),
                    )
                }
            }
        }

        private fun applyProgress(progress: IndexProgress?) {
            if (progress == null) return
            var countsChanged = false
            mutableState.update {
                val previousPhase = it.banner.phase
                countsChanged =
                    previousPhase != progress.phase &&
                    progress.phase in COUNT_REFRESH_PHASES
                val banner =
                    it.banner.copy(
                        active = coordinator.state.value.active,
                        phase = progress.phase,
                        backend = progress.backend ?: it.banner.backend,
                        done = progress.done,
                        total = progress.total,
                        eta = progress.eta,
                        msPerPhoto = progress.msPerPhoto,
                        abort = progress.abort,
                        kind = progress.kind,
                        photosDone = progress.photosDone,
                        photosTotal = progress.photosTotal,
                        videosDone = progress.videosDone,
                        videosTotal = progress.videosTotal,
                        thermalStatus = thermalStatus(),
                    )
                it.copy(
                    banner =
                        banner.copy(
                            pending = banner.pendingFor(progress = progress, active = banner.active),
                        ),
                )
            }
            // DIFFING wrote the eligible/excluded counts; INDEXING/DONE/ABORTED refresh the banner.
            if (countsChanged) scope.launch { refreshCounts() }
        }

        private fun refreshSearch() {
            val current = mutableState.value
            val input =
                when {
                    current.similarSource != null -> {
                        SearchInput.Similar(current.similarSource.id, current.similarSource.frameMs)
                    }

                    current.query.isNotBlank() -> {
                        SearchInput.Text(current.query)
                    }

                    else -> {
                        null
                    }
                }
            if (input != null) runSearch(input)
        }

        private fun runSearch(input: SearchInput) {
            searchJob?.cancel()
            searchJob =
                scope.launch(Dispatchers.Default) {
                    reduce(SearchEvent.SearchStarted)
                    if (modelFiles.status() == ModelStatus.MISSING) {
                        reduce(SearchEvent.SearchFailed(SearchError.ModelMissing))
                        return@launch
                    }
                    try {
                        val filters = mutableState.value.filters
                        val result = searchPhotos(input, filters)
                        val cached = ensurePhotos()
                        val resultIds =
                            (result.nameMatches.map { it.id } + result.semantic.map { it.id }).toSet()
                        val photos = if (resultIds.any { it !in cached }) ensurePhotos(force = true) else cached
                        val indexedIds = quietly { vectorIndex.indexedGenerations().keys }.orEmpty()
                        val firstFrames = firstFramesOf(result.nameMatches, indexedIds)
                        val excludedBucketIds =
                            quietly { settings.settings.first().excludedBucketIds }.orEmpty()
                        currentCoroutineContext().ensureActive()
                        reduce(SearchEvent.SearchSucceeded(result, photos, indexedIds, excludedBucketIds))
                        mutableState.update { it.copy(firstFrameMs = firstFrames) }
                        refreshCounts()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (mismatch: IndexMismatchException) {
                        reduce(
                            SearchEvent.SearchFailed(
                                SearchError.IndexMismatch(mismatch.engineKey, mismatch.indexKey),
                            ),
                        )
                    } catch (_: Exception) {
                        reduce(SearchEvent.SearchFailed(SearchError.Failure))
                    }
                }
        }

        /**
         * The earliest indexed frame of every video name match (no `frameMs`), so the shared
         * find-similar guard can enable it without ever building `Similar(video, null)` (B4).
         */
        private suspend fun firstFramesOf(
            nameMatches: List<NameMatch>,
            indexedIds: Set<MediaId>,
        ): Map<MediaId, Long> =
            nameMatches
                .filter { it.kind == MediaKind.VIDEO && it.id in indexedIds }
                .mapNotNull { item ->
                    quietly { vectorIndex.getVideo(item.id) }
                        ?.frames
                        ?.minOfOrNull { frame -> frame.timeMs }
                        ?.let { frameMs -> item.id to frameMs }
                }.toMap()

        private suspend fun ensurePhotos(force: Boolean = false): Map<MediaId, MediaItem> {
            val cached = photosCache
            if (cached != null && !force) return cached
            val loaded = quietly { catalog.allMedia(includeVideos = includeVideos()) } ?: return cached ?: emptyMap()
            val byId = loaded.associateBy { it.id }
            photosCache = byId
            mutableState.update {
                it.copy(
                    folders = foldersOf(loaded),
                    photosLoaded = true,
                    selectedPhotoCount = if (it.access == PhotoAccess.PARTIAL) byId.size else it.selectedPhotoCount,
                )
            }
            return byId
        }

        /** The loaded catalog the reducer checks rows against includes videos when they are on. */
        private fun includeVideos(): Boolean = mutableState.value.indexVideos && catalog.videoAccess()

        /** Loads the catalog and reports whether its ID set differs from the previous snapshot. */
        private suspend fun reloadPhotosAndCheckChange(): Boolean {
            val previous = photosCache?.keys
            val loaded = quietly { catalog.allMedia(includeVideos = includeVideos()) } ?: return false
            val ids = loaded.mapTo(LinkedHashSet()) { it.id }
            val byId = loaded.associateBy { it.id }
            photosCache = byId
            mutableState.update {
                it.copy(
                    folders = foldersOf(loaded),
                    photosLoaded = true,
                    selectedPhotoCount = if (it.access == PhotoAccess.PARTIAL) byId.size else it.selectedPhotoCount,
                )
            }
            // Refresh the loaded grid and drop rows the catalog can no longer open (item D).
            reduce(SearchEvent.PhotosReloaded(byId))
            return previous != null && previous != ids
        }

        private suspend fun refreshCounts() {
            // C: the banner and the completion notification use the same searchable definition.
            // The photo cache avoids a MediaStore query on every progress tick; with videos on the
            // shared definition must see them, so it reads the catalog itself.
            val indexVideos = mutableState.value.indexVideos
            val indexed =
                (if (indexVideos) quietly { searchableCount() } else quietly { searchableCount(photosCache?.values) })
                    ?: quietly { vectorIndex.count() } ?: 0
            // The eligible scope is stored per kind, so turning videos off (which deletes their
            // rows and requests no trigger) immediately leaves only the photo part pending.
            val eligibleCounts = quietly { runStore.lastEligibleCounts() } ?: EligibleCounts()
            val eligible = eligibleCounts.total(indexVideos)
            // 13.4 C: the Home link and the Skipped screen share one row rule, so the count on
            // Home is exactly the number of rows the screen can show.
            val skipped =
                quietly {
                    val entries = failureLog.skipped()
                    if (entries.isEmpty()) {
                        0
                    } else {
                        skippedMediaCount(entries, ensurePhotos().values, indexVideos)
                    }
                } ?: 0
            val excluded = quietly { runStore.lastExcludedCount() } ?: 0
            val fraction =
                if (eligible == 0) 1f else (indexed.toFloat() / eligible).coerceAtMost(1f)
            val current = mutableState.value
            val activeAccess = quietly { runStore.lastAccessLevel() }
            val activeEligible =
                if (activeAccess == null) {
                    null
                } else {
                    quietly { runStore.lastEligibleCounts() }?.total(indexVideos)
                }
            val currentEligible =
                (
                    current.folders.sumOf { it.photoCount + it.videoCount } -
                        current.folders
                            .filter { it.bucketId in current.excludedBucketIds }
                            .sumOf { it.photoCount + it.videoCount }
                ).coerceAtLeast(0)
            val queuedLine =
                queuedRunLine(
                    active = current.banner.active,
                    waiting = current.banner.waitingForCharger,
                    access = current.access,
                    queued = current.banner.queuedTrigger,
                    activeAccess = activeAccess,
                    activeEligible = activeEligible,
                    currentEligible = currentEligible,
                )
            mutableState.update {
                val counts =
                    BannerCountsRule.derive(
                        active = it.banner.active,
                        progress = coordinator.progress.value,
                        indexed = indexed,
                        eligible = eligible,
                        skipped = skipped,
                        excluded = excluded,
                    )
                it.copy(
                    banner =
                        it.banner.copy(
                            indexed = counts.indexed,
                            pending = counts.pending,
                            skipped = counts.skipped,
                            excluded = counts.excluded,
                            eligible = eligible,
                            indexedFraction = fraction,
                            queuedVisible = queuedLine.visible,
                            queuedFullLibrary = queuedLine.fullLibrary,
                            indexingStateKnown = true,
                        ),
                )
            }
        }

        private fun thermalStatus(): Int =
            try {
                powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            } catch (_: RuntimeException) {
                PowerManager.THERMAL_STATUS_NONE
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
            const val DEBOUNCE_MS = 200L
            const val COUNT_REFRESH_MS = 2_000L
            const val DEFAULT_VISION_TOKENS = 70
            val COUNT_REFRESH_PHASES =
                setOf(IndexPhase.INDEXING, IndexPhase.DONE, IndexPhase.ABORTED)
        }
    }

private fun IndexingBannerState.pendingFor(
    progress: IndexProgress?,
    active: Boolean,
): Int = BannerCountsRule.pending(active, progress, indexed, eligible, skipped)
