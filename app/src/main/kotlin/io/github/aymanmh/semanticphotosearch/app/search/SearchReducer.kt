/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.app.viewer.ViewerItem
import io.github.aymanmh.semanticphotosearch.domain.DateRange
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.SearchInput
import io.github.aymanmh.semanticphotosearch.domain.SearchResult
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

sealed interface SearchEvent {
    data class QueryChanged(
        val query: String,
    ) : SearchEvent

    data object QueryCleared : SearchEvent

    data object BackToHome : SearchEvent

    data class RecentSearchTapped(
        val query: String,
    ) : SearchEvent

    data class FindSimilarStarted(
        val source: SimilarSource,
    ) : SearchEvent

    data object SearchStarted : SearchEvent

    data class SearchSucceeded(
        val result: SearchResult,
        val photos: Map<MediaId, MediaItem>,
        val indexedIds: Set<MediaId>,
        /** Excluded folders: their vectors can survive until the next run, so filter here too. */
        val excludedBucketIds: Set<Long> = emptySet(),
    ) : SearchEvent

    /** The catalog reloaded on resume: refresh the photos and drop rows the user can no longer open. */
    data class PhotosReloaded(
        val photos: Map<MediaId, MediaItem>,
    ) : SearchEvent

    data class SearchFailed(
        val error: SearchError,
    ) : SearchEvent

    data object SearchSubmitted : SearchEvent

    data object ResultOpened : SearchEvent

    /** A result tile tap; a photo and a video both open the in-app Viewer. */
    data class ResultTapped(
        val id: MediaId,
    ) : SearchEvent

    data class DatePresetSelected(
        val preset: DatePreset,
        val nowMs: Long,
    ) : SearchEvent

    data class CustomDateSelected(
        val fromMs: Long,
        val toUtcMs: Long,
    ) : SearchEvent

    data object DateCleared : SearchEvent

    data class FolderToggled(
        val bucketId: Long,
    ) : SearchEvent

    data object FoldersCleared : SearchEvent

    /** null = All; otherwise exactly one kind. */
    data class KindFilterSelected(
        val kind: MediaKind?,
    ) : SearchEvent

    data object YearSuggestionApplied : SearchEvent

    data class SelectionToggled(
        val id: MediaId,
    ) : SearchEvent

    data object SelectionCleared : SearchEvent
}

sealed interface SearchEffect {
    data class SaveHistory(
        val query: String,
    ) : SearchEffect

    /** A result tile: open the in-app Viewer, whatever the kind. */
    data class NavigateToViewer(
        val id: MediaId,
    ) : SearchEffect
}

/** One-off UI work a reducer effect turns into; collected by the search screen. */
sealed interface SearchUiEffect {
    data class NavigateToViewer(
        val snapshotToken: Long,
        val id: MediaId,
    ) : SearchUiEffect
}

data class SearchReduction(
    val state: SearchUiState,
    val effects: List<SearchEffect> = emptyList(),
)

/**
 * The pure search-screen rules (U-UI 1–5). Debouncing, the search call, history persistence and
 * the indexing banner plumbing stay in [SearchViewModel].
 */
