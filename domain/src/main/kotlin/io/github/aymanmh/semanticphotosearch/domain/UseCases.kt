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
import java.io.IOException
import javax.inject.Inject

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
        ): SearchResult = TODO("slice 6")
    }

class IndexMismatchException(
    val engineKey: String,
    val indexKey: String,
) : Exception()

class RunIndexing
    @Inject
    constructor(
        private val catalog: PhotoCatalog,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val engine: ModelEngine,
        private val embedderFactory: EmbedderFactory,
        private val modelFiles: ModelFiles,
        private val settings: SettingsRepository,
        private val runStore: IndexRunStore,
        private val pauses: PauseConditions,
        private val clock: Clock,
    ) {
        /** Catalog read + diff, no writes: size of toIndex + toReindex. Throws CatalogUnavailableException. Used for the > 500 escalation. */
        suspend fun pendingCount(): Int {
            val photos = catalog.allPhotos()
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
                emit(
                    progress(
                        phase = IndexPhase.DIFFING,
                        done = 0,
                        total = 0,
                        skipped = skippedCount,
                        backend = backend,
                    ),
                )

                if (modelFiles.status() == ModelStatus.MISSING) {
                    emit(aborted(AbortReason.MODEL_MISSING, backend, skippedCount))
                    return@flow
                }

                val access = catalog.accessLevel()
                if (access == PhotoAccess.NONE) {
                    emit(aborted(AbortReason.NO_PERMISSION, backend, skippedCount))
                    return@flow
                }

                val photos =
                    try {
                        catalog.allPhotos()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emit(aborted(AbortReason.CATALOG_FAILED, backend, skippedCount))
                        return@flow
                    }

                if (photos.isEmpty() && access == PhotoAccess.FULL) {
                    emit(aborted(AbortReason.EMPTY_GALLERY, backend, skippedCount))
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
                    emit(aborted(AbortReason.INDEX_MISMATCH, backend, skippedCount))
                    return@flow
                }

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
                            backend = backend,
                            eta = Eta.Single(0),
                        ),
                    )
                    return@flow
                }

                emit(
                    progress(
                        phase = IndexPhase.INDEXING,
                        done = 0,
                        total = total,
                        skipped = skippedCount,
                        backend = backend,
                    ),
                )

                var done = 0
                var batch = mutableListOf<IndexedPhoto>()
                var activeMs = 0L
                var segmentStart = clock.nowMs()
                val samples = mutableListOf<RateSample>()
                val durations = ArrayDeque<Long>()

                try {
                    engine.use(Engine.INDEXER, backend) { embedder ->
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
                                        backend = backend,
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
                                        backend = backend,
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
                                vectorIndex.upsert(batch)
                                skippedCount = failureLog.skipped().size
                                batch = mutableListOf()
                            }

                            emit(
                                progress(
                                    phase = IndexPhase.INDEXING,
                                    done = done,
                                    total = total,
                                    skipped = skippedCount,
                                    backend = backend,
                                    msPerPhoto = rollingMedian(durations),
                                    eta = eta(total - done, samples, activeMs),
                                ),
                            )
                        }

                        if (batch.isNotEmpty()) {
                            vectorIndex.upsert(batch)
                            skippedCount = failureLog.skipped().size
                            batch = mutableListOf()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: EmbedderLoadException) {
                    emit(aborted(AbortReason.ENGINE_FAILED, backend, skippedCount))
                    return@flow
                } catch (_: PhotoAccessLostException) {
                    emit(aborted(AbortReason.NO_PERMISSION, backend, skippedCount))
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
                        backend = backend,
                        msPerPhoto = rollingMedian(durations),
                        eta = Eta.Single(0),
                    ),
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
            photo: Photo,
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

        private fun mostImportant(reasons: Set<PauseReason>): PauseReason = PAUSE_PRIORITY.first { it in reasons }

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
            val PAUSE_PRIORITY =
                listOf(
                    PauseReason.USER,
                    PauseReason.LOW_BATTERY,
                    PauseReason.BATTERY_SAVER,
                    PauseReason.THERMAL,
                )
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
        suspend operator fun invoke(newVisionTokens: Int): Unit = TODO("slice 9")
    }

class ModelVerificationException : Exception()
