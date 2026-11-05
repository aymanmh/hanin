/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain.fake

import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.EligibleCounts
import io.github.aymanmh.semanticphotosearch.domain.Embedder
import io.github.aymanmh.semanticphotosearch.domain.EmbedderDescriptor
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.EncodedImage
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.FailureReason
import io.github.aymanmh.semanticphotosearch.domain.FileNameMatcher
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.ImageDecodeException
import io.github.aymanmh.semanticphotosearch.domain.IndexMetadata
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.IndexedFrame
import io.github.aymanmh.semanticphotosearch.domain.IndexedPhoto
import io.github.aymanmh.semanticphotosearch.domain.IndexedVideo
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.NameMatch
import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PendingMassRemoval
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.ScoredItem
import io.github.aymanmh.semanticphotosearch.domain.SearchFilters
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.SkippedPhoto
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import io.github.aymanmh.semanticphotosearch.domain.VectorSearch
import io.github.aymanmh.semanticphotosearch.domain.VideoFrame
import io.github.aymanmh.semanticphotosearch.domain.VideoFrameReader
import io.github.aymanmh.semanticphotosearch.domain.VideoFrameSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object FakeDescriptors {
    fun forTokens(visionTokens: Int): EmbedderDescriptor =
        EmbedderDescriptor(
            modelId = "test-model",
            runtime = "test-runtime",
            runtimeVersion = "0.0-test",
            quantization = "test",
            visionTokens = visionTokens,
            dims = 768,
            queryPrefix = "test: ",
        )
}

class FakePhotoCatalog(
    val photos: MutableList<MediaItem> = mutableListOf(),
    var access: PhotoAccess = PhotoAccess.FULL,
) : MediaCatalog {
    var allMediaFailure: Throwable? = null
    var allMediaCalls: Int = 0
    var videoAccessValue: Boolean = true
    val readImageCalls: MutableList<MediaId> = mutableListOf()
    var imageFailure: (MediaId) -> Throwable? = { null }

    val mounted: MutableSet<String> = mutableSetOf("external_primary")
    val versions: MutableMap<String, String> = mutableMapOf("external_primary" to "1")

    override suspend fun allMedia(includeVideos: Boolean): List<MediaItem> {
        allMediaCalls++
        allMediaFailure?.let { throw it }
        return photos.filter { includeVideos || it.kind == MediaKind.PHOTO }
    }

    override suspend fun folders(includeVideos: Boolean): List<Folder> =
        photos
            .filter { includeVideos || it.kind == MediaKind.PHOTO }
            .groupBy { it.bucketId }
            .map { (bucketId, bucketPhotos) ->
                Folder(
                    bucketId = bucketId,
                    name = bucketPhotos.first().bucketName,
                    photoCount = bucketPhotos.count { it.kind == MediaKind.PHOTO },
                    videoCount = bucketPhotos.count { it.kind == MediaKind.VIDEO },
                )
            }.sortedWith(
                compareBy<Folder> { it.name.lowercase() }.thenBy { it.bucketId },
            )

    override suspend fun readImage(id: MediaId): EncodedImage {
        readImageCalls += id
        imageFailure(id)?.let { throw it }
        return EncodedImage(id.value.toString().toByteArray())
    }

    override fun accessLevel(): PhotoAccess = access

    override fun videoAccess(): Boolean = videoAccessValue

    override fun mountedVolumes(): Set<String> = mounted.toSet()

    override fun volumeVersions(): Map<String, String> = versions.toMap()
}