object SearchReducer {
    fun reduce(
        state: SearchUiState,
        event: SearchEvent,
    ): SearchReduction =
        when (event) {
            is SearchEvent.QueryChanged -> {
                if (event.query.isBlank()) {
                    SearchReduction(home(state))
                } else {
                    SearchReduction(state.copy(query = event.query, similarSource = null, error = null))
                }
            }

            SearchEvent.QueryCleared, SearchEvent.BackToHome -> {
                SearchReduction(home(state))
            }

            is SearchEvent.RecentSearchTapped -> {
                SearchReduction(
                    state.copy(
                        query = event.query,
                        similarSource = null,
                        filters = SearchFilters(),
                        datePreset = null,
                        selectedIds = emptySet(),
                        error = null,
                    ),
                )
            }

            is SearchEvent.FindSimilarStarted -> {
                SearchReduction(
                    state.copy(
                        query = "",
                        similarSource = event.source,
                        filters = SearchFilters(),
                        datePreset = null,
                        selectedIds = emptySet(),
                        error = null,
                    ),
                )
            }

            SearchEvent.SearchStarted -> {
                // A new request; the grid scrolls when its results are applied, not here.
                SearchReduction(
                    state.copy(
                        searching = true,
                        error = null,
                        resultsRevision = state.resultsRevision + 1,
                    ),
                )
            }

            is SearchEvent.SearchSucceeded -> {
                SearchReduction(succeeded(state, event))
            }

            is SearchEvent.SearchFailed -> {
                SearchReduction(state.copy(searching = false, error = event.error))
            }

            is SearchEvent.PhotosReloaded -> {
                SearchReduction(photosReloaded(state, event.photos))
            }

            SearchEvent.SearchSubmitted, SearchEvent.ResultOpened -> {
                SearchReduction(state, historyEffects(state))
            }

            is SearchEvent.ResultTapped -> {
                val item = state.allItems.firstOrNull { it.id == event.id }
                val routing = item?.let { listOf(SearchEffect.NavigateToViewer(it.id)) }.orEmpty()
                SearchReduction(state, historyEffects(state) + routing)
            }

            is SearchEvent.DatePresetSelected -> {
                if (event.preset == DatePreset.CUSTOM) {
                    SearchReduction(state)
                } else {
                    SearchReduction(
                        state.copy(
                            filters = state.filters.copy(dateRange = event.preset.range(event.nowMs)),
                            datePreset = event.preset,
                        ),
                    )
                }
            }

            is SearchEvent.CustomDateSelected -> {
                val from = event.fromMs
                val toExclusive = event.toUtcMs.coerceAtLeast(from) + DAY_MS
                SearchReduction(
                    state.copy(
                        filters = state.filters.copy(dateRange = DateRange(from, toExclusive)),
                        datePreset = DatePreset.CUSTOM,
                    ),
                )
            }

            SearchEvent.DateCleared -> {
                SearchReduction(state.copy(filters = state.filters.copy(dateRange = null), datePreset = null))
            }

            is SearchEvent.FolderToggled -> {
                val selected = state.filters.bucketIds
                val next = if (event.bucketId in selected) selected - event.bucketId else selected + event.bucketId
                SearchReduction(state.copy(filters = state.filters.copy(bucketIds = next)))
            }

            SearchEvent.FoldersCleared -> {
                SearchReduction(state.copy(filters = state.filters.copy(bucketIds = emptySet())))
            }

            is SearchEvent.KindFilterSelected -> {
                SearchReduction(
                    state.copy(
                        filters =
                            state.filters.copy(
                                kinds =
                                    event.kind?.let { setOf(it) }
                                        ?: emptySet(),
                            ),
                    ),
                )
            }

            SearchEvent.YearSuggestionApplied -> {
                SearchReduction(applyYearSuggestion(state))
            }

            is SearchEvent.SelectionToggled -> {
                val selected = state.selectedIds
                SearchReduction(
                    state.copy(selectedIds = if (event.id in selected) selected - event.id else selected + event.id),
                )
            }

            SearchEvent.SelectionCleared -> {
                SearchReduction(state.copy(selectedIds = emptySet()))
            }
        }

    /**
     * U-UI 3: back is consumed only when there is something to leave: a query, the similar-source
     * chip or an active filter.
     */
    fun backHandled(state: SearchUiState): Boolean =
        state.query.isNotBlank() || state.similarSource != null || state.filters != SearchFilters()

    private fun home(state: SearchUiState): SearchUiState =
        state.copy(
            query = "",
            similarSource = null,
            nameMatches = emptyList(),
            semantic = emptyList(),
            dividerIndex = null,
            searched = false,
            searching = false,
            error = null,
            filters = SearchFilters(),
            datePreset = null,
            selectedIds = emptySet(),
            indexedFraction = null,
            yearSuggestion = null,
        )

    private fun succeeded(
        state: SearchUiState,
        event: SearchEvent.SearchSucceeded,
    ): SearchUiState {
        val result = event.result
        // An index row the catalog cannot open (revoked access, narrowed selection, photo deleted)
        // is never surfaced: no unreadable URI reaches the grid (patch 8.2, item D).
        val isSearchable = { id: MediaId ->
            val photo = event.photos[id]
            photo != null && photo.bucketId !in event.excludedBucketIds
        }
        val nameItems =
            result.nameMatches
                .filter { isSearchable(it.id) }
                .map { match ->
                    ResultItem(
                        id = match.id,
                        photo = event.photos[match.id],
                        nameMatch = true,
                        score = null,
                        dimmed = false,
                        kind = match.kind,
                    )
                }
        val semanticItems =
            result.semantic
                .filter { isSearchable(it.id) }
                .mapIndexed { index, scored ->
                    ResultItem(
                        id = scored.id,
                        photo = event.photos[scored.id],
                        nameMatch = false,
                        score = scored.score,
                        dimmed = result.dividerIndex?.let { index >= it } == true,
                        kind = scored.kind,
                        frameMs = scored.frameMs,
                    )
                }
        return state.copy(
            searching = false,
            error = null,
            searched = true,
            nameMatches = nameItems,
            semantic = semanticItems,
            dividerIndex = dividerAfterFiltering(semanticItems),
            indexedFraction = result.indexedFraction,
            // U-UI 5 / B2: a year-only query ("2023") leaves nothing to search after the year is
            // removed, so it gets no chip.
            yearSuggestion = result.yearSuggestion?.takeIf { it.queryWithoutYear.isNotBlank() },
            indexedIds = event.indexedIds,
            // Slice 9.1: the result set is now applied; this is what the grid hangs its
            // scroll-to-top off, so it never races the request that produced it.
            appliedResultsRevision = state.resultsRevision,
        )
    }

