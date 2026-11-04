/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

class SearchPhotos
    @Inject
    constructor(
        private val engine: ModelEngine,
        private val vectorIndex: VectorIndex,
        private val vectorSearch: VectorSearch,
        private val runStore: IndexRunStore,
        private val settings: SettingsRepository,
        private val scoring: ScoringConfigProvider,
    ) {
        /** Caller debounces (~200 ms). Throws [IndexMismatchException] if engine and index keys differ. */
        suspend operator fun invoke(
            input: SearchInput,
            filters: SearchFilters,
        ): SearchResult {
            val metadata =
                vectorIndex.metadata()
                    ?: return emptyResult(indexedFraction = 0f)
            val config = scoring.forIndex(metadata.indexKey)
            val indexedFraction = indexedFraction()

            return when (input) {
                is SearchInput.Text -> {
                    engine.use(Engine.UI, preferredBackend()) { embedder ->
                        if (embedder.descriptor.indexKey != metadata.indexKey) {
                            throw IndexMismatchException(
                                engineKey = embedder.descriptor.indexKey,
                                indexKey = metadata.indexKey,
                            )
                        }
                        val query = input.query
                        val embedding = embedder.embedText(query)
                        val nameMatches =
                            vectorSearch.nameMatches(
                                queryWords = FileNameMatcher.tokenizeQuery(query),
                                filters = filters,
                                cap = config.nameMatchCap,
                            )
                        val semantic =
                            vectorSearch
                                .topK(
                                    query = embedding,
                                    filters = filters,
                                    k = config.topK,
                                    exclude = nameMatches.toSet(),
                                ).filter { it.score >= config.minScore }
                        SearchResult(
                            nameMatches = nameMatches,
                            semantic = semantic,
                            dividerIndex = Divider.index(semantic.map { it.score }.toFloatArray(), config),
                            yearSuggestion = YearDetector.detect(query),
                            indexedFraction = indexedFraction,
                        )
                    }
                }

                is SearchInput.Similar -> {
                    val source =
                        vectorIndex.get(input.source)
                            ?: return emptyResult(indexedFraction)
                    val semantic =
                        vectorSearch.topK(
                            query = source.embedding,
                            filters = filters,
                            k = config.topK,
                            exclude = setOf(input.source),
                        )
                    SearchResult(
                        nameMatches = emptyList(),
                        semantic = semantic,
                        dividerIndex = Divider.index(semantic.map { it.score }.toFloatArray(), config),
                        yearSuggestion = null,
                        indexedFraction = indexedFraction,
                    )
                }
            }
        }

        private suspend fun preferredBackend(): BackendKind =
            if (settings.settings.first().backendMode == BackendMode.GPU) {
                BackendKind.GPU
            } else {
                BackendKind.CPU
            }

        private suspend fun indexedFraction(): Float {
            val eligible = runStore.lastEligibleCount()
            if (eligible == 0) return 1f
            return (vectorIndex.count().toFloat() / eligible).coerceAtMost(1f)
        }

        private fun emptyResult(indexedFraction: Float): SearchResult =
            SearchResult(
                nameMatches = emptyList(),
                semantic = emptyList(),
                dividerIndex = null,
                yearSuggestion = null,
                indexedFraction = indexedFraction,
            )
    }

class IndexMismatchException(
    val engineKey: String,
    val indexKey: String,
) : Exception()

