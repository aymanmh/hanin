/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeFailureLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RunIndexingTest {
    @Test
    fun theScopeIsRecordedBeforeModelLoadingStarts() =
        runTest {
            val env = environment(photos = (1L..3L).map { photo(it) })
            var seenWhileLoading = false
            launch {
                env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                    if (progress.phase == IndexPhase.LOADING_MODEL) {
                        seenWhileLoading = true
                        assertEquals(EligibleCounts(photos = 3), env.runStore.eligible)
                        assertEquals(PhotoAccess.FULL, env.runStore.access)
                        throw CancellationException("scope recorded")
                    }
                }
            }.join()

            assertTrue(seenWhileLoading)
        }

    @Test
    fun theModelLoadPhaseComesBeforeIndexing() =
        runTest {
            val env = environment(photos = listOf(photo(1)))

            val phases = env.runForTest().map { it.phase }

            assertTrue(phases.indexOf(IndexPhase.LOADING_MODEL) >= 0)
            assertTrue(phases.indexOf(IndexPhase.LOADING_MODEL) < phases.indexOf(IndexPhase.INDEXING))
        }

    @Test
    fun upsertsHappenInBatchesOfSixteen() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })

            val progresses = env.runForTest()

            assertEquals(listOf(16, 4), env.index.upsertCalls.map { it.size })
            assertEquals(20, env.index.count())
            assertEquals(IndexPhase.DONE, progresses.last().phase)
            assertEquals(EligibleCounts(photos = 20), env.runStore.eligible)
            assertEquals(PhotoAccess.FULL, env.runStore.access)
        }

    @Test
    fun cancellingMidBatchLosesOnlyThatBatch() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })
            val progresses = mutableListOf<IndexProgress>()

            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                        progresses += progress
                        if (progress.phase == IndexPhase.INDEXING && progress.done == 18) {
                            throw CancellationException("stop the run")
                        }
                    }
                }
            job.join()

            assertEquals(listOf(16), env.index.upsertCalls.map { it.size })
            assertEquals(16, env.index.count())
        }

    @Test
    fun aCancelledRunResumesFromItsCheckpointWithoutWiping() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })
            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                        if (progress.phase == IndexPhase.INDEXING && progress.done == 18) {
                            throw CancellationException("worker budget reached")
                        }
                    }
                }
            job.join()

            assertEquals(16, env.index.count())
            val resetsAfterStart = env.index.resetCalls.size

            val second = env.runIndexing.run(IndexTrigger.REINDEX, BackendKind.CPU).toList()

            assertEquals(20, env.index.count())
            assertEquals(IndexPhase.DONE, second.last().phase)
            assertEquals(resetsAfterStart, env.index.resetCalls.size)
            assertEquals(listOf(16, 4), env.index.upsertCalls.map { it.size })
        }

    @Test
    fun reindexedPhotosComeBeforeNewPhotos() =
        runTest {
            val env =
                environment(
                    photos =
                        listOf(
                            photo(1, generationModified = 2, dateTakenMs = 1_000),
                            photo(2, generationModified = 1, dateTakenMs = 2_000),
                            photo(3, generationModified = 1, dateTakenMs = 3_000),
                        ),
                )
            env.seedIndexed(indexedPhoto(1, generationModified = 1))
            env.seedIndexed(indexedPhoto(2, generationModified = 1))
            env.seedMatchingMetadata()

            env.runForTest()

            assertEquals(
                listOf("1", "3"),
                env.embedder.images.map { it.bytes.decodeToString() },
            )
        }

    @Test
    fun aDecodeFailureThreeTimesIsSkippedUntilTheGenerationChanges() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.catalog.imageFailure = { if (it == MediaId(1)) ImageDecodeException("bad image") else null }

            repeat(3) { env.runForTest() }

            assertEquals(3, env.failureLog.entries[MediaId(1)]?.attempts)
            assertEquals(setOf(MediaId(1)), env.failureLog.skipped().keys)
            val readsAfterThreeRuns = env.catalog.readImageCalls.size

            env.runForTest()
            assertEquals(readsAfterThreeRuns, env.catalog.readImageCalls.size)
            assertEquals(0, env.embedder.embedCalls)

            env.catalog.photos[0] = env.catalog.photos[0].copy(generationModified = 2)
            env.runForTest()

            assertEquals(readsAfterThreeRuns + 1, env.catalog.readImageCalls.size)
            assertEquals(2L, env.failureLog.entries[MediaId(1)]?.generationModified)
        }

    @Test
    fun cancellationBetweenPhotosStopsTheRunWithoutAFailure() =
        runTest {
            val env = environment(photos = (1L..10L).map { photo(it) })
            val progresses = mutableListOf<IndexProgress>()

            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                        progresses += progress
                        if (progress.phase == IndexPhase.INDEXING && progress.done == 2) {
                            throw CancellationException("stop the run")
                        }
                    }
                }
            job.join()

            assertEquals(2, env.embedder.embedCalls)
            assertTrue(env.failureLog.recorded.isEmpty())
            assertTrue(env.index.upsertCalls.isEmpty())
            assertTrue(env.engine.released.contains(Engine.INDEXER))
        }

    @Test
    fun anActivePauseEmitsPausedWithoutEmbeddingAndResumesWhenItClears() =
        runTest {
            val env = environment(photos = (1L..3L).map { photo(it) })
            env.pauses.set(setOf(PauseReason.USER))
            val progresses = mutableListOf<IndexProgress>()
            val paused = CompletableDeferred<Unit>()

            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                        progresses += progress
                        if (progress.phase == IndexPhase.PAUSED) paused.complete(Unit)
                    }
                }
            paused.await()

            assertEquals(0, env.embedder.embedCalls)
            assertEquals(PauseReason.USER, progresses.last().pause)

            env.pauses.set(emptySet())
            job.join()

            assertEquals(3, env.embedder.embedCalls)
            assertTrue(progresses.any { it.phase == IndexPhase.PAUSED })
            assertEquals(IndexPhase.DONE, progresses.last().phase)
        }

    @Test
    fun uRun13ThermalPauseHoldsAtSevereAndClearsOnlyAtModerate() =
        runTest {
            val env = environment(photos = (1L..3L).map { photo(it) })
            val pauses = RulePauseConditions()
            val runIndexing =
                RunIndexing(
                    catalog = env.catalog,
                    frames = env.frames,
                    vectorIndex = env.index,
                    failureLog = env.failureLog,
                    engine = env.engine,
                    embedderFactory = env.factory,
                    modelFiles = env.modelFiles,
                    settings = env.settings,
                    runStore = env.runStore,
                    pauses = pauses,
                    clock = env.clock,
                )
            pauses.set(PauseSignals(thermalStatus = PauseSignals.THERMAL_STATUS_CRITICAL))

            val progresses = mutableListOf<IndexProgress>()
            val paused = CompletableDeferred<Unit>()
            val job =
                launch {
                    runIndexing.run(IndexTrigger.PERIODIC, BackendKind.CPU).collect { progress ->
                        progresses += progress
                        if (progress.phase == IndexPhase.PAUSED) paused.complete(Unit)
                    }
                }
            paused.await()
            assertEquals(0, env.embedder.embedCalls)

            pauses.set(PauseSignals(thermalStatus = PauseSignals.THERMAL_STATUS_SEVERE))
            delay(100)
            assertEquals(IndexPhase.PAUSED, progresses.last().phase)
            assertEquals(0, env.embedder.embedCalls)

            pauses.set(PauseSignals(thermalStatus = PauseSignals.THERMAL_STATUS_MODERATE))
            job.join()
            assertEquals(IndexPhase.DONE, progresses.last().phase)
            assertEquals(3, env.embedder.embedCalls)
        }

    @Test
    fun uCoord15PausedWorkerRunDoesNotTouchOrRecordTheBoundaryPhoto() =
        runTest {
            val env = environment(photos = (1L..3L).map { photo(it) })
            env.embedder.afterEmbed = {
                if (env.embedder.embedCalls == 1) {
                    env.pauses.set(setOf(PauseReason.USER))
                }
            }

            val paused = CompletableDeferred<Unit>()
            val job =
                launch {
                    env.runIndexing.run(IndexTrigger.PERIODIC, BackendKind.CPU).collect { progress ->
                        if (progress.phase == IndexPhase.PAUSED) paused.complete(Unit)
                    }
                }
            paused.await()
            job.cancelAndJoin()

            assertEquals(listOf(MediaId(3)), env.catalog.readImageCalls)
            assertTrue(MediaId(2) !in env.catalog.readImageCalls)
            assertTrue(env.failureLog.entries.isEmpty())
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun uRun14RemovalOnlyPlanAppliesRemovalsAndNeverLoadsTheEngine() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.seedMatchingMetadata()
            env.seedIndexed(indexedPhoto(1))
            env.seedIndexed(indexedPhoto(2))

            val progresses = env.runForTest()

            assertEquals(IndexPhase.DONE, progresses.last().phase)
            assertEquals(listOf(setOf(MediaId(2))), env.index.deleteCalls)
            assertTrue(env.engine.useCalls.isEmpty())
            assertEquals(0, env.embedder.embedCalls)
        }

    @Test
    fun progressEtaFollowsTheEstimator() =
        runTest {
            val env =
                environment(
                    photos = (1L..30L).map { photo(it) },
                    advanceMsPerEmbed = 1_000,
                )

            val progresses = env.runForTest()

            val atTwenty = progresses.single { it.phase == IndexPhase.INDEXING && it.done == 20 }
            assertEquals(Eta.Range(minMs = 10_000, maxMs = 20_000), atTwenty.eta)
            assertEquals(1_000f, atTwenty.msPerPhoto ?: 0f, 0.001f)
            assertEquals(Eta.Single(0), progresses.last().eta)
        }

    @Test
    fun aMissingModelAbortsWithoutReadingTheCatalog() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.modelFiles.statusValue = ModelStatus.MISSING

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.MODEL_MISSING, last.abort)
            assertEquals(0, env.catalog.allMediaCalls)
        }

    @Test
    fun noPermissionAbortsWithoutReadingTheCatalog() =
        runTest {
            val env = environment(photos = listOf(photo(1)), access = PhotoAccess.NONE)

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.NO_PERMISSION, last.abort)
            assertEquals(0, env.catalog.allMediaCalls)
        }

    @Test
    fun anEmbedderLoadFailureAbortsAndKeepsUpsertedBatches() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })
            env.embedder.embedFailure = {
                if (env.embedder.embedCalls == 18) EmbedderLoadException("load failed", null) else null
            }

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.ENGINE_FAILED, last.abort)
            assertEquals(listOf(16), env.index.upsertCalls.map { it.size })
            assertEquals(16, env.index.count())
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun aLoadFailureBeforeIndexingAbortsWithEngineFailed() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.engine.useFailure = EmbedderLoadException("load failed", null)

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.ENGINE_FAILED, last.abort)
            assertTrue(env.index.upsertCalls.isEmpty())
        }

    @Test
    fun pausedTimeDoesNotAdvanceTheEtaClock() =
        runTest {
            val withoutPause = runWithOptionalPause(pauseAfter = null)
            val withPause = runWithOptionalPause(pauseAfter = 10)

            assertTrue(withPause.any { it.phase == IndexPhase.PAUSED })

            val withoutPauseAtTwenty = withoutPause.single { it.phase == IndexPhase.INDEXING && it.done == 20 }
            val withPauseAtTwenty = withPause.single { it.phase == IndexPhase.INDEXING && it.done == 20 }
            assertEquals(withoutPauseAtTwenty.eta, withPauseAtTwenty.eta)
            assertEquals(Eta.Range(minMs = 10_000, maxMs = 20_000), withPauseAtTwenty.eta)
        }

    @Test
    fun failuresAreClassifiedByStepAndType() =
        runTest {
            val env = environment(photos = (1L..5L).map { photo(it) })
            env.catalog.imageFailure = { id ->
                when (id.value) {
                    1L -> ImageDecodeException("decode failed")
                    2L -> IOException("io failed")
                    3L -> IllegalStateException("unexpected")
                    else -> null
                }
            }
            env.embedder.embedFailure = { image ->
                if (image.bytes.decodeToString() == "4") IllegalStateException("embed failed") else null
            }

            env.runForTest()

            assertEquals(FailureReason.DECODE, env.failureLog.entries[MediaId(1)]?.reason)
            assertEquals(FailureReason.IO, env.failureLog.entries[MediaId(2)]?.reason)
            assertEquals(FailureReason.UNKNOWN, env.failureLog.entries[MediaId(3)]?.reason)
            assertEquals(FailureReason.EMBED, env.failureLog.entries[MediaId(4)]?.reason)
            assertEquals(1, env.index.count())
            assertEquals(
                MediaId(5),
                env.index.rows.keys
                    .single(),
            )
        }

    @Test
    fun cancellationFromReadImageIsNeverRecorded() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.catalog.imageFailure = { CancellationException("stop") }

            val failure = runCatching { env.runForTest() }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun cancellationFromEmbedImageIsNeverRecorded() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.embedder.embedFailure = { CancellationException("stop") }

            val failure = runCatching { env.runForTest() }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun pendingCountIsTheDiffSizeAndWritesNothing() =
        runTest {
            val env = environment(photos = listOf(photo(1), photo(2)))
            env.seedIndexed(indexedPhoto(1))

            val count = env.runIndexing.pendingCount()

            assertEquals(1, count)
            assertEquals(0, env.runStore.writeCount)
            assertTrue(env.index.upsertCalls.isEmpty())
        }

    @Test
    fun midBatchPermissionLossAbortsWithoutRecordingFailures() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })
            env.catalog.imageFailure = { id ->
                if (id.value >= 9L) {
                    env.catalog.access = PhotoAccess.NONE
                    IOException("permission lost")
                } else {
                    null
                }
            }

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.NO_PERMISSION, last.abort)
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun permissionLossAtABatchBoundaryAbortsWithoutRecordingFailures() =
        runTest {
            val env = environment(photos = (1L..20L).map { photo(it) })
            env.catalog.imageFailure = { id ->
                if (id.value == 16L) {
                    env.catalog.access = PhotoAccess.NONE
                }
                null
            }

            val last = env.runForTest().last()

            assertEquals(IndexPhase.ABORTED, last.phase)
            assertEquals(AbortReason.NO_PERMISSION, last.abort)
            assertEquals(listOf(16), env.index.upsertCalls.map { it.size })
            assertTrue(env.failureLog.recorded.isEmpty())
        }

    @Test
    fun theFirstProgressEmissionAlreadyCarriesTheCurrentSkippedCount() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.failureLog.entries[MediaId(99)] =
                FakeFailureLog.Entry(
                    attempts = 3,
                    kind = MediaKind.PHOTO,
                    reason = FailureReason.DECODE,
                    generationModified = 1L,
                )

            val progresses = env.runForTest()

            assertEquals(IndexPhase.DIFFING, progresses.first().phase)
            assertEquals(1, progresses.first().skipped)
        }

    @Test
    fun uCoord20PendingCountIsInWorkUnits() =
        runTest {
            val env =
                environment(
                    photos =
                        (1L..400L).map { photo(it) } +
                            (1L..20L).map { video(10_000L + it, durationMs = 60_000) },
                )

            assertEquals(400 + 20 * 12, env.runIndexing.pendingCount())

            val photosOnly = environment(photos = (1L..400L).map { photo(it) })
            assertEquals(400, photosOnly.runIndexing.pendingCount())
        }

    @Test
    fun pendingCountPropagatesACatalogFailure() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.catalog.allMediaFailure = CatalogUnavailableException("catalog failed")

            val failure = runCatching { env.runIndexing.pendingCount() }.exceptionOrNull()

            assertTrue(failure is CatalogUnavailableException)
        }

    @Test
    fun updateTriggersStoreTheCompletionTimeButFirstIndexDoesNot() =
        runTest {
            val first = environment(photos = listOf(photo(1)))
            first.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).toList()
            assertEquals(0, first.runStore.lastUpdate)

            val update = environment(photos = listOf(photo(1)))
            update.runIndexing.run(IndexTrigger.APP_OPEN, BackendKind.CPU).toList()
            assertEquals(update.clock.nowMs(), update.runStore.lastUpdate)
        }

    @Test
    fun progressReportsTheEmbedderBackendAfterTheFirstEmbed() =
        runTest {
            val env = environment(photos = listOf(photo(1)))

            // The fake embedder is CPU; the run requests GPU and nothing is loaded yet.
            val progresses = env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.GPU).toList()

            // Before the first embed the loaded backend is unknown, so the request stands in.
            assertEquals(BackendKind.GPU, progresses.first().backend)
            assertEquals(BackendKind.CPU, progresses.first { it.done > 0 }.backend)
            assertEquals(BackendKind.CPU, progresses.last().backend)
        }

    @Test
    fun progressUsesTheLoadedBackendBeforeTheFirstEmbed() =
        runTest {
            val env = environment(photos = listOf(photo(1)))
            env.engine.use(Engine.UI, BackendKind.CPU) { }

            val progresses = env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.GPU).toList()

            assertTrue(progresses.all { it.backend == BackendKind.CPU })
        }

    private suspend fun TestScope.runWithOptionalPause(pauseAfter: Int?): List<IndexProgress> {
        val env =
            environment(
                photos = (1L..30L).map { photo(it) },
                advanceMsPerEmbed = 1_000,
            )
        if (pauseAfter == null) return env.runForTest()

        env.embedder.afterEmbed = {
            if (env.embedder.embedCalls == pauseAfter) {
                env.pauses.set(setOf(PauseReason.USER))
            }
        }
        val progresses = mutableListOf<IndexProgress>()
        val paused = CompletableDeferred<Unit>()
        val job =
            launch {
                env.runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).collect { progress ->
                    progresses += progress
                    if (progress.phase == IndexPhase.PAUSED) paused.complete(Unit)
                }
            }
        paused.await()
        env.clock.advanceBy(5 * 60 * 1000L)
        env.pauses.set(emptySet())
        job.join()
        return progresses
    }
}

/** A hot pause state with one shared [PauseRule], like the process-wide implementation. */
private class RulePauseConditions : PauseConditions {
    private val rule = PauseRule()
    private val mutable = MutableStateFlow<Set<PauseReason>>(emptySet())

    override val active: Flow<Set<PauseReason>> = mutable

    fun set(signals: PauseSignals) {
        mutable.value = rule.evaluate(signals)
    }
}
