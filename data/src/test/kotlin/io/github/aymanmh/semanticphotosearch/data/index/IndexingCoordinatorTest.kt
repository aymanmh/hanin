/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.SetUserPaused
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

class IndexingCoordinatorTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aSecondTriggerWhileARunIsActiveIsDropped() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            val firstRunStarted = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                firstRunStarted.complete(Unit)
                suspended(call.backend)
            }
            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            withTimeout(5_000) { firstRunStarted.await() }

            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            assertEquals(1, h.runner.calls.size)
            h.coordinator.withIndexingStopped { }
        }

    @Test
    fun firstIndexPreemptsACpuUpdateAtTheNextPhoto() =
        runBlocking {
            val h = harness()
            h.runner.pending = 5
            val updateStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
            val updateCancelled =
                java.util.concurrent.atomic
                    .AtomicBoolean(false)
            h.runner.runFactory = { call ->
                if (call.trigger == IndexTrigger.APP_OPEN) {
                    flow {
                        emit(indexingProgress(BackendKind.CPU))
                        updateStarted.complete(Unit)
                        try {
                            awaitCancellation()
                        } finally {
                            updateCancelled.set(true)
                        }
                    }
                } else {
                    flowOf(done(call.backend))
                }
            }

            h.coordinator.request(IndexTrigger.APP_OPEN)
            h.coordinator.state.firstActive()
            updateStarted.await()
            assertFalse(h.runStore.bulkIndexInProgress.first())
            assertEquals(
                BackendKind.CPU,
                h.runner.calls
                    .single()
                    .backend,
            )

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertTrue(updateCancelled.get())
            assertEquals(
                listOf(
                    RunCall(IndexTrigger.APP_OPEN, BackendKind.CPU),
                    RunCall(IndexTrigger.FIRST_INDEX, BackendKind.GPU),
                ),
                h.runner.calls,
            )
        }

    @Test
    fun anUpdatePlanOverFiveHundredRequestsTheServiceInsteadOfRunningOnCpu() =
        runBlocking {
            val h = harness()
            h.runner.pending = 501

            h.coordinator.request(IndexTrigger.PERIODIC)

            assertEquals(IndexTrigger.PERIODIC, h.serviceStarter.awaitStart())
            assertTrue(h.runner.calls.isEmpty())
        }

    @Test
    fun aFirstIndexRequestStartsTheService() =
        runBlocking {
            val h = harness()

            h.coordinator.request(IndexTrigger.FIRST_INDEX)

            assertEquals(IndexTrigger.FIRST_INDEX, h.serviceStarter.awaitStart())
            assertTrue(h.runner.calls.isEmpty())
        }

    @Test
    fun aPeriodicEscalationWithoutTheBatteryExemptionIsPostponed() =
        runBlocking {
            val h = harness()
            h.runner.pending = 501
            h.serviceStarter.canStart = false

            h.coordinator.request(IndexTrigger.PERIODIC)

            withTimeout(5_000) {
                h.coordinator.state.first { it.escalationPostponed }
            }
            assertTrue(
                h.serviceStarter.starts.value
                    .isEmpty(),
            )
            assertTrue(h.runner.calls.isEmpty())
        }

    @Test
    fun aPendingBulkRunOnAppOpenRequestsTheService() =
        runBlocking {
            val h = harness()
            h.runStore.setBulk(true)

            h.coordinator.request(IndexTrigger.APP_OPEN)

            assertEquals(IndexTrigger.APP_OPEN, h.serviceStarter.awaitStart())
            assertTrue(h.runner.calls.isEmpty())
            assertEquals(0, h.runner.pendingCalls)
        }

    @Test
    fun scopeCancellationMidRunLeavesTheBulkFlagTrue() =
        runBlocking {
            val h = harness()
            val runStarted = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    runStarted.complete(Unit)
                    awaitCancellation()
                }
            }
            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            runStarted.await()
            assertTrue(h.runStore.bulkIndexInProgress.first())

            h.coordinator.scope.cancel()

            withTimeout(5_000) {
                h.coordinator.state.first { !it.active }
            }
            assertTrue(h.runStore.bulkIndexInProgress.first())
        }

    @Test
    fun anAbortedServiceRunClearsTheBulkFlag() =
        runBlocking {
            val h = harness()
            h.runner.runFactory = { call ->
                flowOf(aborted(call.backend, AbortReason.NO_PERMISSION))
            }
            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertFalse(h.runStore.bulkIndexInProgress.first())
        }

    @Test
    fun aCompletedServiceRunClearsTheBulkFlag() =
        runBlocking {
            val h = harness()
            h.runner.runFactory = { call -> flowOf(done(call.backend)) }
            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertFalse(h.runStore.bulkIndexInProgress.first())
        }

    @Test
    fun userPausedSurvivesARecreatedCoordinator() =
        runBlocking {
            val h = harness()
            h.coordinator.setUserPaused(true)
            assertTrue(withTimeout(5_000) { h.runStore.userPaused.firstTrue() })

            val recreated = harness(runStore = h.runStore)
            assertTrue(withTimeout(5_000) { recreated.coordinator.userPaused.firstTrue() })
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun withIndexingStoppedCancelsTheRunAndDropsTriggersWhileItRuns() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            val firstRunStarted = CompletableDeferred<Unit>()
            val secondRunStarted = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                when (h.runner.calls.size) {
                    1 -> firstRunStarted.complete(Unit)
                    2 -> secondRunStarted.complete(Unit)
                }
                suspended(call.backend)
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            withTimeout(5_000) { firstRunStarted.await() }

            var callsDuringStop = 0
            h.coordinator.withIndexingStopped {
                assertFalse(h.coordinator.state.value.active)
                h.coordinator.request(IndexTrigger.APP_OPEN)
                runCurrent()
                callsDuringStop = h.runner.calls.size
            }

            assertEquals(1, callsDuringStop)

            h.coordinator.request(IndexTrigger.PERIODIC)
            h.coordinator.state.firstActive()
            withTimeout(5_000) { secondRunStarted.await() }
            assertEquals(2, h.runner.calls.size)
            h.coordinator.withIndexingStopped { }
        }

    @Test
    fun anAutoGpuEngineFailureIsRepeatedOnCpu() =
        runBlocking {
            val h = harness()
            h.runner.runFactory = { call ->
                if (call.backend == BackendKind.GPU) {
                    flowOf(aborted(BackendKind.GPU, AbortReason.ENGINE_FAILED))
                } else {
                    flowOf(done(BackendKind.CPU))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertEquals(
                listOf(
                    RunCall(IndexTrigger.FIRST_INDEX, BackendKind.GPU),
                    RunCall(IndexTrigger.FIRST_INDEX, BackendKind.CPU),
                ),
                h.runner.calls,
            )
            assertTrue(h.coordinator.state.value.usingCpuFallback)
            assertEquals(
                IndexPhase.DONE,
                h.coordinator.progress.value
                    ?.phase,
            )
        }

    @Test
    fun aGpuRunSwitchesToCpuWhenTheUiUsesTheEngine() =
        runBlocking {
            val h = harness()
            h.engine.setUiUser()
            h.runner.runFactory = { call -> flowOf(done(call.backend)) }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertEquals(
                IndexPhase.DONE,
                h.coordinator.progress.value
                    ?.phase,
            )
            assertEquals(listOf(BackendKind.CPU), h.engine.switched)
            assertTrue(Engine.INDEXER !in h.engine.released)
        }

    @Test
    fun uCoord12AGpuRunSwitchesTheCpuUiPreloadToGpuBeforeTheFirstEmbed() =
        runBlocking {
            val h = harness()
            h.engine.setUiUser(BackendKind.CPU)
            val atRunStart = CompletableDeferred<Pair<EngineState, List<BackendKind>>>()
            val embeddedBackend = CompletableDeferred<BackendKind>()
            h.runner.runFactory = { call ->
                flow {
                    atRunStart.complete(h.engine.state.value to h.engine.switched.toList())
                    var usedBackend = call.backend
                    h.engine.use(Engine.INDEXER, call.backend) { embedder ->
                        usedBackend = embedder.backend
                        embeddedBackend.complete(embedder.backend)
                    }
                    emit(indexingProgress(usedBackend, done = 1, total = 1))
                    emit(done(usedBackend))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            val (stateAtRun, switchedAtRun) = withTimeout(5_000) { atRunStart.await() }
            assertEquals(listOf(BackendKind.GPU), switchedAtRun)
            assertEquals(EngineState.Ready(BackendKind.GPU, setOf(Engine.UI)), stateAtRun)
            assertEquals(BackendKind.GPU, withTimeout(5_000) { embeddedBackend.await() })
            assertEquals(
                BackendKind.GPU,
                h.coordinator.progress.value
                    ?.backend,
            )
            assertEquals(
                BackendKind.GPU,
                h.diagnostics.recorded
                    .last()
                    .backend,
            )
            // End of run: the existing SWITCHING_BACKEND rule moves the UI back to CPU.
            assertEquals(listOf(BackendKind.GPU, BackendKind.CPU), h.engine.switched)
        }

    @Test
    fun uCoord12BGpuRunSwitchesWhileTheCpuPreloadIsStillLoading() =
        runBlocking {
            val h = harness()
            h.engine.setLoading(BackendKind.CPU)
            val atRunStart = CompletableDeferred<Pair<EngineState, List<BackendKind>>>()
            val embeddedBackend = CompletableDeferred<BackendKind>()
            h.runner.runFactory = { call ->
                flow {
                    atRunStart.complete(h.engine.state.value to h.engine.switched.toList())
                    var usedBackend = call.backend
                    h.engine.use(Engine.INDEXER, call.backend) { embedder ->
                        usedBackend = embedder.backend
                        embeddedBackend.complete(embedder.backend)
                    }
                    emit(indexingProgress(usedBackend, done = 1, total = 1))
                    emit(done(usedBackend))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            val (stateAtRun, switchedAtRun) = withTimeout(5_000) { atRunStart.await() }
            assertEquals(listOf(BackendKind.GPU), switchedAtRun)
            assertEquals(EngineState.Ready(BackendKind.GPU, emptySet()), stateAtRun)
            assertEquals(BackendKind.GPU, withTimeout(5_000) { embeddedBackend.await() })
            assertEquals(
                BackendKind.GPU,
                h.coordinator.progress.value
                    ?.backend,
            )
            assertEquals(
                BackendKind.GPU,
                h.diagnostics.recorded
                    .last()
                    .backend,
            )
            assertEquals(listOf(BackendKind.GPU), h.engine.switched)
            assertEquals(listOf(Engine.INDEXER), h.engine.released)
        }

    @Test
    fun uCoord12CAForcedGpuUpdateAlsoSwitchesFromTheCpuPreload() =
        runBlocking {
            val h = harness()
            h.settings.set(AppSettings(backendMode = BackendMode.GPU))
            h.engine.setUiUser(BackendKind.CPU)
            val atRunStart = CompletableDeferred<Pair<EngineState, List<BackendKind>>>()
            val embeddedBackend = CompletableDeferred<BackendKind>()
            h.runner.runFactory = { call ->
                flow {
                    atRunStart.complete(h.engine.state.value to h.engine.switched.toList())
                    var usedBackend = call.backend
                    h.engine.use(Engine.INDEXER, call.backend) { embedder ->
                        usedBackend = embedder.backend
                        embeddedBackend.complete(embedder.backend)
                    }
                    emit(indexingProgress(usedBackend, done = 1, total = 1))
                    emit(done(usedBackend))
                }
            }

            h.coordinator.request(IndexTrigger.APP_OPEN)
            val (stateAtRun, switchedAtRun) = withTimeout(5_000) { atRunStart.await() }
            h.coordinator.state.firstIdle()

            assertEquals(listOf(BackendKind.GPU), switchedAtRun)
            assertEquals(EngineState.Ready(BackendKind.GPU, setOf(Engine.UI)), stateAtRun)
            assertEquals(BackendKind.GPU, withTimeout(5_000) { embeddedBackend.await() })
            assertEquals(
                BackendKind.GPU,
                h.coordinator.progress.value
                    ?.backend,
            )
            assertEquals(
                BackendKind.GPU,
                h.diagnostics.recorded
                    .last()
                    .backend,
            )
            assertEquals(listOf(BackendKind.GPU, BackendKind.CPU), h.engine.switched)
        }

    @Test
    fun uCoord12DProgressReportsTheEmbedderBackendWhenItDiffersFromTheRequest() =
        runBlocking {
            val h = harness()
            h.engine.setUiUser(BackendKind.CPU)
            h.engine.servedBackendOverride = BackendKind.CPU
            val atRunStart = CompletableDeferred<Pair<EngineState, List<BackendKind>>>()
            val embeddedBackend = CompletableDeferred<BackendKind>()
            h.runner.runFactory = { call ->
                flow {
                    atRunStart.complete(h.engine.state.value to h.engine.switched.toList())
                    var usedBackend = call.backend
                    h.engine.use(Engine.INDEXER, call.backend) { embedder ->
                        usedBackend = embedder.backend
                        embeddedBackend.complete(embedder.backend)
                    }
                    emit(indexingProgress(usedBackend, done = 1, total = 1))
                    emit(done(usedBackend))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            val (stateAtRun, switchedAtRun) = withTimeout(5_000) { atRunStart.await() }
            assertEquals(listOf(BackendKind.GPU), switchedAtRun)
            assertEquals(EngineState.Ready(BackendKind.GPU, setOf(Engine.UI)), stateAtRun)
            // Requested GPU, but the embedder that ran is CPU: report CPU everywhere.
            assertEquals(BackendKind.CPU, withTimeout(5_000) { embeddedBackend.await() })
            assertEquals(
                BackendKind.CPU,
                h.coordinator.progress.value
                    ?.backend,
            )
            assertEquals(
                BackendKind.CPU,
                h.diagnostics.recorded
                    .last()
                    .backend,
            )
            assertEquals(BackendKind.CPU, h.coordinator.state.value.backend)
        }

    @Test
    fun uCoord13AGpuAbortInDiffingWithUiLeavesCpuLoaded() =
        runBlocking {
            val h = harness()
            h.engine.setUiUser(BackendKind.CPU)
            h.runner.runFactory = { call ->
                flow {
                    emit(indexProgress(IndexPhase.DIFFING, call.backend))
                    emit(aborted(call.backend, AbortReason.NO_PERMISSION))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertEquals(EngineState.Ready(BackendKind.CPU, setOf(Engine.UI)), h.engine.state.value)
            assertTrue(Engine.INDEXER !in h.engine.released)
            assertEquals(listOf(BackendKind.GPU, BackendKind.CPU), h.engine.switched)
        }

    @Test
    fun uCoord13BGpuAbortInDiffingWithoutUiUnloadsTheEngine() =
        runBlocking {
            val h = harness()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexProgress(IndexPhase.DIFFING, call.backend))
                    emit(aborted(call.backend, AbortReason.NO_PERMISSION))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertEquals(EngineState.Unloaded, h.engine.state.value)
            assertEquals(listOf(Engine.INDEXER), h.engine.released)
            assertEquals(listOf(BackendKind.GPU), h.engine.switched)
        }

    @Test
    fun uCoord13CCancelledGpuRunWithUiLeavesCpuLoaded() =
        runBlocking {
            val h = harness()
            h.engine.setUiUser(BackendKind.CPU)
            val started = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    started.complete(Unit)
                    awaitCancellation()
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            withTimeout(5_000) { started.await() }
            h.coordinator.withIndexingStopped { }

            assertEquals(EngineState.Ready(BackendKind.CPU, setOf(Engine.UI)), h.engine.state.value)
            assertTrue(Engine.INDEXER !in h.engine.released)
            assertEquals(listOf(BackendKind.GPU, BackendKind.CPU), h.engine.switched)
        }

    @Test
    fun uCoord13DCancelledGpuRunWithoutUiUnloadsTheEngine() =
        runBlocking {
            val h = harness()
            val started = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    started.complete(Unit)
                    awaitCancellation()
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            withTimeout(5_000) { started.await() }
            h.coordinator.withIndexingStopped { }

            assertEquals(EngineState.Unloaded, h.engine.state.value)
            assertEquals(listOf(Engine.INDEXER), h.engine.released)
            assertEquals(listOf(BackendKind.GPU), h.engine.switched)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun uCoord14PausedAppOpenRunResumesAndLogsADroppedTrigger() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.pauses.set(setOf(PauseReason.BATTERY_SAVER))
            val pauseEmitted = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    emit(paused(call.backend, PauseReason.BATTERY_SAVER))
                    pauseEmitted.complete(Unit)
                    h.pauses.active.first { it.isEmpty() }
                    emit(done(call.backend))
                }
            }

            val logs = mutableListOf<String>()
            val tree = RecordingTree(logs)
            Timber.plant(tree)
            try {
                h.coordinator.request(IndexTrigger.APP_OPEN)
                withTimeout(5_000) { pauseEmitted.await() }
                assertEquals(IndexPhase.PAUSED, h.coordinator.state.value.phase)

                h.coordinator.request(IndexTrigger.APP_OPEN)
                runCurrent()
                assertEquals(1, h.runner.calls.size)
                assertTrue(
                    logs.any {
                        it.contains("trigger=APP_OPEN") && it.contains("reason=run_active")
                    },
                )
                assertTrue(logs.any { it.contains("Indexing pause changed") && it.contains("BATTERY_SAVER") })

                h.pauses.set(emptySet())
                h.coordinator.state.firstIdle()

                assertEquals(
                    IndexPhase.DONE,
                    h.coordinator.progress.value
                        ?.phase,
                )
                assertEquals(
                    listOf(RunCall(IndexTrigger.APP_OPEN, BackendKind.CPU)),
                    h.runner.calls,
                )
                assertTrue(logs.any { it.contains("Indexing run start") && it.contains("trigger=APP_OPEN") })
                assertTrue(logs.any { it.contains("Indexing run end") && it.contains("phase=DONE") })
            } finally {
                Timber.uproot(tree)
            }
        }

    @Test
    fun uCoord15PeriodicWorkerRunStopsOnPauseAndKeepsTheBulkFlag() =
        runBlocking {
            val h = harness()
            h.runStore.setBulk(true)
            val continuedAfterPause = AtomicBoolean(false)
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend, done = 16, total = 32))
                    emit(paused(call.backend, PauseReason.BATTERY_SAVER))
                    continuedAfterPause.set(true)
                    awaitCancellation()
                }
            }

            val logs = mutableListOf<String>()
            val tree = RecordingTree(logs)
            Timber.plant(tree)
            try {
                assertTrue(h.coordinator.requestAndAwait(IndexTrigger.PERIODIC))
                h.coordinator.state.firstIdle()

                assertFalse(continuedAfterPause.get())
                assertTrue(h.runStore.bulkIndexInProgress.first())
                assertEquals(
                    listOf(RunCall(IndexTrigger.PERIODIC, BackendKind.CPU)),
                    h.runner.calls,
                )
                assertTrue(
                    logs.any {
                        it.contains("Indexing run end") && it.contains("stoppedForPause=true")
                    },
                )
            } finally {
                Timber.uproot(tree)
            }
        }

    @Test
    fun uCoord16WorkerStopClearsProgressAndPhase() =
        runBlocking {
            val h = harness()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    emit(paused(call.backend, PauseReason.BATTERY_SAVER))
                    awaitCancellation()
                }
            }

            assertTrue(h.coordinator.requestAndAwait(IndexTrigger.PERIODIC))
            h.coordinator.state.firstIdle()

            assertFalse(h.coordinator.state.value.active)
            assertNull(h.coordinator.state.value.phase)
            assertNull(h.coordinator.state.value.trigger)
            assertNull(h.coordinator.state.value.backend)
            assertNull(h.coordinator.progress.value)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun uCoord17AppOpenDecisionWithoutBulkRequestsAppOpen() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            val runStarted = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                runStarted.complete(Unit)
                suspended(call.backend)
            }

            assertEquals(AppOpenDecision.RequestAppOpen, h.coordinator.appOpenDecision())
            assertFalse(h.runStore.bulkIndexInProgress.first())
            assertEquals("", h.runStore.bulkIndexTrigger.first())

            h.coordinator.request(IndexTrigger.APP_OPEN)
            h.coordinator.state.firstActive()
            withTimeout(5_000) { runStarted.await() }
            assertEquals(RunCall(IndexTrigger.APP_OPEN, BackendKind.CPU), h.runner.calls.single())
            h.coordinator.withIndexingStopped { }
        }

    @Test
    fun uCoord18NullIntentResumesPersistedFirstIndexAndClearsBothKeys() =
        runBlocking {
            val h = harness()
            h.runStore.setBulkIndexInProgress(true, IndexTrigger.FIRST_INDEX)

            assertEquals(
                AppOpenDecision.ResumeService(IndexTrigger.FIRST_INDEX),
                h.coordinator.appOpenDecision(),
            )

            h.runner.runFactory = { call -> flowOf(done(call.backend)) }
            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstIdle()

            assertFalse(h.runStore.bulkIndexInProgress.first())
            assertEquals("", h.runStore.bulkIndexTrigger.first())
            assertEquals(
                listOf(RunCall(IndexTrigger.FIRST_INDEX, BackendKind.GPU)),
                h.runner.calls,
            )
        }

    @Test
    fun uCoord19CancellationKeepsThePersistedBulkTrigger() =
        runBlocking {
            val h = harness()
            h.runner.runFactory = { call -> suspended(call.backend) }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            assertTrue(h.runStore.bulkIndexInProgress.first())
            assertEquals(IndexTrigger.FIRST_INDEX.name, h.runStore.bulkIndexTrigger.first())

            h.coordinator.scope.cancel()
            withTimeout(5_000) {
                h.coordinator.state.first { !it.active }
            }

            assertTrue(h.runStore.bulkIndexInProgress.first())
            assertEquals(IndexTrigger.FIRST_INDEX.name, h.runStore.bulkIndexTrigger.first())
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aDeferredAppOpenIsReplayedWhenTheActiveRunEnds() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            val firstRunStarted = CompletableDeferred<Unit>()
            val finishFirst = CompletableDeferred<Unit>()
            var runs = 0
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    runs++
                    if (runs == 1) {
                        firstRunStarted.complete(Unit)
                        finishFirst.await()
                    }
                    emit(done(call.backend))
                }
            }

            h.coordinator.request(IndexTrigger.APP_OPEN)
            h.coordinator.state.firstActive()
            withTimeout(5_000) { firstRunStarted.await() }

            // The access change arrives while the run holds the slot: deferred, not lost.
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()
            assertEquals(1, h.runner.calls.size)

            finishFirst.complete(Unit)
            h.coordinator.state.firstIdle()
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(2, h.runner.calls.size)
            assertEquals(
                listOf(IndexTrigger.APP_OPEN, IndexTrigger.APP_OPEN),
                h.runner.calls.map { it.trigger },
            )
            h.coordinator.scope.cancel()
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aDeferredFirstIndexIsReplayedAndReArmsTheBulkFlag() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            val runStarted = CompletableDeferred<Unit>()
            val finishRun = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                flow {
                    emit(indexingProgress(call.backend))
                    runStarted.complete(Unit)
                    finishRun.await()
                    emit(done(call.backend))
                }
            }

            assertTrue(h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX))
            h.coordinator.state.firstActive()
            withTimeout(5_000) { runStarted.await() }
            assertTrue(h.runStore.bulkIndexInProgress.first())

            // Reset-onboarding flow: a new first index is requested while the service run holds
            // the slot; an app-open update arrives too and must not displace it.
            h.runStore.setBulkIndexInProgress(true, IndexTrigger.FIRST_INDEX)
            h.coordinator.request(IndexTrigger.FIRST_INDEX)
            runCurrent()
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()
            assertEquals(1, h.runner.calls.size)

            finishRun.complete(Unit)
            h.coordinator.state.firstIdle()
            runCurrent()

            // The ending run cleared its own flag; the deferred FIRST_INDEX re-armed it, so a
            // process death here still resumes the first index on app start.
            assertTrue(h.runStore.bulkIndexInProgress.first())
            assertEquals(IndexTrigger.FIRST_INDEX.name, h.runStore.bulkIndexTrigger.first())

            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(IndexTrigger.FIRST_INDEX, h.serviceStarter.awaitStart())
            h.coordinator.scope.cancel()
        }

    private class RecordingTree(
        private val messages: MutableList<String>,
    ) : Timber.Tree() {
        override fun log(
            priority: Int,
            tag: String?,
            message: String,
            t: Throwable?,
        ) {
            messages += message
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aWorkerRunOfFirstIndexDoesNotStartTheService() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.charging.set(true)
            h.foreground.set(false)

            h.coordinator.requestAndAwait(
                IndexTrigger.FIRST_INDEX,
                fromBackgroundWait = true,
                runInWorker = true,
            )
            runCurrent()

            assertTrue(
                h.serviceStarter.starts.value
                    .isEmpty(),
            )
            assertEquals(listOf(IndexTrigger.FIRST_INDEX), h.runner.calls.map { it.trigger })
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aBackgroundWaitIsHandedToChargingWorkWithoutTakingTheSlot() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(false)

            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            assertEquals(listOf(IndexTrigger.APP_OPEN), h.backgroundWait.scheduled.map { it.trigger })
            assertEquals(
                101,
                h.backgroundWait.scheduled
                    .single()
                    .pendingCount,
            )
            assertFalse(h.coordinator.state.value.active)
            assertTrue(h.coordinator.state.value.waitingForCharger)
            assertTrue(h.runner.calls.isEmpty())
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aFirstIndexUsesAllEligiblePhotosForTheChargingThreshold() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 5
            h.runner.eligible = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(false)

            h.coordinator.startServiceRun(IndexTrigger.FIRST_INDEX)
            runCurrent()

            assertEquals(
                101,
                h.backgroundWait.scheduled
                    .single()
                    .pendingCount,
            )
            assertTrue(h.runner.calls.isEmpty())
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aTriggerDuringARunningWorkerContinuationIsDeferredNotCancelled() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            val started = CompletableDeferred<Unit>()
            h.runner.runFactory = { call ->
                started.complete(Unit)
                suspended(call.backend)
            }
            val run =
                launch {
                    h.coordinator.requestAndAwait(
                        IndexTrigger.APP_OPEN,
                        fromBackgroundWait = true,
                        runInWorker = true,
                    )
                }
            h.coordinator.state.firstActive()
            withTimeout(5_000) { started.await() }

            h.coordinator.request(IndexTrigger.REINDEX)
            runCurrent()

            assertEquals(1, h.runner.calls.size)
            assertEquals(IndexTrigger.REINDEX, h.coordinator.state.value.queuedTrigger)
            h.coordinator.withIndexingStopped { }
            run.cancel()
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aForegroundWaitKeepsTheSlotAndDoesNotScheduleWork() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(true)

            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            assertTrue(h.coordinator.state.value.active)
            assertTrue(h.coordinator.state.value.waitingForCharger)
            assertTrue(h.backgroundWait.scheduled.isEmpty())
            assertTrue(h.runner.calls.isEmpty())
            h.coordinator.withIndexingStopped { }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun turningTheSettingOffCancelsTheBackgroundWait() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(false)
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()
            assertTrue(h.backgroundWait.cancelCalls == 0)

            h.settings.set(AppSettings(updatesOnlyWhileCharging = false))
            runCurrent()

            assertEquals(1, h.backgroundWait.cancelCalls)
            assertFalse(h.coordinator.state.value.waitingForCharger)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun withIndexingStoppedCancelsTheBackgroundWait() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(false)
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            h.coordinator.withIndexingStopped { }
            runCurrent()

            assertEquals(1, h.backgroundWait.cancelCalls)
            assertFalse(h.coordinator.state.value.waitingForCharger)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun indexNowCancelsTheBackgroundWaitAndRunsImmediately() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(false)
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()
            assertTrue(h.coordinator.state.value.waitingForCharger)

            h.coordinator.indexNow()
            runCurrent()

            assertEquals(1, h.backgroundWait.cancelCalls)
            assertEquals(1, h.runner.calls.size)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun backgroundingAnInAppWaitHandsItToChargingWork() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(true)
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()
            assertTrue(h.coordinator.state.value.active)
            assertTrue(h.coordinator.state.value.waitingForCharger)

            h.foreground.set(false)
            runCurrent()

            assertEquals(listOf(IndexTrigger.APP_OPEN), h.backgroundWait.scheduled.map { it.trigger })
            assertFalse(h.coordinator.state.value.active)
            assertTrue(h.coordinator.state.value.waitingForCharger)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun anInAppChargingStartCancelsTheBackgroundWait() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 101
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(false)
            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()
            assertTrue(h.coordinator.state.value.waitingForCharger)

            h.foreground.set(true)
            h.charging.set(true)
            runCurrent()

            assertEquals(1, h.backgroundWait.cancelCalls)
            assertEquals(1, h.runner.calls.size)
        }

    private class Harness(
        val runner: FakeIndexingRunner = FakeIndexingRunner(),
        val runStore: FakeIndexRunStore = FakeIndexRunStore(),
        val settings: FakeCoordinatorSettings = FakeCoordinatorSettings(),
        val engine: FakeCoordinatorEngine = FakeCoordinatorEngine(),
        val pauses: FakeCoordinatorPauses = FakeCoordinatorPauses(),
        val charging: FakeCoordinatorCharging = FakeCoordinatorCharging(),
        val foreground: FakeForegroundState = FakeForegroundState(),
        val backgroundWait: FakeBackgroundIndexWait = FakeBackgroundIndexWait(),
        val serviceStarter: FakeServiceStarter = FakeServiceStarter(),
        val diagnostics: FakeIndexDiagnostics = FakeIndexDiagnostics(),
        val clock: FakeCoordinatorClock = FakeCoordinatorClock(),
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
    ) {
        val coordinator: IndexingCoordinator =
            IndexingCoordinator(
                runner = runner,
                runStore = runStore,
                settings = settings,
                engine = engine,
                pauses = pauses,
                serviceStarter = serviceStarter,
                diagnostics = diagnostics,
                charging = charging,
                foreground = foreground,
                backgroundWait = backgroundWait,
                setUserPausedUseCase = SetUserPaused(runStore),
                clock = clock,
                dispatcher = dispatcher,
            )
    }

    private fun harness(dispatcher: CoroutineDispatcher = Dispatchers.Default): Harness = Harness(dispatcher = dispatcher)

    private fun harness(runStore: FakeIndexRunStore): Harness = Harness(runStore = runStore)

    private fun suspended(backend: BackendKind) =
        flow {
            emit(indexingProgress(backend))
            awaitCancellation()
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun uCoord20APlanOf400PhotosAnd20OneMinuteVideosEscalatesToTheService() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 400 + 20 * 12

            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            assertEquals(listOf(IndexTrigger.APP_OPEN), h.serviceStarter.starts.value)
            assertTrue(h.runner.calls.isEmpty())
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun uCoord20FourHundredPhotosAloneRunLocally() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 400

            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            assertTrue(
                h.serviceStarter.starts.value
                    .isEmpty(),
            )
            assertEquals(listOf(IndexTrigger.APP_OPEN), h.runner.calls.map { it.trigger })
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun uWork7TheWaitingLabelCarriesItemsAndTheGateCarriesWorkUnits() =
        runTest {
            val h = harness(StandardTestDispatcher(testScheduler))
            h.runner.pending = 102
            h.runner.pendingItems = 91
            h.runner.pendingHasVideos = true
            h.settings.set(AppSettings(updatesOnlyWhileCharging = true))
            h.charging.set(false)
            h.foreground.set(true)

            h.coordinator.request(IndexTrigger.APP_OPEN)
            runCurrent()

            assertTrue(h.coordinator.state.value.waitingForCharger)
            assertEquals(102, h.coordinator.state.value.waitingPending)
            assertEquals(91, h.coordinator.state.value.waitingItems)
            assertTrue(h.coordinator.state.value.waitingHasVideos)
            h.coordinator.withIndexingStopped { }
        }

    private suspend fun kotlinx.coroutines.flow.StateFlow<IndexingCoordinatorState>.firstActive() {
        withTimeout(5_000) { first { it.active } }
    }

    private suspend fun kotlinx.coroutines.flow.StateFlow<IndexingCoordinatorState>.firstIdle() {
        withTimeout(5_000) { first { !it.active } }
    }

    private suspend fun kotlinx.coroutines.flow.Flow<Boolean>.firstTrue(): Boolean = first { it }
}
