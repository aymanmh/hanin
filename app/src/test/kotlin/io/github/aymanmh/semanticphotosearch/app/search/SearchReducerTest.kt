/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.app.viewer.ViewerItem
import io.github.aymanmh.semanticphotosearch.app.viewer.ViewerPaging
import io.github.aymanmh.semanticphotosearch.domain.DateRange
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.NameMatch
import io.github.aymanmh.semanticphotosearch.domain.ScoredItem
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.SearchInput
import io.github.aymanmh.semanticphotosearch.domain.SearchResult
import io.github.aymanmh.semanticphotosearch.domain.YearSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-UI 1–5: the pure search-screen rules (patch 6.1). */
class SearchReducerTest {
    @Test
    fun uUi1FiltersPersistWhileTheQueryIsEditedOrRetyped() {
        val start = filteredState()

        val edited = reduce(start, SearchEvent.QueryChanged("beach sunset"))
        assertEquals(start.filters, edited.filters)
        assertEquals(DatePreset.CUSTOM, edited.datePreset)

        val retyped = reduce(edited, SearchEvent.QueryChanged("beach"))
        assertEquals(start.filters, retyped.filters)
        assertEquals(DatePreset.CUSTOM, retyped.datePreset)
    }

    @Test
    fun uUi2FiltersResetOnClearBackRecentSearchAndFindSimilar() {
        val cleared = reduce(filteredState(), SearchEvent.QueryCleared)
        assertEquals(SearchFilters(), cleared.filters)
        assertNull(cleared.datePreset)
        assertEquals("", cleared.query)

        val back = reduce(filteredState(), SearchEvent.BackToHome)
        assertEquals(SearchFilters(), back.filters)
        assertNull(back.datePreset)

        val recent = reduce(filteredState(), SearchEvent.RecentSearchTapped("holiday"))
        assertEquals(SearchFilters(), recent.filters)
        assertNull(recent.datePreset)
        assertEquals("holiday", recent.query)

        val similar =
            reduce(
                filteredState(),
                SearchEvent.FindSimilarStarted(SimilarSource(id = MediaId(3), photo = null)),
            )
        assertEquals(SearchFilters(), similar.filters)
        assertNull(similar.datePreset)
        assertEquals(MediaId(3), similar.similarSource?.id)
    }

    @Test
    fun uUi3BackIsHandledOnlyForAQueryASimilarChipOrAFilter() {
        assertFalse(SearchReducer.backHandled(SearchUiState()))
        assertFalse(SearchReducer.backHandled(SearchUiState(query = "   ", searched = true)))
        assertTrue(SearchReducer.backHandled(SearchUiState(query = "beach")))
        assertTrue(
            SearchReducer.backHandled(
                SearchUiState(similarSource = SimilarSource(id = MediaId(1), photo = null)),
            ),
        )
        assertTrue(
            SearchReducer.backHandled(
                SearchUiState(filters = SearchFilters(bucketIds = setOf(1L))),
            ),
        )
        assertTrue(
            SearchReducer.backHandled(
                SearchUiState(filters = SearchFilters(dateRange = DateRange(1_000, 2_000))),
            ),
        )
    }

    @Test
    fun uUi4HistoryIsSavedOnSubmitAndOpenOnlyForTextSearches() {
        val text = filteredState(query = "  beach  ")

        assertEquals(
            listOf(SearchEffect.SaveHistory("beach")),
            reduction(text, SearchEvent.SearchSubmitted).effects,
        )
        assertEquals(
            listOf(SearchEffect.SaveHistory("beach")),
            reduction(text, SearchEvent.ResultOpened).effects,
        )
        assertTrue(reduction(text, SearchEvent.QueryChanged("beach")).effects.isEmpty())

        val similar =
            filteredState(query = "beach")
                .copy(similarSource = SimilarSource(id = MediaId(1), photo = null))
        assertTrue(reduction(similar, SearchEvent.SearchSubmitted).effects.isEmpty())
        assertTrue(reduction(similar, SearchEvent.ResultOpened).effects.isEmpty())

        assertTrue(
            reduction(SearchUiState(query = "   "), SearchEvent.SearchSubmitted).effects.isEmpty(),
        )
    }

