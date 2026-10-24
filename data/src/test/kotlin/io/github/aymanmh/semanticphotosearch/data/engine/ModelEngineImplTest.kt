/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.engine

import app.cash.turbine.test
import io.github.aymanmh.semanticphotosearch.data.fake.FakeEmbedderFactory
import io.github.aymanmh.semanticphotosearch.data.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.EmbedderLoadException
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelEngineImplTest {
    @Test
    fun firstUseLoadsPreferredBackend() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())
            val gate = CompletableDeferred<Unit>()
            factory.loadGate = gate

            engine.state.test {
                assertEquals(EngineState.Unloaded, awaitItem())
                val useJob = launch { engine.use(Engine.UI, BackendKind.GPU) { } }
                assertEquals(EngineState.Loading(BackendKind.GPU), awaitItem())
                gate.complete(Unit)
                useJob.join()
                assertEquals(EngineState.Ready(BackendKind.GPU, setOf(Engine.UI)), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun concurrentUsesRunTogether() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())
            engine.use(Engine.UI, BackendKind.GPU) { }

            val started = Channel<Unit>(2)
            val release = CompletableDeferred<Unit>()
            val first =
                launch {
                    engine.use(Engine.INDEXER, BackendKind.GPU) {
                        started.send(Unit)
                        release.await()
                    }
                }
            val second =
                launch {
                    engine.use(Engine.INDEXER, BackendKind.GPU) {
                        started.send(Unit)
                        release.await()
                    }
                }

            withTimeout(2_000) {
                started.receive()
                started.receive()
            }

            release.complete(Unit)
            first.join()
            second.join()
        }

    @Test
    fun switchToWaitsForInFlightCalls() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())
            engine.use(Engine.UI, BackendKind.GPU) { }
            val old = factory.created.single()

            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val useJob =
                launch {
                    engine.use(Engine.INDEXER, BackendKind.GPU) {
                        started.complete(Unit)
                        release.await()
                    }
                }
            started.await()

            val switchJob = launch { engine.switchTo(BackendKind.CPU) }
            runCurrent()
            assertEquals(0, old.closeCalls)
            assertEquals(1, factory.created.size)

            release.complete(Unit)
            switchJob.join()
            useJob.join()

            assertEquals(1, old.closeCalls)
            assertEquals(2, factory.created.size)
            assertEquals(BackendKind.CPU, factory.created[1].backend)
        }

    @Test
    fun loadedBackendServesAnotherPreferredBackend() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())
            engine.use(Engine.INDEXER, BackendKind.GPU) { }

            val backend = engine.use(Engine.UI, BackendKind.CPU) { it.backend }

            assertEquals(BackendKind.GPU, backend)
        }

    @Test
    fun releaseUnloadsOnlyWhenNobodyUsesTheEngine() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())
            engine.use(Engine.INDEXER, BackendKind.GPU) { }
            engine.use(Engine.UI, BackendKind.GPU) { }
            val embedder = factory.created.single()

            engine.release(Engine.UI)
            assertEquals(0, embedder.closeCalls)
            assertTrue(engine.state.value is EngineState.Ready)

            engine.release(Engine.INDEXER)
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { engine.state.first { it is EngineState.Unloaded } }
            }
            assertEquals(1, embedder.closeCalls)
        }

    @Test
    fun uEng9AUserReAddedBeforeThePendingUnloadGetsTheLeaseKeepsTheEngineLoaded() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository(), scope = this)
            engine.use(Engine.UI, BackendKind.CPU) { }
            val embedder = factory.created.single()

            engine.release(Engine.UI)
            // The unload is queued on the test scope; re-add the user before it acquires the lease.
            engine.use(Engine.UI, BackendKind.CPU) { }
            advanceUntilIdle()

            assertEquals(0, embedder.closeCalls)
            assertTrue(engine.state.value is EngineState.Ready)

            // Without a re-added user the same path unloads.
            engine.release(Engine.UI)
            advanceUntilIdle()

            assertEquals(1, embedder.closeCalls)
            assertTrue(engine.state.value is EngineState.Unloaded)
        }

    @Test
    fun loadFailureSetsFailedStateAndClosesTheHalfBuiltEmbedder() =
        runTest {
            val factory = FakeEmbedderFactory()
            factory.loadFailure = EmbedderLoadException("boom", null)
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())

            val failure =
                try {
                    engine.use(Engine.UI, BackendKind.GPU) { }
                    null
                } catch (t: Throwable) {
                    t
                }

            assertTrue(failure is EmbedderLoadException)
            assertTrue(engine.state.value is EngineState.Failed)
            assertEquals(1, factory.created.single().closeCalls)
        }

    @Test
    fun unloadWaitsForInFlightCallsAndKeepsUsers() =
        runTest {
            val factory = FakeEmbedderFactory()
            val engine = ModelEngineImpl(factory, FakeSettingsRepository())
            engine.use(Engine.UI, BackendKind.GPU) { }
            val first = factory.created.single()

            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val useJob =
                launch {
                    engine.use(Engine.INDEXER, BackendKind.GPU) {
                        started.complete(Unit)
                        release.await()
                    }
                }
            started.await()

            val unloadJob = launch { engine.unload() }
            runCurrent()
            assertEquals(0, first.closeCalls)

            release.complete(Unit)
            useJob.join()
            unloadJob.join()

            assertEquals(1, first.closeCalls)
            assertTrue(engine.state.value is EngineState.Unloaded)

            engine.use(Engine.UI, BackendKind.GPU) { }
            assertEquals(2, factory.created.size)
            assertTrue(engine.state.value is EngineState.Ready)
        }

    @Test
    fun eachLoadReadsTheCurrentVisionTokens() =
        runTest {
            val factory = FakeEmbedderFactory()
            val settings = FakeSettingsRepository()
            val engine = ModelEngineImpl(factory, settings)

            engine.use(Engine.UI, BackendKind.GPU) { }
            engine.unload()
            settings.update { it.copy(visionTokens = 140) }
            engine.use(Engine.UI, BackendKind.CPU) { }

            assertEquals(70, factory.created[0].visionTokens)
            assertEquals(140, factory.created[1].visionTokens)
        }
}
