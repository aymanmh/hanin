/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.app.model.DownloadAction
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadState
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.YearSuggestion

data class ResultItem(
    val id: MediaId,
    val photo: MediaItem?,
    val nameMatch: Boolean,
    val score: Float?,
    val dimmed: Boolean,
    val kind: MediaKind = MediaKind.PHOTO,
    /** A video's matching moment; null for photos and file-name matches. */
    val frameMs: Long? = null,
)

enum class DatePreset {
    LAST_7_DAYS,
    LAST_30_DAYS,
    THIS_YEAR,
    LAST_YEAR,
    CUSTOM,
}

sealed interface SearchError {
    data class IndexMismatch(
        val engineKey: String,
        val indexKey: String,
    ) : SearchError

    data object ModelMissing : SearchError

    data object Failure : SearchError
}

/** Everything the Home banner reads. The coordinator's state and flags are copied, never derived. */
data class IndexingBannerState(
    val active: Boolean = false,
    val phase: IndexPhase? = null,
    val backend: BackendKind? = null,
    val done: Int = 0,
    val total: Int = 0,
    val eta: Eta = Eta.Unknown,
    val msPerPhoto: Float? = null,
    val abort: AbortReason? = null,
    val pauseReason: PauseReason? = null,
    val userPaused: Boolean = false,
    val usingCpuFallback: Boolean = false,
    val samsungDelayHint: Boolean = false,
    val escalationPostponed: Boolean = false,
    /** A trigger waiting for the active (or paused) run to end. */
    val queuedTrigger: IndexTrigger? = null,
    /** Slice 9.1: show the "queued" line only when the queued run will actually add work. */
    val queuedVisible: Boolean = false,
    /** Slice 9.4: "Full library queued" only for a FULL full-scope run. */
    val queuedFullLibrary: Boolean = false,
    /** Slice 9.2: the banner area renders nothing until real indexing state has been read. */
    val indexingStateKnown: Boolean = false,
    /** Slice 9.2: a run is holding the slot while it waits for the charger. */
    val waitingForCharger: Boolean = false,
    /** Work units for the charging gate; labels use [waitingItems]. */
    val waitingPending: Int = 0,
    /** Items in the waiting plan; the waiting label counts items. */
    val waitingItems: Int = 0,
    val waitingHasVideos: Boolean = false,
    val kind: MediaKind? = null,
    val photosDone: Int = 0,
    val photosTotal: Int = 0,
    val videosDone: Int = 0,
    val videosTotal: Int = 0,
    val thermalStatus: Int = 0,
    val indexed: Int = 0,
    val pending: Int = 0,
    val skipped: Int = 0,
    val excluded: Int = 0,
    val eligible: Int = 0,
    val indexedFraction: Float = 1f,
) {
    val percent: Int get() = (indexedFraction.coerceIn(0f, 1f) * 100).toInt()

    val visible: Boolean
        get() =
            indexingStateKnown &&
                (
                    waitingForCharger ||
                        active ||
                        abort != null ||
                        userPaused ||
                        indexedFraction < 1f ||
                        skipped > 0 ||
                        usingCpuFallback ||
                        samsungDelayHint ||
                        escalationPostponed
                )
}

/** Slice 9.4: waiting takes priority over every queued line. */
enum class QueuedBannerText { FULL_LIBRARY, MORE_PHOTOS }

val IndexingBannerState.queuedText: QueuedBannerText?
    get() =
        when {
            waitingForCharger || !queuedVisible -> null
            queuedFullLibrary -> QueuedBannerText.FULL_LIBRARY
            else -> QueuedBannerText.MORE_PHOTOS
        }

data class SimilarSource(
    val id: MediaId,
    val photo: MediaItem?,
    /** The frame a video was opened at; null for a photo or a name match. */
    val frameMs: Long? = null,
)

data class SearchUiState(
    val query: String = "",
    val similarSource: SimilarSource? = null,
    val nameMatches: List<ResultItem> = emptyList(),
    val semantic: List<ResultItem> = emptyList(),
    val dividerIndex: Int? = null,
    val searched: Boolean = false,
    val searching: Boolean = false,
    /** Incremented by every [SearchEvent.SearchStarted], including find-similar. */
    val resultsRevision: Long = 0,
    /** The request generation whose results are now in the lists; drives the scroll-to-top. */
    val appliedResultsRevision: Long = 0,
    val error: SearchError? = null,
    val filters: SearchFilters = SearchFilters(),
    val datePreset: DatePreset? = null,
    val folders: List<Folder> = emptyList(),
    /** Current exclusions; used for the queued-run decision and the Settings subtitle. */
    val excludedBucketIds: Set<Long> = emptySet(),
    val recentSearches: List<String> = emptyList(),
    /** Slice 9.2: the Home recent-searches area waits for the history flow's first value. */
    val historyLoaded: Boolean = false,
    val selectedIds: Set<MediaId> = emptySet(),
    val indexedIds: Set<MediaId> = emptySet(),
    /**
     * A video name match's earliest indexed frame, resolved for the find-similar rule (B4). The
     * shared guard never builds `Similar(video, null)`.
     */
    val firstFrameMs: Map<MediaId, Long> = emptyMap(),
    val indexedFraction: Float? = null,
    val yearSuggestion: YearSuggestion? = null,
    val banner: IndexingBannerState = IndexingBannerState(),
    val access: PhotoAccess = PhotoAccess.NONE,
    /** Selected photos under partial access; the app never learns the device total. */
    val selectedPhotoCount: Int = 0,
    /** The catalog was read at least once, so the zero-access state is not a first-frame guess. */
    val photosLoaded: Boolean = false,
    /** Slice 9.2: settings (intro flag, permission, score) have been read at least once. */
    val accessStateLoaded: Boolean = false,
    val indexVideos: Boolean = false,
    val partialAccessIntroDismissed: Boolean = false,
    val askedPhotoPermission: Boolean = false,
    /** Slice 9.1: the user-facing overlay setting; available in every build. */
    val showMatchScores: Boolean = false,
    val rebuildingIndex: Boolean = false,
    val modelStatus: ModelStatus = ModelStatus.MISSING,
    val batteryExempt: Boolean = false,
    val modelDownloading: Boolean = false,
    val modelDownloadAction: DownloadAction = DownloadAction.DOWNLOAD,
    val modelImportResult: ModelImportResult? = null,
    /** The one process-wide model load state (13.5 E). */
    val modelLoad: ModelLoadState = ModelLoadState(),
) {
    val isHome: Boolean get() = query.isBlank() && similarSource == null

    val selectionMode: Boolean get() = selectedIds.isNotEmpty()

    val allItems: List<ResultItem> get() = nameMatches + semantic
}

internal fun foldersOf(photos: List<MediaItem>): List<Folder> =
    photos
        .groupBy { it.bucketId }
        .map { (bucketId, bucketPhotos) ->
            Folder(
                bucketId = bucketId,
                name = bucketPhotos.first().bucketName,
                photoCount = bucketPhotos.count { it.kind == MediaKind.PHOTO },
                videoCount = bucketPhotos.count { it.kind == MediaKind.VIDEO },
            )
        }.sortedWith(compareBy<Folder> { it.name.lowercase() }.thenBy { it.bucketId })