    @Test
    fun uUi5AYearOnlyQueryHasNoChipAndOtherSuggestionsRemain() {
        val yearOnly =
            SearchResult(
                nameMatches = emptyList(),
                semantic = emptyList(),
                dividerIndex = null,
                yearSuggestion = YearSuggestion(2023, ""),
                indexedFraction = 0f,
            )
        val hidden =
            reduce(
                SearchUiState(query = "2023"),
                SearchEvent.SearchSucceeded(yearOnly, emptyMap(), emptySet()),
            )
        assertNull(hidden.yearSuggestion)

        val retained =
            reduce(
                SearchUiState(query = "beach 2023"),
                SearchEvent.SearchSucceeded(
                    yearOnly.copy(yearSuggestion = YearSuggestion(2023, "beach")),
                    emptyMap(),
                    emptySet(),
                ),
            )
        assertEquals(YearSuggestion(2023, "beach"), retained.yearSuggestion)
    }

    @Test
    fun uUi5TappingTheChipRemovesTheYearAndAppliesTheRange() {
        val start =
            SearchUiState(
                query = "beach 2023",
                yearSuggestion = YearSuggestion(2023, "beach"),
                filters = SearchFilters(bucketIds = setOf(7L)),
            )

        val after = reduce(start, SearchEvent.YearSuggestionApplied)

        assertEquals("beach", after.query)
        assertEquals(setOf(7L), after.filters.bucketIds)
        assertEquals(yearRange(2023), after.filters.dateRange)
        assertEquals(DatePreset.CUSTOM, after.datePreset)
        assertNull(after.yearSuggestion)
    }

    @Test
    fun resultsRevisionIncrementsOnSearchStartedAndTheAppliedRevisionOnSuccess() {
        val start =
            SearchUiState(
                query = "beach",
                resultsRevision = 3,
                appliedResultsRevision = 3,
                selectedIds = setOf(MediaId(1)),
                yearSuggestion = YearSuggestion(2023, "beach"),
            )

        val started = reduce(start, SearchEvent.SearchStarted)
        assertEquals(4L, started.resultsRevision)
        assertEquals(3L, started.appliedResultsRevision)

        val succeeded = reduce(started, SearchEvent.SearchSucceeded(emptyResult(), emptyMap(), emptySet()))
        assertEquals(4L, succeeded.resultsRevision)
        assertEquals(4L, succeeded.appliedResultsRevision)

        // Re-emitting/recomposing the same result set must not move the grid.
        assertEquals(
            4L,
            reduce(succeeded, SearchEvent.PhotosReloaded(emptyMap())).appliedResultsRevision,
        )

        val others =
            listOf(
                SearchEvent.QueryChanged("sunset"),
                SearchEvent.QueryCleared,
                SearchEvent.BackToHome,
                SearchEvent.RecentSearchTapped("holiday"),
                SearchEvent.FindSimilarStarted(SimilarSource(id = MediaId(2), photo = null)),
                SearchEvent.SearchFailed(SearchError.Failure),
                SearchEvent.SearchSubmitted,
                SearchEvent.ResultOpened,
                SearchEvent.DatePresetSelected(DatePreset.LAST_7_DAYS, 1_000L),
                SearchEvent.DatePresetSelected(DatePreset.CUSTOM, 1_000L),
                SearchEvent.CustomDateSelected(0L, 1_000L),
                SearchEvent.DateCleared,
                SearchEvent.FolderToggled(7L),
                SearchEvent.FoldersCleared,
                SearchEvent.KindFilterSelected(MediaKind.VIDEO),
                SearchEvent.YearSuggestionApplied,
                SearchEvent.SelectionToggled(MediaId(1)),
                SearchEvent.SelectionCleared,
            )
        for (event in others) {
            assertEquals("$event changed the results revision", 3L, reduce(start, event).resultsRevision)
            assertEquals(
                "$event changed the applied results revision",
                3L,
                reduce(start, event).appliedResultsRevision,
            )
        }
    }

    @Test
    fun aResultRowTheCatalogCannotOpenIsNeverSurfaced() {
        val photos = mapOf(MediaId(1) to photo(1))
        val result =
            SearchResult(
                nameMatches = listOf(NameMatch(MediaId(1), MediaKind.PHOTO), NameMatch(MediaId(2), MediaKind.PHOTO)),
                semantic =
                    listOf(
                        ScoredItem(MediaId(2), MediaKind.PHOTO, 0.9f, frameMs = null),
                        ScoredItem(MediaId(1), MediaKind.PHOTO, 0.5f, frameMs = null),
                    ),
                dividerIndex = null,
                yearSuggestion = null,
                indexedFraction = 1f,
            )

        val state = reduce(SearchUiState(query = "beach"), SearchEvent.SearchSucceeded(result, photos, photos.keys))

        assertEquals(listOf(MediaId(1)), state.nameMatches.map { it.id })
        assertEquals(listOf(MediaId(1)), state.semantic.map { it.id })
    }

