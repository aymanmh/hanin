/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeDescriptors
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeEmbedder
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeModelEngine
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorIndex
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorSearch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SearchPhotosTest {
    @Test
    fun nameMatchesComeFirstAreCappedAndAreNotRepeatedInTheSemanticList() =
        runTest {
            val env = Environment()
            (1L..25L).forEach { id ->
                env.search.seed(photo(id, name = "beach_$id.jpg"), score = 1f - id * 0.01f)
            }

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertEquals(20, result.nameMatches.size)
            assertEquals((25L downTo 6L).map { MediaId(it) }, result.nameMatches)
            assertTrue(result.semantic.none { it.id in result.nameMatches })
            assertEquals(
                result.nameMatches.toSet(),
                env.search.topKCalls
                    .single()
                    .exclude,
            )
            assertEquals(
                20,
                env.search.nameMatchCalls
                    .single()
                    .cap,
            )
        }

    @Test
    fun semanticResultsBelowTheMinimumScoreAreHidden() =
        runTest {
            val env = Environment()
            env.search.seed(photo(1, name = "sunset_1.jpg"), score = 0.90f)
            env.search.seed(photo(2, name = "sunset_2.jpg"), score = 0.60f)
            env.search.seed(photo(3, name = "sunset_3.jpg"), score = 0.5999f)

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertEquals(listOf(MediaId(1), MediaId(2)), result.semantic.map { it.id })
        }

    @Test
    fun allResultsBelowTheMinimumMakeTheSemanticListEmpty() =
        runTest {
            val env = Environment()
            env.search.seed(photo(1, name = "sunset_1.jpg"), score = 0.40f)
            env.search.seed(photo(2, name = "sunset_2.jpg"), score = 0.20f)

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertTrue(result.semantic.isEmpty())
            assertNull(result.dividerIndex)
        }

    @Test
    fun findSimilarDoesNotApplyTheMinimumScore() =
        runTest {
            val env = Environment()
            env.index.seed(indexedPhoto(1))
            env.search.seed(photo(1), score = 0.80f)
            env.search.seed(photo(2), score = 0.20f)

            val result = env.searchPhotos(SearchInput.Similar(MediaId(1)), SearchFilters())

            assertEquals(listOf(MediaId(2)), result.semantic.map { it.id })
        }

    @Test
    fun filtersApplyToNameMatchesAndSemanticResults() =
        runTest {
            val env = Environment()
            env.search.seed(photo(1, bucketId = 1, dateTakenMs = 10_000, name = "beach_1.jpg"), score = 0.9f)
            env.search.seed(photo(2, bucketId = 2, dateTakenMs = 20_000, name = "beach_2.jpg"), score = 0.8f)
            env.search.seed(photo(3, bucketId = 2, dateTakenMs = 30_000, name = "sunset_3.jpg"), score = 0.7f)
            val filters = SearchFilters(dateRange = DateRange(15_000, 40_000), bucketIds = setOf(2))

            val result = env.searchPhotos(SearchInput.Text("beach"), filters)

            assertEquals(listOf(MediaId(2)), result.nameMatches)
            assertEquals(listOf(MediaId(3)), result.semantic.map { it.id })
            assertEquals(
                filters,
                env.search.nameMatchCalls
                    .single()
                    .filters,
            )
            assertEquals(
                filters,
                env.search.topKCalls
                    .single()
                    .filters,
            )
        }

    @Test
    fun theDividerCoversSemanticScoresOnly() =
        runTest {
            val env = Environment()
            env.search.seed(photo(9, name = "beach_9.jpg"), score = 0.95f)
            listOf(0.82f, 0.75f, 0.74f, 0.70f).forEachIndexed { index, score ->
                env.search.seed(photo(index + 1L, name = "x_${index + 1}.jpg"), score)
            }

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertEquals(listOf(MediaId(9)), result.nameMatches)
            assertEquals(3, result.dividerIndex)
        }

    @Test
    fun similarUsesTheStoredVectorWithoutTheEmbedderAndExcludesTheSource() =
        runTest {
            val env = Environment()
            env.index.seed(indexedPhoto(1))
            env.search.seed(photo(1), score = 0.8f)
            env.search.seed(photo(2), score = 0.7f)
            env.search.seed(photo(3), score = 0.6f)

            val result = env.searchPhotos(SearchInput.Similar(MediaId(1)), SearchFilters())

            assertTrue(env.engine.useCalls.isEmpty())
            assertEquals(0, env.embedder.embedCalls)
            assertEquals(0, env.embedder.texts.size)
            assertTrue(result.semantic.none { it.id == MediaId(1) })
            assertEquals(listOf(MediaId(2), MediaId(3)), result.semantic.map { it.id })
            assertTrue(result.nameMatches.isEmpty())
            assertNull(result.yearSuggestion)
            assertEquals(
                setOf(MediaId(1)),
                env.search.topKCalls
                    .single()
                    .exclude,
            )
        }

    @Test
    fun anIndexKeyThatDiffersFromTheEngineKeyIsRefused() =
        runTest {
            val env = Environment()
            env.index.metadataValue = metadata(visionTokens = 140)

            try {
                env.searchPhotos(SearchInput.Text("beach"), SearchFilters())
                fail("expected IndexMismatchException")
            } catch (expected: IndexMismatchException) {
                assertEquals(FakeDescriptors.forTokens(70).indexKey, expected.engineKey)
                assertEquals(FakeDescriptors.forTokens(140).indexKey, expected.indexKey)
            }
            assertTrue(env.search.nameMatchCalls.isEmpty())
            assertTrue(env.search.topKCalls.isEmpty())
        }

    @Test
    fun theYearSuggestionIsReturnedButNotApplied() =
        runTest {
            val env = Environment()

            val result = env.searchPhotos(SearchInput.Text("beach 2023"), SearchFilters())

            assertEquals(2023, result.yearSuggestion?.year)
            assertEquals("beach", result.yearSuggestion?.queryWithoutYear)
            assertEquals(listOf("beach 2023"), env.embedder.texts)
        }

    @Test
    fun indexedFractionIsIndexedOverEligible() =
        runTest {
            val env = Environment()
            env.index.seed(indexedPhoto(1))
            env.index.seed(indexedPhoto(2))
            env.index.seed(indexedPhoto(3))
            env.runStore.eligible = 10

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertEquals(0.3f, result.indexedFraction, 1e-6f)
        }

    @Test
    fun aNullMetadataRowReturnsAnEmptyResult() =
        runTest {
            val env = Environment()
            env.index.metadataValue = null

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertTrue(result.nameMatches.isEmpty())
            assertTrue(result.semantic.isEmpty())
            assertNull(result.dividerIndex)
            assertNull(result.yearSuggestion)
            assertEquals(0f, result.indexedFraction)
            assertTrue(env.engine.useCalls.isEmpty())
            assertTrue(env.search.topKCalls.isEmpty())
        }

    @Test
    fun theUseCaseHasNoSearchHistoryDependency() {
        val parameterTypes =
            SearchPhotos::class.java.declaredConstructors.flatMap { it.parameterTypes.toList() }

        assertFalse(parameterTypes.contains(SearchHistory::class.java))
    }

    @Test
    fun anEmptyEligibleCountMeansFullyIndexed() =
        runTest {
            val env = Environment()
            env.runStore.eligible = 0

            val result = env.searchPhotos(SearchInput.Text("beach"), SearchFilters())

            assertEquals(1f, result.indexedFraction)
        }

    private class Environment {
        val settings = FakeSettingsRepository()
        val index = FakeVectorIndex()
        val runStore = FakeIndexRunStore()
        val search = FakeVectorSearch()
        val embedder = FakeEmbedder(BackendKind.CPU, FakeDescriptors.forTokens(70))
        val engine = FakeModelEngine(embedder)
        val scoring =
            object : ScoringConfigProvider {
                override fun forIndex(indexKey: String): ScoringConfig = ScoringConfig.DEFAULT
            }
        val useCase = SearchPhotos(engine, index, search, runStore, settings, scoring)

        init {
            index.metadataValue = metadata(visionTokens = 70)
        }

        suspend fun searchPhotos(
            input: SearchInput,
            filters: SearchFilters,
        ): SearchResult = useCase(input, filters)
    }
}

private fun metadata(visionTokens: Int): IndexMetadata = IndexMetadata.from(FakeDescriptors.forTokens(visionTokens), createdAtMs = 1_000)

private fun photo(
    id: Long,
    bucketId: Long = 1,
    dateTakenMs: Long = id * 1_000,
    name: String = "photo_$id.jpg",
): MediaItem =
    MediaItem(
        id = MediaId(id),
        kind = MediaKind.PHOTO,
        volume = "external_primary",
        displayName = name,
        bucketId = bucketId,
        bucketName = "Camera",
        dateTakenMs = dateTakenMs,
        generationModified = 1,
        mimeType = "image/jpeg",
        sizeBytes = 100,
        width = 100,
        height = 100,
        durationMs = 0,
    )