    /** Keeps the loaded grid in step with a catalog reload and lazily prunes rows it can't open. */
    private fun photosReloaded(
        state: SearchUiState,
        photos: Map<MediaId, MediaItem>,
    ): SearchUiState {
        val nameItems =
            state.nameMatches.mapNotNull { item ->
                photos[item.id]?.let { item.copy(photo = it) }
            }
        val semanticItems =
            state.semantic.mapNotNull { item ->
                photos[item.id]?.let { item.copy(photo = it) }
            }
        return state.copy(
            nameMatches = nameItems,
            semantic = semanticItems,
            dividerIndex = dividerAfterFiltering(semanticItems),
        )
    }

    private fun dividerAfterFiltering(semantic: List<ResultItem>): Int? = semantic.indexOfFirst { it.dimmed }.takeIf { it > 0 }

    private fun applyYearSuggestion(state: SearchUiState): SearchUiState {
        val suggestion = state.yearSuggestion ?: return state
        if (state.similarSource != null || suggestion.queryWithoutYear.isBlank()) return state
        return state.copy(
            query = suggestion.queryWithoutYear,
            filters = state.filters.copy(dateRange = yearRange(suggestion.year)),
            datePreset = DatePreset.CUSTOM,
            yearSuggestion = null,
        )
    }

    private fun historyEffects(state: SearchUiState): List<SearchEffect> {
        if (state.similarSource != null) return emptyList()
        val query = state.query.trim()
        if (query.isEmpty()) return emptyList()
        return listOf(SearchEffect.SaveHistory(query))
    }
}

/**
 * The Viewer's paging snapshot (slice 13): every result item, in grid order, as a [ViewerItem].
 * Name matches carry no frame time; a video's semantic result carries its matching moment.
 */
internal fun viewerItems(items: List<ResultItem>): List<ViewerItem> =
    items
        .map { ViewerItem(id = it.id, kind = it.kind, frameMs = it.frameMs) }
        .distinctBy { it.id }

/**
 * The "find similar" input for one result, or null when the action is disabled (U-SEARCH 19,
 * U-VIEW 13; patch 13.2, B4). A photo needs its stored vector. A video uses the matching moment it
 * was opened at; a name-match video with at least one indexed frame uses its earliest indexed
 * frame, resolved by the caller before this rule. The UI never sends `Similar(video, null)`.
 */
internal fun findSimilarInput(
    kind: MediaKind,
    id: MediaId,
    frameMs: Long?,
    indexed: Boolean,
    firstFrameMs: Long? = null,
): SearchInput.Similar? {
    if (!indexed) return null
    return when (kind) {
        MediaKind.PHOTO -> SearchInput.Similar(id, null)
        MediaKind.VIDEO -> (frameMs ?: firstFrameMs)?.let { resolved -> SearchInput.Similar(id, resolved) }
    }
}

/** The grid tile's "find similar" rule; null means the menu entry is disabled. */
internal fun resultFindSimilar(
    item: ResultItem,
    indexed: Boolean,
    firstFrameMs: Long? = null,
): SearchInput.Similar? = findSimilarInput(item.kind, item.id, item.frameMs, indexed, firstFrameMs)

internal fun yearRange(year: Int): DateRange =
    DateRange(
        fromMs =
            LocalDate
                .of(year, 1, 1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
        toMsExclusive =
            LocalDate
                .of(year + 1, 1, 1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
    )

private fun DatePreset.range(nowMs: Long): DateRange? =
    when (this) {
        DatePreset.LAST_7_DAYS -> DateRange(nowMs - 7 * DAY_MS, nowMs + DAY_MS)
        DatePreset.LAST_30_DAYS -> DateRange(nowMs - 30 * DAY_MS, nowMs + DAY_MS)
        DatePreset.THIS_YEAR -> yearRange(currentYearUtc(nowMs))
        DatePreset.LAST_YEAR -> yearRange(currentYearUtc(nowMs) - 1)
        DatePreset.CUSTOM -> null
    }

private fun currentYearUtc(nowMs: Long): Int = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).year

private const val DAY_MS = 24L * 60L * 60L * 1_000L
