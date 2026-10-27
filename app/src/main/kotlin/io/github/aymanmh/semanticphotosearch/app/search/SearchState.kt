/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.app.model.DownloadAction
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.Photo
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.YearSuggestion

data class ResultItem(
    val id: MediaId,
    val photo: Photo?,
    val nameMatch: Boolean,
    val score: Float?,
    val dimmed: Boolean,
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
    /** A trigger waiting for the active (or paused) run to end; shown as "queued" (8.3, item F). */
    val queuedTrigger: IndexTrigger? = null,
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
            active ||
                abort != null ||
                userPaused ||
                indexedFraction < 1f ||
                skipped > 0 ||
                usingCpuFallback ||
                samsungDelayHint ||
                escalationPostponed
}

data class SimilarSource(
    val id: MediaId,
    val photo: Photo?,
)

data class SearchUiState(
    val query: String = "",
    val similarSource: SimilarSource? = null,
    val nameMatches: List<ResultItem> = emptyList(),
    val semantic: List<ResultItem> = emptyList(),
    val dividerIndex: Int? = null,
    val searched: Boolean = false,
    val searching: Boolean = false,
    /** Incremented by every [SearchEvent.SearchStarted]; the results grid scrolls to the top. */
    val resultsRevision: Long = 0,
    val error: SearchError? = null,
    val filters: SearchFilters = SearchFilters(),
    val datePreset: DatePreset? = null,
    val folders: List<Folder> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val selectedIds: Set<MediaId> = emptySet(),
    val indexedIds: Set<MediaId> = emptySet(),
    val indexedFraction: Float? = null,
    val yearSuggestion: YearSuggestion? = null,
    val banner: IndexingBannerState = IndexingBannerState(),
    val access: PhotoAccess = PhotoAccess.NONE,
    /** Selected photos under partial access; the app never learns the device total. */
    val selectedPhotoCount: Int = 0,
    /** The catalog was read at least once, so the zero-access state is not a first-frame guess. */
    val photosLoaded: Boolean = false,
    val partialAccessIntroDismissed: Boolean = false,
    val askedPhotoPermission: Boolean = false,
    val rebuildingIndex: Boolean = false,
    val modelStatus: ModelStatus = ModelStatus.MISSING,
    val batteryExempt: Boolean = false,
    val modelDownloading: Boolean = false,
    val modelDownloadAction: DownloadAction = DownloadAction.DOWNLOAD,
    val modelImportResult: ModelImportResult? = null,
) {
    val isHome: Boolean get() = query.isBlank() && similarSource == null

    val selectionMode: Boolean get() = selectedIds.isNotEmpty()

    val allItems: List<ResultItem> get() = nameMatches + semantic
}

internal fun foldersOf(photos: List<Photo>): List<Folder> =
    photos
        .groupBy { it.bucketId }
        .map { (bucketId, bucketPhotos) ->
            Folder(
                bucketId = bucketId,
                name = bucketPhotos.first().bucketName,
                photoCount = bucketPhotos.size,
            )
        }.sortedWith(compareBy<Folder> { it.name.lowercase() }.thenBy { it.bucketId })