    @Test
    fun aResultFromAnExcludedFolderIsNotSurfacedWhileItsVectorRemains() {
        val photos =
            mapOf(
                MediaId(1) to photo(1, bucketId = 10),
                MediaId(2) to photo(2, bucketId = 20),
            )
        val result =
            SearchResult(
                nameMatches = listOf(NameMatch(MediaId(1), MediaKind.PHOTO)),
                semantic = listOf(ScoredItem(MediaId(2), MediaKind.PHOTO, 0.9f, frameMs = null)),
                dividerIndex = null,
                yearSuggestion = null,
                indexedFraction = 1f,
            )

        val state =
            reduce(
                SearchUiState(query = "beach"),
                SearchEvent.SearchSucceeded(result, photos, photos.keys, excludedBucketIds = setOf(20L)),
            )

        assertEquals(listOf(MediaId(1)), state.nameMatches.map { it.id })
        assertTrue(state.semantic.isEmpty())
    }

    @Test
    fun aCatalogReloadRefreshesTheLoadedRowsAndDropsVanishedOnes() {
        val state =
            SearchUiState(
                query = "beach",
                nameMatches =
                    listOf(
                        ResultItem(MediaId(1), photo(1), nameMatch = true, score = null, dimmed = false),
                        ResultItem(MediaId(2), photo(2), nameMatch = true, score = null, dimmed = false),
                    ),
                semantic = listOf(ResultItem(MediaId(3), photo(3), nameMatch = false, score = 0.5f, dimmed = false)),
            )

        val reloaded =
            reduce(
                state,
                SearchEvent.PhotosReloaded(mapOf(MediaId(1) to photo(1, volume = "other"))),
            )

        assertEquals(listOf(MediaId(1)), reloaded.nameMatches.map { it.id })
        assertEquals(
            "other",
            reloaded.nameMatches
                .single()
                .photo
                ?.volume,
        )
        assertTrue(reloaded.semantic.isEmpty())
    }

    @Test
    fun uSearch16AVideoResultTapNavigatesToTheViewerLikeAPhoto() {
        val tapped = video(10, volume = "sdcard")
        val state =
            SearchUiState(
                query = "beach",
                semantic =
                    listOf(
                        ResultItem(
                            id = MediaId(10),
                            photo = tapped,
                            nameMatch = false,
                            score = 0.9f,
                            dimmed = false,
                            kind = MediaKind.VIDEO,
                            frameMs = 5_000,
                        ),
                    ),
            )

        val effects = reduction(state, SearchEvent.ResultTapped(MediaId(10))).effects

        assertEquals(
            listOf(SearchEffect.SaveHistory("beach"), SearchEffect.NavigateToViewer(MediaId(10))),
            effects,
        )
    }

    @Test
    fun uSearch17APhotoResultTapStillNavigatesToTheViewer() {
        val state =
            SearchUiState(
                query = "beach",
                semantic =
                    listOf(
                        ResultItem(
                            id = MediaId(1),
                            photo = photo(1),
                            nameMatch = false,
                            score = 0.9f,
                            dimmed = false,
                        ),
                    ),
            )

        val effects = reduction(state, SearchEvent.ResultTapped(MediaId(1))).effects

        assertEquals(
            listOf(SearchEffect.SaveHistory("beach"), SearchEffect.NavigateToViewer(MediaId(1))),
            effects,
        )
    }

