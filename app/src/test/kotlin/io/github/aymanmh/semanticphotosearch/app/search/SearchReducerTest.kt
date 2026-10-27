/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.search

import io.github.aymanmh.semanticphotosearch.domain.DateRange
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.SearchResult
import io.github.aymanmh.semanticphotosearch.domain.YearSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun resultsRevisionIncrementsOnSearchStartedAndOnNothingElse() {
        val start =
            SearchUiState(
                query = "beach",
                resultsRevision = 3,
                selectedIds = setOf(MediaId(1)),
                yearSuggestion = YearSuggestion(2023, "beach"),
            )

        assertEquals(4L, reduce(start, SearchEvent.SearchStarted).resultsRevision)

        val others =
            listOf(
                SearchEvent.QueryChanged("sunset"),
                SearchEvent.QueryCleared,
                SearchEvent.BackToHome,
                SearchEvent.RecentSearchTapped("holiday"),
                SearchEvent.FindSimilarStarted(SimilarSource(id = MediaId(2), photo = null)),
                SearchEvent.SearchSucceeded(emptyResult(), emptyMap(), emptySet()),
                SearchEvent.SearchFailed(SearchError.Failure),
                SearchEvent.SearchSubmitted,
                SearchEvent.ResultOpened,
                SearchEvent.DatePresetSelected(DatePreset.LAST_7_DAYS, 1_000L),
                SearchEvent.DatePresetSelected(DatePreset.CUSTOM, 1_000L),
                SearchEvent.CustomDateSelected(0L, 1_000L),
                SearchEvent.DateCleared,
                SearchEvent.FolderToggled(7L),
                SearchEvent.FoldersCleared,
                SearchEvent.YearSuggestionApplied,
                SearchEvent.SelectionToggled(MediaId(1)),
                SearchEvent.SelectionCleared,
            )
        for (event in others) {
            assertEquals("$event changed the results revision", 3L, reduce(start, event).resultsRevision)
        }
    }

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
            filters = SearchFilters(dateRange = DateRange(1_000, 2_000), bucketIds = setOf(7L)),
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