class FakeVectorIndex : VectorIndex {
    var metadataValue: IndexMetadata? = null
    val rows: MutableMap<MediaId, IndexedPhoto> = LinkedHashMap()
    val videoRows: MutableMap<MediaId, IndexedVideo> = LinkedHashMap()
    val upsertCalls: MutableList<List<IndexedPhoto>> = mutableListOf()
    val upsertVideoCalls: MutableList<IndexedVideo> = mutableListOf()
    val deleteCalls: MutableList<Set<MediaId>> = mutableListOf()
    val resetCalls: MutableList<IndexMetadata> = mutableListOf()
    val frameCalls: MutableList<Pair<MediaId, Long>> = mutableListOf()
    var deleteAllVideosCalls: Int = 0
    private val changesFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 64)

    /** Optional shared event log used to assert use-case ordering (U-CHANGE). */
    var events: MutableList<String>? = null

    /** Invoked at the start of [resetFor]; lets a test observe the surrounding state. */
    var onResetFor: (() -> Unit)? = null

    /** Invoked at the start of [deleteAllVideos]; lets a test observe the surrounding state. */
    var onDeleteAllVideos: (() -> Unit)? = null

    fun seed(photo: IndexedPhoto) {
        rows[photo.id] = photo
    }

    fun seedVideo(video: IndexedVideo) {
        videoRows[video.id] = video
    }

    override suspend fun metadata(): IndexMetadata? = metadataValue

    override suspend fun resetFor(new: IndexMetadata) {
        onResetFor?.invoke()
        events?.add("reset")
        resetCalls += new
        rows.clear()
        videoRows.clear()
        metadataValue = new
        changesFlow.tryEmit(Unit)
    }

    override suspend fun upsert(photos: List<IndexedPhoto>) {
        events?.add("upsert")
        upsertCalls += photos.toList()
        photos.forEach { rows[it.id] = it }
        changesFlow.tryEmit(Unit)
    }

    override suspend fun upsertVideo(video: IndexedVideo) {
        events?.add("upsertVideo")
        upsertVideoCalls += video
        videoRows[video.id] = video
        changesFlow.tryEmit(Unit)
    }

    override suspend fun delete(ids: Collection<MediaId>) {
        if (ids.isEmpty()) return
        deleteCalls += ids.toSet()
        ids.forEach {
            rows.remove(it)
            videoRows.remove(it)
        }
        changesFlow.tryEmit(Unit)
    }

    override suspend fun indexedGenerations(): Map<MediaId, Long> =
        rows.mapValues { it.value.generationModified } + videoRows.mapValues { it.value.generationModified }

    override suspend fun indexedVolumes(): Map<MediaId, String> =
        rows.mapValues { it.value.volume } + videoRows.mapValues { it.value.volume }

    override suspend fun get(id: MediaId): IndexedPhoto? = rows[id]

    override suspend fun getVideo(id: MediaId): IndexedVideo? = videoRows[id]

    override suspend fun frame(
        id: MediaId,
        timeMs: Long,
    ): IndexedFrame? {
        frameCalls += id to timeMs
        val video = videoRows[id] ?: return null
        return video.frames.minWithOrNull(
            compareBy<IndexedFrame> { kotlin.math.abs(it.timeMs - timeMs) }.thenBy { it.timeMs },
        )
    }

    override suspend fun count(): Int = rows.size + videoRows.size

    override suspend fun videoCount(): Int = videoRows.size

    override suspend fun frameCount(): Int = videoRows.values.sumOf { it.frames.size }

    override suspend fun deleteAllVideos() {
        onDeleteAllVideos?.invoke()
        events?.add("deleteAllVideos")
        deleteAllVideosCalls++
        videoRows.clear()
        changesFlow.tryEmit(Unit)
    }

    override val changes: Flow<Unit> = changesFlow
}

/**
 * Scripted [VideoFrameSource] for U-RUN: per-ID open failures, per-call frame luma, failures and
 * delays. Delays use the test scheduler (never a real sleep).
 */
class FakeVideoFrameSource : VideoFrameSource {
    data class FrameSpec(
        val luma: ByteArray = ByteArray(72) { 100 },
        val failure: Throwable? = null,
        val delayMs: Long = 0,
    )

    data class VideoScript(
        val openFailure: Throwable? = null,
        val frames: List<FrameSpec> = emptyList(),
        val defaultFrame: FrameSpec = FrameSpec(),
        /** A corrupt file that decodes but yields no frame at all (13.4 C). */
        val noFrames: Boolean = false,
    )

    val scripts: MutableMap<MediaId, VideoScript> = mutableMapOf()
    val opened: MutableList<MediaId> = mutableListOf()
    val closed: MutableList<MediaId> = mutableListOf()
    val frameTimes: MutableList<Pair<MediaId, Long>> = mutableListOf()

    /** Called before a frame is returned; a test can block here with a [kotlinx.coroutines.CompletableDeferred]. */
    var beforeFrame: suspend (MediaId, Long, Int) -> Unit = { _, _, _ -> }