    @Test
    fun uSearch18TheSnapshotHoldsEveryResultItemWithKindAndFrameTime() {
        val items =
            listOf(
                ResultItem(MediaId(10), video(10), false, 0.9f, false, MediaKind.VIDEO, 5_000),
                ResultItem(MediaId(1), photo(1), true, null, false),
                ResultItem(MediaId(11), video(11), false, 0.8f, false, MediaKind.VIDEO, 1_000),
                // A video name match has no matching moment.
                ResultItem(MediaId(12), video(12), true, null, false, MediaKind.VIDEO, null),
                ResultItem(MediaId(2), photo(2), false, 0.7f, false),
                // A duplicate never becomes a duplicate pager key.
                ResultItem(MediaId(10), video(10), false, 0.9f, false, MediaKind.VIDEO, 5_000),
            )

        val snapshot = viewerItems(items)

        assertEquals(
            listOf(
                ViewerItem(MediaId(10), MediaKind.VIDEO, 5_000),
                ViewerItem(MediaId(1), MediaKind.PHOTO, null),
                ViewerItem(MediaId(11), MediaKind.VIDEO, 1_000),
                ViewerItem(MediaId(12), MediaKind.VIDEO, null),
                ViewerItem(MediaId(2), MediaKind.PHOTO, null),
            ),
            snapshot,
        )
        assertEquals(0, ViewerPaging.indexFor(snapshot, snapshot, MediaId(10)))
        assertEquals(1, ViewerPaging.indexFor(snapshot, snapshot, MediaId(1)))
        assertEquals(4, ViewerPaging.indexFor(snapshot, snapshot, MediaId(2)))
    }

    @Test
    fun uSearch19FindSimilarUsesTheOpenedOrEarliestFrameAndNeverANullVideoFrame() {
        val photo = ResultItem(MediaId(1), photo(1), false, 0.9f, false)
        val videoWithMoment = ResultItem(MediaId(10), video(10), false, 0.9f, false, MediaKind.VIDEO, 5_000)
        val videoNameMatch = ResultItem(MediaId(11), video(11), true, null, false, MediaKind.VIDEO, null)

        assertNotNull(resultFindSimilar(photo, indexed = true))
        assertEquals(
            SearchInput.Similar(MediaId(10), 5_000),
            resultFindSimilar(videoWithMoment, indexed = true),
        )
        // A name match with an indexed frame uses its earliest frame (B4).
        assertEquals(
            SearchInput.Similar(MediaId(11), 2_500),
            resultFindSimilar(videoNameMatch, indexed = true, firstFrameMs = 2_500),
        )
        assertNull(resultFindSimilar(videoNameMatch, indexed = true))
        assertNull(resultFindSimilar(photo, indexed = false))
        // The UI never turns a name match into Similar(video, null).
        assertNull(findSimilarInput(MediaKind.VIDEO, MediaId(11), frameMs = null, indexed = true))
    }

    private fun photo(
        id: Long,
        volume: String = "external_primary",
        bucketId: Long = 1,
    ) = MediaItem(
        id = MediaId(id),
        kind = MediaKind.PHOTO,
        volume = volume,
        displayName = "photo_$id.jpg",
        bucketId = bucketId,
        bucketName = "Camera",
        dateTakenMs = id * 1000,
        generationModified = 1,
        mimeType = "image/jpeg",
        sizeBytes = 100,
        width = 100,
        height = 100,
        durationMs = 0,
    )

    private fun video(
        id: Long,
        volume: String = "external_primary",
        bucketId: Long = 1,
    ) = MediaItem(
        id = MediaId(id),
        kind = MediaKind.VIDEO,
        volume = volume,
        displayName = "video_$id.mp4",
        bucketId = bucketId,
        bucketName = "Camera",
        dateTakenMs = id * 1000,
        generationModified = 1,
        mimeType = "video/mp4",
        sizeBytes = 1_000,
        width = 1920,
        height = 1080,
        durationMs = 10_000,
    )

    private fun emptyResult(): SearchResult =
        SearchResult(
            nameMatches = emptyList(),
            semantic = emptyList(),
            dividerIndex = null,
            yearSuggestion = null,
            indexedFraction = 1f,
        )

    private fun filteredState(query: String = "beach"): SearchUiState =
        SearchUiState(
            query = query,
            filters =
                SearchFilters(
                    dateRange = DateRange(1_000, 2_000),
                    bucketIds = setOf(7L),
                    kinds = setOf(MediaKind.VIDEO),
                ),
            datePreset = DatePreset.CUSTOM,
        )

    private fun reduction(
        state: SearchUiState,
        event: SearchEvent,
    ): SearchReduction = SearchReducer.reduce(state, event)

    private fun reduce(
        state: SearchUiState,
        event: SearchEvent,
    ): SearchUiState = reduction(state, event).state
}