class RunIndexing
    @Inject
    constructor(
        private val catalog: MediaCatalog,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val engine: ModelEngine,
        private val embedderFactory: EmbedderFactory,
        private val modelFiles: ModelFiles,
        private val settings: SettingsRepository,
        private val runStore: IndexRunStore,
        private val pauses: PauseConditions,
        private val clock: Clock,
        private val stageTimings: StageTimings = StageTimings.NONE,
    ) {
        /** All eligible photos (catalog minus exclusions), for the size-based charging gate. */
        suspend fun eligibleCount(): Int {
            val photos = catalog.allMedia(includeVideos = false)
            val excluded = settings.settings.first().excludedBucketIds
            return photos.count { it.bucketId !in excluded }
        }

        /** Catalog read + diff, no writes: size of toIndex + toReindex. Throws CatalogUnavailableException. Used for the > 500 escalation. */
        suspend fun pendingCount(): Int {
            val photos = catalog.allMedia(includeVideos = false)
            val appSettings = settings.settings.first()
            val plan =
                IndexDiff.plan(
                    catalog = photos,
                    excludedBucketIds = appSettings.excludedBucketIds,
                    indexed = vectorIndex.indexedGenerations(),
                    skipped = failureLog.skipped(),
                    rebuiltVolumes = rebuiltVolumes(),
                )
            return plan.toIndex.size + plan.toReindex.size
        }

        /** One run: diff, then embed in batches of [batchSize] on [backend], checkpointing after each batch. */
        fun run(
            trigger: IndexTrigger,
            backend: BackendKind,
            batchSize: Int = 16,
        ): Flow<IndexProgress> =
            flow {
                val initialSkipped = failureLog.skipped()
                var skippedCount = initialSkipped.size
                // Before the first embed the loaded engine is the only known backend; otherwise
                // the requested one stands in until `use` hands out the embedder.
                var actualBackend: BackendKind =
                    (engine.state.value as? EngineState.Ready)?.backend ?: backend
                emit(
                    progress(
                        phase = IndexPhase.DIFFING,
                        done = 0,
                        total = 0,
                        skipped = skippedCount,
                        backend = actualBackend,
                    ),
                )

                if (modelFiles.status() == ModelStatus.MISSING) {
                    emit(aborted(AbortReason.MODEL_MISSING, actualBackend, skippedCount))
                    return@flow
                }

                val access = catalog.accessLevel()
                if (access == PhotoAccess.NONE) {
                    emit(aborted(AbortReason.NO_PERMISSION, actualBackend, skippedCount))
                    return@flow
                }

                val photos =
                    try {
                        catalog.allMedia(includeVideos = false)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emit(aborted(AbortReason.CATALOG_FAILED, actualBackend, skippedCount))
                        return@flow
                    }

                if (photos.isEmpty() && access == PhotoAccess.FULL) {
                    emit(aborted(AbortReason.EMPTY_GALLERY, actualBackend, skippedCount))
                    return@flow
                }

                val appSettings = settings.settings.first()
                val expected =
                    IndexMetadata.from(
                        embedderFactory.descriptorFor(appSettings.visionTokens),
                        clock.nowMs(),
                    )
                val storedMetadata = vectorIndex.metadata()
                if (storedMetadata == null) {
                    vectorIndex.resetFor(expected)
                } else if (storedMetadata.indexKey != expected.indexKey) {
                    emit(aborted(AbortReason.INDEX_MISMATCH, actualBackend, skippedCount))
                    return@flow
                }
                // Record the scope the run covers at the start, before the model/GPU load, so the
                // banner's queued decision never compares against a stale previous run (9.4).
                runStore.setLastEligibleCount(
                    photos.count { it.bucketId !in appSettings.excludedBucketIds },
                )
                runStore.setLastExcludedCount(
                    photos.count { it.bucketId in appSettings.excludedBucketIds },
                )
                runStore.setLastAccessLevel(access)

                val plan =
                    IndexDiff.plan(
                        catalog = photos,
                        excludedBucketIds = appSettings.excludedBucketIds,
                        indexed = vectorIndex.indexedGenerations(),
                        skipped = initialSkipped,
                        rebuiltVolumes = rebuiltVolumes(),
                    )

                applyRemovals(
                    access = access,
                    removable = removableIds(plan.toRemove),
                    indexedCount = vectorIndex.count(),
                )
                runStore.setLastEligibleCount(
                    photos.count { it.bucketId !in appSettings.excludedBucketIds },
                )
                runStore.setLastExcludedCount(
                    photos.count { it.bucketId in appSettings.excludedBucketIds },
                )
                runStore.setLastAccessLevel(access)

                val photosById = photos.associateBy { it.id }
                val idsToProcess = plan.toReindex + plan.toIndex
                val total = idsToProcess.size

                if (total == 0) {
                    storeCompletion(trigger)
                    emit(
                        progress(
                            phase = IndexPhase.DONE,
                            done = 0,
                            total = 0,
                            skipped = skippedCount,
                            backend = actualBackend,
                            eta = Eta.Single(0),
                        ),
                    )
                    return@flow
                }

                var done = 0
                var batch = mutableListOf<IndexedPhoto>()
                var activeMs = 0L
                var segmentStart = clock.nowMs()
                val samples = mutableListOf<RateSample>()
                val durations = ArrayDeque<Long>()

                emit(
                    progress(
                        phase = IndexPhase.LOADING_MODEL,
                        done = 0,
                        total = total,
                        skipped = skippedCount,
                        backend = actualBackend,
                    ),
                )

                try {
                    engine.use(Engine.INDEXER, backend) { embedder ->
                        // Report the backend that actually embeds, not the requested one.
                        actualBackend = embedder.backend
                        if (actualBackend == BackendKind.GPU) {
                            emit(
                                progress(
                                    phase = IndexPhase.PREPARING_GPU,
                                    done = 0,
                                    total = total,
                                    skipped = skippedCount,
                                    backend = actualBackend,
                                ),
                            )
                        }
                        emit(
                            progress(
                                phase = IndexPhase.INDEXING,
                                done = 0,
                                total = total,
                                skipped = skippedCount,
                                backend = actualBackend,
                            ),
                        )
                        for (id in idsToProcess) {
                            currentCoroutineContext().ensureActive()

                            var now = clock.nowMs()
                            activeMs += now - segmentStart
                            segmentStart = now

                            val activePauses = pauses.active.first()
                            if (activePauses.isNotEmpty()) {
                                emit(
                                    progress(
                                        phase = IndexPhase.PAUSED,
                                        done = done,
                                        total = total,
                                        skipped = skippedCount,
                                        backend = actualBackend,
                                        msPerPhoto = rollingMedian(durations),
                                        eta = eta(total - done, samples, activeMs),
                                        pause = mostImportant(activePauses),
                                    ),
                                )
                                pauses.active.first { it.isEmpty() }
                                segmentStart = clock.nowMs()
                                emit(
                                    progress(
                                        phase = IndexPhase.INDEXING,
                                        done = done,
                                        total = total,
                                        skipped = skippedCount,
                                        backend = actualBackend,
                                        msPerPhoto = rollingMedian(durations),
                                        eta = eta(total - done, samples, activeMs),
                                    ),
                                )
                            }

                            if (batchSize > 0 && done > 0 && done % batchSize == 0) {
                                requirePhotoAccess()
                            }

                            val photo = photosById[id] ?: continue
                            var indexedPhoto: IndexedPhoto? = null

                            val readStartMs = clock.nowMs()
                            val encoded =
                                try {
                                    catalog.readImage(id)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: ImageDecodeException) {
                                    skippedCount = recordFailure(photo, FailureReason.DECODE)
                                    null
                                } catch (_: IOException) {
                                    requirePhotoAccess()
                                    skippedCount = recordFailure(photo, FailureReason.IO)
                                    null
                                } catch (_: Exception) {
                                    skippedCount = recordFailure(photo, FailureReason.UNKNOWN)
                                    null
                                }
                            if (encoded != null) {
                                stageTimings.record(IndexStage.READ, clock.nowMs() - readStartMs)
                            }

                            if (encoded != null) {
                                val embedStartMs = clock.nowMs()
                                try {
                                    indexedPhoto =
                                        IndexedPhoto(
                                            id = photo.id,
                                            volume = photo.volume,
                                            embedding = embedder.embedImage(encoded),
                                            backend = embedder.backend,
                                            generationModified = photo.generationModified,
                                            dateTakenMs = photo.dateTakenMs,
                                            bucketId = photo.bucketId,
                                            displayName = photo.displayName,
                                        )
                                    stageTimings.record(IndexStage.EMBED, clock.nowMs() - embedStartMs)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (loadFailure: EmbedderLoadException) {
                                    throw loadFailure
                                } catch (_: Exception) {
                                    skippedCount = recordFailure(photo, FailureReason.EMBED)
                                }
                            }

                            done++
                            now = clock.nowMs()
                            val duration = (now - segmentStart).coerceAtLeast(0L)
                            activeMs += duration
                            segmentStart = now
                            durations.addLast(duration)
                            if (durations.size > ROLLING_MEDIAN_SAMPLES) durations.removeFirst()
                            samples += RateSample(activeMs, done)

                            if (indexedPhoto != null) batch += indexedPhoto
                            if (batch.size >= batchSize) {
                                upsertTimed(batch)
                                skippedCount = failureLog.skipped().size
                                batch = mutableListOf()
                            }

                            emit(
                                progress(
                                    phase = IndexPhase.INDEXING,
                                    done = done,
                                    total = total,
                                    skipped = skippedCount,
                                    backend = actualBackend,
                                    msPerPhoto = rollingMedian(durations),
                                    eta = eta(total - done, samples, activeMs),
                                ),
                            )
                        }

                        if (batch.isNotEmpty()) {
                            upsertTimed(batch)
                            skippedCount = failureLog.skipped().size
                            batch = mutableListOf()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: EmbedderLoadException) {
                    emit(aborted(AbortReason.ENGINE_FAILED, actualBackend, skippedCount))
                    return@flow
                } catch (_: PhotoAccessLostException) {
                    emit(aborted(AbortReason.NO_PERMISSION, actualBackend, skippedCount))
                    return@flow
                } finally {
                    engine.release(Engine.INDEXER)
                }

                storeCompletion(trigger)
                emit(
                    progress(
                        phase = IndexPhase.DONE,
                        done = done,
                        total = total,
                        skipped = skippedCount,
                        backend = actualBackend,
                        msPerPhoto = rollingMedian(durations),
                        eta = Eta.Single(0),
                    ),
                )
            }

        private suspend fun upsertTimed(batch: List<IndexedPhoto>) {
            val startMs = clock.nowMs()
            vectorIndex.upsert(batch)
            stageTimings.record(
                stage = IndexStage.UPSERT,
                durationMs = clock.nowMs() - startMs,
                photosInBatch = batch.size,
            )
        }

        private suspend fun rebuiltVolumes(): Set<String> {
            val storedVersions = runStore.mediaStoreVersions()
            return catalog
                .volumeVersions()
                .filter { (volume, version) ->
                    val stored = storedVersions[volume]
                    stored != null && stored != version
                }.keys
        }

        private suspend fun removableIds(toRemove: Set<MediaId>): Set<MediaId> {
            if (toRemove.isEmpty()) return emptySet()
            val mounted = catalog.mountedVolumes()
            val volumes = vectorIndex.indexedVolumes()
            return toRemove.filterTo(mutableSetOf()) { volumes[it] in mounted }
        }

        private suspend fun applyRemovals(
            access: PhotoAccess,
            removable: Set<MediaId>,
            indexedCount: Int,
        ) {
            if (removable.isEmpty()) {
                runStore.setPendingMassRemoval(null)
                return
            }

            if (access == PhotoAccess.PARTIAL) {
                runStore.setPendingMassRemoval(null)
                vectorIndex.delete(removable)
                return
            }

            val massRemoval = removable.size.toLong() * 10 > indexedCount.toLong() * 3 && removable.size > MASS_REMOVAL_MIN_COUNT
            if (!massRemoval) {
                runStore.setPendingMassRemoval(null)
                vectorIndex.delete(removable)
                return
            }

            val now = clock.nowMs()
            val pending = runStore.pendingMassRemoval()
            if (pending == null) {
                runStore.setPendingMassRemoval(PendingMassRemoval(count = removable.size, firstSeenMs = now))
                return
            }

            val similar = removable.size.toLong() * 10 in (pending.count.toLong() * 9)..(pending.count.toLong() * 11)
            when {
                !similar -> {
                    runStore.setPendingMassRemoval(PendingMassRemoval(count = removable.size, firstSeenMs = now))
                }

                now - pending.firstSeenMs >= MASS_REMOVAL_CONFIRM_MS -> {
                    runStore.setPendingMassRemoval(null)
                    vectorIndex.delete(removable)
                }

                else -> {
                    // Keep the pending value; wait for the confirmation window to pass.
                }
            }
        }

        private suspend fun storeCompletion(trigger: IndexTrigger) {
            runStore.setMediaStoreVersions(catalog.volumeVersions())
            if (trigger == IndexTrigger.APP_OPEN ||
                trigger == IndexTrigger.PERIODIC ||
                trigger == IndexTrigger.RETRY_SKIPPED
            ) {
                runStore.setLastUpdateCompletedMs(clock.nowMs())
            }
        }

        private suspend fun recordFailure(
            photo: MediaItem,
            reason: FailureReason,
        ): Int {
            failureLog.recordFailure(photo.id, photo.generationModified, reason)
            return failureLog.skipped().size
        }

        private fun eta(
            remaining: Int,
            samples: List<RateSample>,
            elapsedMs: Long,
        ): Eta = EtaEstimator.estimate(remaining = remaining, samples = samples, elapsedMs = elapsedMs)

        private fun rollingMedian(durations: ArrayDeque<Long>): Float? {
            if (durations.isEmpty()) return null
            val sorted = durations.sorted()
            val middle = sorted.size / 2
            val median =
                if (sorted.size % 2 == 0) {
                    (sorted[middle - 1] + sorted[middle]) / 2.0
                } else {
                    sorted[middle].toDouble()
                }
            return median.toFloat()
        }

        private fun mostImportant(reasons: Set<PauseReason>): PauseReason = mostImportantPause(reasons) ?: PauseReason.THERMAL

        private fun progress(
            phase: IndexPhase,
            done: Int,
            total: Int,
            skipped: Int,
            backend: BackendKind?,
            msPerPhoto: Float? = null,
            eta: Eta = Eta.Unknown,
            pause: PauseReason? = null,
            abort: AbortReason? = null,
        ): IndexProgress =
            IndexProgress(
                phase = phase,
                done = done,
                total = total,
                skipped = skipped,
                backend = backend,
                msPerPhoto = msPerPhoto,
                eta = eta,
                pause = pause,
                abort = abort,
            )

        private fun requirePhotoAccess() {
            if (catalog.accessLevel() == PhotoAccess.NONE) throw PhotoAccessLostException()
        }

        private fun aborted(
            reason: AbortReason,
            backend: BackendKind?,
            skipped: Int,
        ): IndexProgress =
            progress(
                phase = IndexPhase.ABORTED,
                done = 0,
                total = 0,
                skipped = skipped,
                backend = backend,
                abort = reason,
            )

        private companion object {
            const val MASS_REMOVAL_MIN_COUNT = 500
            const val MASS_REMOVAL_CONFIRM_MS = 10 * 60 * 1000L
            const val ROLLING_MEDIAN_SAMPLES = 20
        }
    }

private class PhotoAccessLostException : Exception()

enum class IndexTrigger {
    FIRST_INDEX,
    APP_OPEN,
    PERIODIC,
    RETRY_SKIPPED,
    REINDEX,
}

data class IndexProgress(
    val phase: IndexPhase,
    val done: Int,
    val total: Int,
    val skipped: Int,
    val backend: BackendKind?,
    val msPerPhoto: Float?, // rolling median
    val eta: Eta,
    val pause: PauseReason?,
    val abort: AbortReason?, // non-null only when phase == ABORTED
)

enum class IndexPhase {
    DIFFING,
    LOADING_MODEL,
    PREPARING_GPU,
    INDEXING,
    PAUSED,
    SWITCHING_BACKEND,
    DONE,
    ABORTED,
}

enum class PauseReason {
    THERMAL,
    LOW_BATTERY,
    BATTERY_SAVER,
    USER,
}

enum class AbortReason {
    NO_PERMISSION,
    CATALOG_FAILED,
    EMPTY_GALLERY,
    MODEL_MISSING,
    ENGINE_FAILED,
    INDEX_MISMATCH,
}

/**
 * Re-checks access after a permission result / resume and requests the update only when the
 * reconciled index actually needs one (slice 9.4). Idempotent and serialized; Home no longer
 * requests from its own re-check.
 */
@Singleton
class RecheckAccess
    @Inject
    constructor(
        private val reconcile: IndexReconciler,
        private val indexing: IndexingControl,
        private val settings: SettingsRepository,
        private val modelFiles: ModelFiles,
    ) {
        private val mutex = Mutex()

        suspend operator fun invoke() {
            mutex.withLock {
                if (!settings.settings.first().onboardingDone) return@withLock
                if (modelFiles.status() != ModelStatus.READY) return@withLock
                val result = reconcile()
                if (result is ReconcileResult.Changed && result.indexingNeeded) {
                    indexing.request(IndexTrigger.APP_OPEN)
                }
            }
        }
    }

class ChangeModel
    @Inject
    constructor(
        private val modelFiles: ModelFiles,
        private val embedderFactory: EmbedderFactory,
        private val vectorIndex: VectorIndex,
        private val settings: SettingsRepository,
        private val engine: ModelEngine,
        private val indexing: IndexingControl,
        private val clock: Clock,
    ) {
        /** Throws [ModelVerificationException] if the model file fails verification; nothing is changed then. */
        suspend operator fun invoke(newVisionTokens: Int) {
            if (!modelFiles.verify()) throw ModelVerificationException()
            indexing.withIndexingStopped {
                vectorIndex.resetFor(
                    IndexMetadata.from(
                        embedderFactory.descriptorFor(newVisionTokens),
                        clock.nowMs(),
                    ),
                )
                settings.update { it.copy(visionTokens = newVisionTokens) }
                engine.unload()
            }
            indexing.request(IndexTrigger.REINDEX)
        }
    }

class ModelVerificationException : Exception()
