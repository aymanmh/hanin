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
                                    exclude = nameMatches.mapTo(HashSet()) { it.id },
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
                    // A photo's stored vector, or the video frame at frameMs (its first stored
                    // frame when null). An unindexed item returns null and gives an empty result.
                    val sourceEmbedding =
                        vectorIndex.get(input.source)?.embedding
                            ?: vectorIndex.frame(input.source, input.frameMs ?: 0)?.embedding
                            ?: return emptyResult(indexedFraction)
                    val semantic =
                        vectorSearch.topK(
                            query = sourceEmbedding,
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
            // The scope can change without a run (turning videos off deletes their rows and
            // requests no trigger), so count only the kinds the current setting includes.
            val indexVideos = settings.settings.first().indexVideos
            val eligible = runStore.lastEligibleCounts().total(indexVideos)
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
        private val frames: VideoFrameSource,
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
        /** Work units of the plan (toIndex + toReindex), for the size-based charging gate. */
        suspend fun pendingCount(): Int = pendingScope().units

        /** The whole pending plan: work units, items and whether it contains videos. */
        suspend fun pendingScope(): IndexScope {
            val appSettings = settings.settings.first()
            val media = catalog.allMedia(includeVideos = appSettings.indexVideos && catalog.videoAccess())
            val plan =
                IndexDiff.plan(
                    catalog = media,
                    excludedBucketIds = appSettings.excludedBucketIds,
                    indexed = vectorIndex.indexedGenerations(),
                    skipped = failureLog.skipped(),
                    rebuiltVolumes = rebuiltVolumes(),
                )
            return scopeOf(plan.toReindex + plan.toIndex, media)
        }

        /** Work units of every eligible item, for FIRST_INDEX/REINDEX and the charging gate. */
        suspend fun eligibleCount(): Int = eligibleScope().units

        suspend fun eligibleScope(): IndexScope {
            val appSettings = settings.settings.first()
            val media = catalog.allMedia(includeVideos = appSettings.indexVideos && catalog.videoAccess())
            val eligible = media.filter { it.bucketId !in appSettings.excludedBucketIds }
            return scopeOf(eligible.map { it.id }, eligible)
        }

        private fun scopeOf(
            ids: List<MediaId>,
            media: List<MediaItem>,
        ): IndexScope {
            val byId = media.associateBy { it.id }
            val items = ids.mapNotNull { byId[it] }
            return IndexScope(
                units = items.sumOf { WorkUnits.of(it) },
                items = items.size,
                hasVideos = items.any { it.kind == MediaKind.VIDEO },
            )
        }

        /** One run: diff, then embed photos in batches of [batchSize] and videos one at a time on [backend]. */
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

                val appSettings = settings.settings.first()
                val includeVideos = appSettings.indexVideos && catalog.videoAccess()
                val media =
                    try {
                        catalog.allMedia(includeVideos = includeVideos)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emit(aborted(AbortReason.CATALOG_FAILED, actualBackend, skippedCount))
                        return@flow
                    }

                // Rev. 4.0: the guard counts items, so a video-only gallery is not empty.
                if (media.isEmpty() && access == PhotoAccess.FULL) {
                    emit(aborted(AbortReason.EMPTY_GALLERY, actualBackend, skippedCount))
                    return@flow
                }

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
                recordScope(media, appSettings, access)

                val indexedGenerations = vectorIndex.indexedGenerations()
                val plan =
                    IndexDiff.plan(
                        catalog = media,
                        excludedBucketIds = appSettings.excludedBucketIds,
                        indexed = indexedGenerations,
                        skipped = initialSkipped,
                        rebuiltVolumes = rebuiltVolumes(),
                    )

                val eligibleIds =
                    media
                        .filter { it.bucketId !in appSettings.excludedBucketIds }
                        .mapTo(mutableSetOf()) { it.id }
                val indexedVolumes = vectorIndex.indexedVolumes()
                val keepVideosWithoutAccess = appSettings.indexVideos && !includeVideos
                applyRemovals(
                    access = access,
                    removable = removableIds(plan.toRemove, indexedVolumes, keepVideosWithoutAccess),
                    indexedCount = vectorIndex.count(),
                )
                // Failure-only rows have no vector row, so the diff cannot see them. Remove those
                // whose item is no longer eligible; a video failure follows the video rule above.
                val failureOnlyRemovals =
                    failureLog
                        .failureKinds()
                        .filter { (id, kind) ->
                            id !in indexedGenerations &&
                                id !in eligibleIds &&
                                !(keepVideosWithoutAccess && kind == MediaKind.VIDEO)
                        }.keys
                if (failureOnlyRemovals.isNotEmpty()) vectorIndex.delete(failureOnlyRemovals)
                recordScope(media, appSettings, access)

                val byId = media.associateBy { it.id }
                val photoIds =
                    (plan.toReindex + plan.toIndex).filter { byId[it]?.kind == MediaKind.PHOTO }
                val videoIds =
                    (plan.toReindex + plan.toIndex).filter { byId[it]?.kind == MediaKind.VIDEO }
                val photosTotal = photoIds.size
                val videosTotal = videoIds.size
                val total =
                    (photoIds + videoIds).sumOf { id ->
                        byId[id]?.let { WorkUnits.of(it) } ?: 0
                    }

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
                var photosDone = 0
                var videosDone = 0
                var kind: MediaKind? =
                    when {
                        photosTotal > 0 -> MediaKind.PHOTO
                        videosTotal > 0 -> MediaKind.VIDEO
                        else -> null
                    }
                var batch = mutableListOf<IndexedPhoto>()
                var activeMs = 0L
                var segmentStart = clock.nowMs()
                val samples = mutableListOf<RateSample>()
                val durations = ArrayDeque<Long>()

                fun markActive() {
                    val now = clock.nowMs()
                    activeMs += (now - segmentStart).coerceAtLeast(0L)
                    segmentStart = now
                }

                fun consumeUnit() {
                    done++
                    markActive()
                    samples += RateSample(activeMs, done)
                }

                suspend fun emitIndexing() {
                    emit(
                        progress(
                            phase = IndexPhase.INDEXING,
                            done = done,
                            total = total,
                            skipped = skippedCount,
                            backend = actualBackend,
                            msPerPhoto = rollingMedian(durations),
                            eta = eta(total - done, samples, activeMs),
                            kind = kind,
                            photosDone = photosDone,
                            photosTotal = photosTotal,
                            videosDone = videosDone,
                            videosTotal = videosTotal,
                        ),
                    )
                }

                suspend fun pauseIfNeeded() {
                    val activePauses = pauses.active.first()
                    if (activePauses.isEmpty()) return
                    markActive()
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
                            kind = kind,
                            photosDone = photosDone,
                            photosTotal = photosTotal,
                            videosDone = videosDone,
                            videosTotal = videosTotal,
                        ),
                    )
                    pauses.active.first { it.isEmpty() }
                    segmentStart = clock.nowMs()
                    emitIndexing()
                }

                suspend fun flushPhotoBatch() {
                    if (batch.isEmpty()) return
                    upsertTimed(batch)
                    skippedCount = failureLog.skipped().size
                    batch = mutableListOf()
                }

                emit(
                    progress(
                        phase = IndexPhase.LOADING_MODEL,
                        done = 0,
                        total = total,
                        skipped = skippedCount,
                        backend = actualBackend,
                        photosTotal = photosTotal,
                        videosTotal = videosTotal,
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
                                    photosTotal = photosTotal,
                                    videosTotal = videosTotal,
                                ),
                            )
                        }
                        kind = if (photosTotal > 0) MediaKind.PHOTO else MediaKind.VIDEO
                        emitIndexing()

                        for (id in photoIds) {
                            currentCoroutineContext().ensureActive()
                            pauseIfNeeded()

                            if (batchSize > 0 && photosDone > 0 && photosDone % batchSize == 0) {
                                requirePhotoAccess()
                            }

                            val photo = byId[id] ?: continue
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
                                    val embedMs = clock.nowMs() - embedStartMs
                                    stageTimings.record(IndexStage.EMBED, embedMs)
                                    durations.addLast(embedMs)
                                    if (durations.size > ROLLING_MEDIAN_SAMPLES) durations.removeFirst()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (loadFailure: EmbedderLoadException) {
                                    throw loadFailure
                                } catch (_: Exception) {
                                    skippedCount = recordFailure(photo, FailureReason.EMBED)
                                }
                            }

                            consumeUnit()
                            photosDone++

                            if (indexedPhoto != null) batch += indexedPhoto
                            if (batch.size >= batchSize) flushPhotoBatch()

                            emitIndexing()
                        }

                        // The photo/video boundary is a checkpoint: a partial photo batch is saved
                        // before the first video starts.
                        flushPhotoBatch()

                        if (videoIds.isNotEmpty()) {
                            kind = MediaKind.VIDEO
                            emitIndexing()
                        }

                        for (id in videoIds) {
                            currentCoroutineContext().ensureActive()
                            pauseIfNeeded()
                            requirePhotoAccess()

                            val video = byId[id] ?: continue
                            val units = WorkUnits.of(video)
                            val times = FrameSampler.times(video.durationMs)
                            var consumedUnits = 0
                            var videoFailed = false
                            var reader: VideoFrameReader? = null

                            fun consumeVideoUnit() {
                                consumeUnit()
                                consumedUnits++
                            }

                            try {
                                if (video.durationMs <= 0) {
                                    skippedCount = recordSkippedFailure(video, FailureReason.DECODE)
                                    videoFailed = true
                                } else {
                                    reader =
                                        try {
                                            frames.open(id)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: ImageDecodeException) {
                                            skippedCount = recordSkippedFailure(video, FailureReason.DECODE)
                                            videoFailed = true
                                            null
                                        } catch (_: IOException) {
                                            requirePhotoAccess()
                                            skippedCount = recordFailure(video, FailureReason.IO)
                                            videoFailed = true
                                            null
                                        } catch (_: Exception) {
                                            skippedCount = recordFailure(video, FailureReason.UNKNOWN)
                                            videoFailed = true
                                            null
                                        }

                                    if (reader != null) {
                                        val kept = mutableListOf<IndexedFrame>()
                                        var lastKeptHash: Long? = null
                                        for ((index, timeMs) in times.withIndex()) {
                                            currentCoroutineContext().ensureActive()
                                            pauseIfNeeded()

                                            val extractStartMs = clock.nowMs()
                                            val frame =
                                                try {
                                                    reader.frameAt(timeMs)
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (_: ImageDecodeException) {
                                                    if (index == 0) {
                                                        // The first frame failing means the video cannot be indexed.
                                                        skippedCount = recordSkippedFailure(video, FailureReason.DECODE)
                                                        videoFailed = true
                                                        null
                                                    } else {
                                                        // A later frame is left out; the video keeps the rest.
                                                        stageTimings.recordFrameFailure()
                                                        consumeVideoUnit()
                                                        null
                                                    }
                                                } catch (_: IOException) {
                                                    requirePhotoAccess()
                                                    skippedCount = recordFailure(video, FailureReason.IO)
                                                    videoFailed = true
                                                    null
                                                } catch (_: Exception) {
                                                    skippedCount = recordFailure(video, FailureReason.UNKNOWN)
                                                    videoFailed = true
                                                    null
                                                }

                                            if (frame != null) {
                                                val hash =
                                                    try {
                                                        FrameHash.dHash(frame.luma)
                                                    } catch (cancelled: CancellationException) {
                                                        throw cancelled
                                                    } catch (_: Exception) {
                                                        skippedCount = recordFailure(video, FailureReason.UNKNOWN)
                                                        videoFailed = true
                                                        null
                                                    }
                                                if (hash != null) {
                                                    stageTimings.record(IndexStage.EXTRACT, clock.nowMs() - extractStartMs)
                                                    val duplicate =
                                                        lastKeptHash?.let { FrameHash.isNearDuplicate(hash, it) } == true
                                                    if (duplicate) {
                                                        stageTimings.recordFrame(embedded = false)
                                                        consumeVideoUnit()
                                                    } else {
                                                        val embedStartMs = clock.nowMs()
                                                        try {
                                                            val embedding = embedder.embedImage(frame.image)
                                                            val embedMs = clock.nowMs() - embedStartMs
                                                            stageTimings.record(IndexStage.EMBED, embedMs)
                                                            durations.addLast(embedMs)
                                                            if (durations.size > ROLLING_MEDIAN_SAMPLES) durations.removeFirst()
                                                            stageTimings.recordFrame(embedded = true)
                                                            kept += IndexedFrame(timeMs, embedding, embedder.backend)
                                                            lastKeptHash = hash
                                                            consumeVideoUnit()
                                                        } catch (cancelled: CancellationException) {
                                                            throw cancelled
                                                        } catch (loadFailure: EmbedderLoadException) {
                                                            throw loadFailure
                                                        } catch (_: Exception) {
                                                            skippedCount = recordFailure(video, FailureReason.EMBED)
                                                            videoFailed = true
                                                        }
                                                    }
                                                }
                                            }

                                            emitIndexing()
                                            if (videoFailed) break
                                        }

                                        if (!videoFailed && kept.isNotEmpty()) {
                                            vectorIndex.upsertVideo(
                                                IndexedVideo(
                                                    id = video.id,
                                                    volume = video.volume,
                                                    generationModified = video.generationModified,
                                                    dateTakenMs = video.dateTakenMs,
                                                    bucketId = video.bucketId,
                                                    displayName = video.displayName,
                                                    durationMs = video.durationMs,
                                                    frames = kept,
                                                ),
                                            )
                                        } else if (!videoFailed) {
                                            // Zero decodable frames: final on the first attempt (13.4 C).
                                            skippedCount = recordSkippedFailure(video, FailureReason.DECODE)
                                            videoFailed = true
                                        }
                                    }
                                }

                                while (consumedUnits < units) consumeVideoUnit()
                                videosDone++
                                emitIndexing()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } finally {
                                reader?.close()
                            }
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
                        done = total,
                        total = total,
                        skipped = skippedCount,
                        backend = actualBackend,
                        msPerPhoto = rollingMedian(durations),
                        eta = Eta.Single(0),
                        photosDone = photosTotal,
                        photosTotal = photosTotal,
                        videosDone = videosTotal,
                        videosTotal = videosTotal,
                    ),
                )
            }

        private suspend fun recordScope(
            media: List<MediaItem>,
            appSettings: AppSettings,
            access: PhotoAccess,
        ) {
            runStore.setLastEligibleCounts(
                EligibleCounts(
                    photos =
                        media.count {
                            it.kind == MediaKind.PHOTO && it.bucketId !in appSettings.excludedBucketIds
                        },
                    videos =
                        media.count {
                            it.kind == MediaKind.VIDEO && it.bucketId !in appSettings.excludedBucketIds
                        },
                ),
            )
            // The stored "excluded" count is the banner's photo count; eligibility itself counts items.
            runStore.setLastExcludedCount(
                media.count { it.kind == MediaKind.PHOTO && it.bucketId in appSettings.excludedBucketIds },
            )
            runStore.setLastAccessLevel(access)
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

        private suspend fun removableIds(
            toRemove: Set<MediaId>,
            indexedVolumes: Map<MediaId, String>,
            keepVideosWithoutAccess: Boolean,
        ): Set<MediaId> {
            if (toRemove.isEmpty()) return emptySet()
            val mounted = catalog.mountedVolumes()
            val removable =
                toRemove.filterTo(mutableSetOf()) { id ->
                    indexedVolumes[id]?.let { it in mounted } == true
                }
            if (!keepVideosWithoutAccess) return removable
            // Rev. 4.0: with indexVideos on but no video permission, indexed videos are treated
            // like vectors on an unmounted volume: never removed.
            return removable
                .filterTo(mutableSetOf()) { id -> vectorIndex.getVideo(id) == null }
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
            item: MediaItem,
            reason: FailureReason,
        ): Int {
            failureLog.recordFailure(item.id, item.kind, item.generationModified, reason)
            return failureLog.skipped().size
        }

        /**
         * A video with zero decodable frames can never be indexed, so it is skipped at once
         * (13.4 C): one failure row, visible on the Skipped screen and in the count, instead of
         * three silent retries.
         */
        private suspend fun recordSkippedFailure(
            item: MediaItem,
            reason: FailureReason,
        ): Int {
            failureLog.recordSkipped(item.id, item.kind, item.generationModified, reason)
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
            kind: MediaKind? = null,
            photosDone: Int = 0,
            photosTotal: Int = 0,
            videosDone: Int = 0,
            videosTotal: Int = 0,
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
                kind = kind,
                photosDone = photosDone,
                photosTotal = photosTotal,
                videosDone = videosDone,
                videosTotal = videosTotal,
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

data class IndexScope(
    val units: Int,
    val items: Int,
    val hasVideos: Boolean,
)

data class IndexProgress(
    val phase: IndexPhase,
    val done: Int, // work units
    val total: Int, // work units
    val skipped: Int,
    val backend: BackendKind?,
    val msPerPhoto: Float?, // rolling median per embed (photo or frame)
    val eta: Eta,
    val pause: PauseReason?,
    val abort: AbortReason?, // non-null only when phase == ABORTED
    // rev. 4.0
    val kind: MediaKind? = null, // part of the plan being worked on; null in DIFFING/loading/done
    val photosDone: Int = 0,
    val photosTotal: Int = 0,
    val videosDone: Int = 0,
    val videosTotal: Int = 0,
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
