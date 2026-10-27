/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeClock
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeDescriptors
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeEmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexingControl
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeModelEngine
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeModelFiles
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorIndex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-CHANGE: the verify → reset/settings/unload → REINDEX order of `ChangeModel`. */
class ChangeModelTest {
    private val events = mutableListOf<String>()
    private val modelFiles = FakeModelFiles()
    private val factory = FakeEmbedderFactory()
    private val vectorIndex = FakeVectorIndex()
    private val settings = FakeSettingsRepository()
    private val engine = FakeModelEngine(factory.create(BackendKind.CPU, 70))
    private val indexing = FakeIndexingControl(events)
    private val clock = FakeClock(currentMs = 1_000L)
    private val changeModel =
        ChangeModel(
            modelFiles = modelFiles,
            embedderFactory = factory,
            vectorIndex = vectorIndex,
            settings = settings,
            engine = engine,
            indexing = indexing,
            clock = clock,
        )

    init {
        vectorIndex.events = events
        engine.events = events
    }

    @Test
    fun failedVerificationChangesNothing() =
        runTest {
            modelFiles.verifyResult = false

            val error = runCatching { changeModel(140) }.exceptionOrNull()

            assertTrue(error is ModelVerificationException)
            assertTrue(vectorIndex.resetCalls.isEmpty())
            assertEquals(AppSettings(), settings.settings.first())
            assertTrue(indexing.requests.isEmpty())
            assertTrue(events.isEmpty())
        }

    @Test
    fun changingTokensUpdatesSettingsThroughTheUseCase() =
        runTest {
            changeModel(140)

            assertEquals(140, settings.settings.first().visionTokens)
            assertEquals(1, modelFiles.verifyCalls)
            assertEquals(1, vectorIndex.resetCalls.size)
            val metadata = vectorIndex.resetCalls.single()
            assertEquals(140, metadata.visionTokens)
            assertEquals(FakeDescriptors.forTokens(140).indexKey, metadata.indexKey)
            assertEquals(1_000L, metadata.createdAtMs)
        }

    @Test
    fun resetRunsInsideWithIndexingStoppedAndNoOldBudgetUpsertFollows() =
        runTest {
            var resetInsideStop = false
            vectorIndex.onResetFor = { resetInsideStop = indexing.stopDepth > 0 }

            changeModel(140)

            assertTrue(resetInsideStop)
            assertTrue(vectorIndex.upsertCalls.isEmpty())
        }

    @Test
    fun engineIsUnloadedBeforeReindexIsRequested() =
        runTest {
            changeModel(140)

            assertEquals(
                listOf("stop:start", "reset", "unload", "stop:end", "request:REINDEX"),
                events,
            )
            assertFalse(indexing.stopDepth > 0)
        }
}