    fun script(
        id: Long,
        script: VideoScript,
    ) {
        scripts[MediaId(id)] = script
    }

    override suspend fun open(id: MediaId): VideoFrameReader {
        scripts[id]?.openFailure?.let { throw it }
        opened += id
        val script = scripts[id] ?: VideoScript()
        return Reader(id, script)
    }

    private fun generatedLuma(seed: Int): ByteArray =
        ByteArray(72) { position ->
            val column = position % 9
            if ((column + seed) % 2 == 0) 200.toByte() else 20.toByte()
        }

    private inner class Reader(
        private val id: MediaId,
        private val script: VideoScript,
    ) : VideoFrameReader {
        private var index = 0

        override suspend fun frameAt(timeMs: Long): VideoFrame {
            val call = index
            beforeFrame(id, timeMs, call)
            if (script.noFrames) {
                index++
                throw ImageDecodeException("no decodable frame")
            }
            val spec =
                script.frames.getOrNull(call)
                    ?: if (script.frames.isEmpty()) {
                        FrameSpec(luma = generatedLuma(call))
                    } else {
                        script.defaultFrame
                    }
            index++
            if (spec.delayMs > 0) kotlinx.coroutines.delay(spec.delayMs)
            spec.failure?.let { throw it }
            frameTimes += id to timeMs
            return VideoFrame(
                image = EncodedImage("${id.value}:$timeMs".toByteArray()),
                luma = spec.luma.copyOf(),
            )
        }

        override fun close() {
            closed += id
        }
    }
}

class FakeVectorSearch : VectorSearch {
    data class TopKCall(
        val k: Int,
        val exclude: Set<MediaId>,
        val filters: SearchFilters,
    )

    data class NameMatchCall(
        val words: List<String>,
        val filters: SearchFilters,
        val cap: Int,
    )

    val photos: MutableList<MediaItem> = mutableListOf()
    private val scores: MutableMap<MediaId, Float> = mutableMapOf()
    val topKCalls: MutableList<TopKCall> = mutableListOf()
    val nameMatchCalls: MutableList<NameMatchCall> = mutableListOf()

    fun seed(
        photo: MediaItem,
        score: Float,
    ) {
        photos += photo
        scores[photo.id] = score
    }

    override suspend fun topK(
        query: Embedding,
        filters: SearchFilters,
        k: Int,
        exclude: Set<MediaId>,
    ): List<ScoredItem> {
        topKCalls += TopKCall(k = k, exclude = exclude, filters = filters)
        return photos
            .filter { matchesFilters(it, filters) && it.id !in exclude }
            .map { ScoredItem(it.id, it.kind, scores[it.id] ?: 0f, frameMs = null) }
            .sortedByDescending { it.score }
            .take(k)
    }

    override suspend fun nameMatches(
        queryWords: List<String>,
        filters: SearchFilters,
        cap: Int,
    ): List<NameMatch> {
        nameMatchCalls += NameMatchCall(words = queryWords, filters = filters, cap = cap)
        return photos
            .filter { photo ->
                matchesFilters(photo, filters) &&
                    FileNameMatcher.matches(queryWords, FileNameMatcher.tokenize(photo.displayName))
            }.sortedByDescending { it.dateTakenMs }
            .take(cap)
            .map { NameMatch(it.id, it.kind) }
    }

    private fun matchesFilters(
        photo: MediaItem,
        filters: SearchFilters,
    ): Boolean {
        if (filters.kinds.isNotEmpty() && photo.kind !in filters.kinds) return false
        if (filters.bucketIds.isNotEmpty() && photo.bucketId !in filters.bucketIds) return false
        val range = filters.dateRange ?: return true
        return photo.dateTakenMs >= range.fromMs && photo.dateTakenMs < range.toMsExclusive
    }
}

class FakeFailureLog : FailureLog {
    data class Entry(
        var attempts: Int,
        var kind: MediaKind,
        var reason: FailureReason,
        var generationModified: Long,
    )

    data class Recorded(
        val id: MediaId,
        val kind: MediaKind,
        val generationModified: Long,
        val reason: FailureReason,
    )

    val entries: MutableMap<MediaId, Entry> = LinkedHashMap()
    val recorded: MutableList<Recorded> = mutableListOf()

    override suspend fun recordFailure(
        id: MediaId,
        kind: MediaKind,
        generationModified: Long,
        reason: FailureReason,
    ) {
        recorded += Recorded(id, kind, generationModified, reason)
        val entry = entries[id]
        if (entry == null) {
            entries[id] =
                Entry(
                    attempts = 1,
                    kind = kind,
                    reason = reason,
                    generationModified = generationModified,
                )
        } else {
            entry.attempts++
            entry.kind = kind
            entry.reason = reason
            entry.generationModified = generationModified
        }
    }

    override suspend fun recordSkipped(
        id: MediaId,
        kind: MediaKind,
        generationModified: Long,
        reason: FailureReason,
    ) {
        recorded += Recorded(id, kind, generationModified, reason)
        val entry = entries[id]
        if (entry == null) {
            entries[id] =
                Entry(
                    attempts = FailureLog.MAX_ATTEMPTS,
                    kind = kind,
                    reason = reason,
                    generationModified = generationModified,
                )
        } else {
            entry.attempts = maxOf(entry.attempts, FailureLog.MAX_ATTEMPTS)
            entry.kind = kind
            entry.reason = reason
            entry.generationModified = generationModified
        }
    }

    override suspend fun skipped(): Map<MediaId, SkippedPhoto> =
        entries
            .filterValues { it.attempts >= FailureLog.MAX_ATTEMPTS }
            .mapValues { (id, entry) ->
                SkippedPhoto(
                    id = id,
                    attempts = entry.attempts,
                    reason = entry.reason,
                    generationModified = entry.generationModified,
                )
            }

    override suspend fun failureKinds(): Map<MediaId, MediaKind> = entries.mapValues { it.value.kind }

    override suspend fun clear(id: MediaId) {
        entries.remove(id)
    }

    override suspend fun clearAll() {
        entries.clear()
    }
}

class FakeEmbedder(
    override val backend: BackendKind,
    override val descriptor: EmbedderDescriptor,
    var clock: FakeClock? = null,
    var advancedPerEmbedMs: Long = 0,
) : Embedder {
    val images: MutableList<EncodedImage> = mutableListOf()
    val texts: MutableList<String> = mutableListOf()
    var embedCalls: Int = 0
    var embedFailure: ((EncodedImage) -> Throwable?)? = null
    var afterEmbed: (suspend (EncodedImage) -> Unit)? = null

    override suspend fun load() = Unit

    override suspend fun embedText(query: String): Embedding {
        texts += query
        return Embedding.of(floatArrayOf(1f, 0f))
    }

    override suspend fun embedImage(image: EncodedImage): Embedding {
        embedCalls++
        images += image
        embedFailure?.invoke(image)?.let { throw it }
        clock?.advanceBy(advancedPerEmbedMs)
        afterEmbed?.invoke(image)
        return Embedding.of(floatArrayOf(1f, 0f))
    }

    override fun close() = Unit
}

class FakeEmbedderFactory : EmbedderFactory {
    val created: MutableList<FakeEmbedder> = mutableListOf()

    override fun create(
        backend: BackendKind,
        visionTokens: Int,
    ): Embedder = FakeEmbedder(backend, FakeDescriptors.forTokens(visionTokens)).also { created += it }

    override fun descriptorFor(visionTokens: Int): EmbedderDescriptor = FakeDescriptors.forTokens(visionTokens)
}

class FakeModelEngine(
    private val embedder: Embedder,
) : ModelEngine {
    private val mutableState = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state = mutableState.asStateFlow()

    var useFailure: Throwable? = null
    val useCalls: MutableList<Pair<Engine, BackendKind>> = mutableListOf()
    val released: MutableList<Engine> = mutableListOf()
    val switchToCalls: MutableList<BackendKind> = mutableListOf()

    /** Optional shared event log used to assert use-case ordering (U-CHANGE). */
    var events: MutableList<String>? = null

    override suspend fun <T> use(
        who: Engine,
        preferred: BackendKind,
        block: suspend (Embedder) -> T,
    ): T {
        useCalls += who to preferred
        useFailure?.let { throw it }
        mutableState.value = EngineState.Ready(preferred, setOf(who))
        return block(embedder)
    }

    override fun release(who: Engine) {
        released += who
    }

    override suspend fun switchTo(backend: BackendKind) {
        switchToCalls += backend
    }

    override suspend fun unload() {
        events?.add("unload")
        mutableState.value = EngineState.Unloaded
    }
}

class FakeIndexingControl(
    /** Optional shared event log used to assert use-case ordering (U-CHANGE). */
    val events: MutableList<String> = mutableListOf(),
) : IndexingControl {
    val requests: MutableList<IndexTrigger> = mutableListOf()
    var stopDepth: Int = 0
        private set

    override fun request(trigger: IndexTrigger) {
        requests += trigger
        events += "request:${trigger.name}"
    }

    override suspend fun <T> withIndexingStopped(block: suspend () -> T): T {
        stopDepth++
        events += "stop:start"
        try {
            return block()
        } finally {
            stopDepth--
            events += "stop:end"
        }
    }
}

class FakeModelFiles(
    var statusValue: ModelStatus = ModelStatus.READY,
) : ModelFiles {
    var verifyResult: Boolean = true
    var verifyCalls: Int = 0

    override fun status(): ModelStatus = statusValue

    override suspend fun verify(): Boolean {
        verifyCalls++
        return verifyResult
    }
}

class FakeIndexRunStore : IndexRunStore {
    var pending: PendingMassRemoval? = null
    var versions: Map<String, String> = emptyMap()
    var access: PhotoAccess? = null
    var eligible: EligibleCounts = EligibleCounts()
    var excluded: Int = 0
    var lastUpdate: Long = 0

    var writeCount: Int = 0
    val versionWrites: MutableList<Map<String, String>> = mutableListOf()
    val pendingWrites: MutableList<PendingMassRemoval?> = mutableListOf()
    val lastUpdateWrites: MutableList<Long> = mutableListOf()

    private val bulk = MutableStateFlow(false)
    private val bulkTrigger = MutableStateFlow("")
    private val paused = MutableStateFlow(false)

    override suspend fun pendingMassRemoval(): PendingMassRemoval? = pending

    override suspend fun setPendingMassRemoval(value: PendingMassRemoval?) {
        writeCount++
        pending = value
        pendingWrites += value
    }

    override suspend fun mediaStoreVersions(): Map<String, String> = versions

    override suspend fun setMediaStoreVersions(versions: Map<String, String>) {
        writeCount++
        this.versions = versions.toMap()
        versionWrites += versions.toMap()
    }

    override suspend fun lastAccessLevel(): PhotoAccess? = access

    override suspend fun setLastAccessLevel(access: PhotoAccess) {
        writeCount++
        this.access = access
    }

    override suspend fun lastEligibleCounts(): EligibleCounts = eligible

    override suspend fun setLastEligibleCounts(counts: EligibleCounts) {
        writeCount++
        eligible = counts
    }

    override suspend fun lastExcludedCount(): Int = excluded

    override suspend fun setLastExcludedCount(count: Int) {
        writeCount++
        excluded = count
    }

    override suspend fun lastUpdateCompletedMs(): Long = lastUpdate

    override suspend fun setLastUpdateCompletedMs(ms: Long) {
        writeCount++
        lastUpdate = ms
        lastUpdateWrites += ms
    }

    override val bulkIndexInProgress: Flow<Boolean> = bulk.asStateFlow()

    override val bulkIndexTrigger: Flow<String> = bulkTrigger.asStateFlow()

    override suspend fun setBulkIndexInProgress(
        value: Boolean,
        trigger: IndexTrigger?,
    ) {
        writeCount++
        bulk.value = value
        bulkTrigger.value = if (value) trigger?.name.orEmpty() else ""
    }

    override val userPaused: Flow<Boolean> = paused.asStateFlow()

    override suspend fun setUserPaused(value: Boolean) {
        writeCount++
        paused.value = value
    }
}

class FakePauseConditions(
    initial: Set<PauseReason> = emptySet(),
) : PauseConditions {
    private val mutableActive = MutableStateFlow(initial)
    override val active: Flow<Set<PauseReason>> = mutableActive

    fun set(reasons: Set<PauseReason>) {
        mutableActive.value = reasons
    }
}

class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val mutableSettings = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = mutableSettings

    /** Optional shared event log used to assert use-case ordering (U-VSET). */
    var events: MutableList<String>? = null

    fun set(value: AppSettings) {
        mutableSettings.value = value
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        events?.add("settings")
        mutableSettings.update(transform)
    }
}
