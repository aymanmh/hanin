# Code contracts

Kotlin signatures, the Room schema and the DataStore keys for phases 1 and 2 (photos and videos). A coding LLM implements **against these**; changing a signature is a spec change, not an implementation detail. Runtime behaviour (state machines, MediaStore, download, manifest) is in `runtime-behaviour.md`. Written 2026-10-22 from `spec.md`, `toolchain-versions.md` and the benchmark app's `LiteRtRuntime.kt` / `EmbeddingRuntime.kt`.

> **Rev. 5.1 (2026-11-07, slice 14.5.4):** the Kotlin package root moves to `io.github.aymanmh.hanin`; signatures, the Room schema and the DataStore keys are unchanged. The three WorkManager Worker classes keep their old packages so persisted work specs still resolve.
>
> **Rev. 2 (2026-10-22, after slice 1):** added `Clock` and the port interfaces of §1.5a; use cases are implemented in `:domain`; revised use-case constructors; `IndexProgress.abort`; `EmbedderFactory.descriptorFor`; `ModelEngine.unload`; `VectorIndex.get`/`indexedVolumes`; `IndexDiff` `rebuiltVolumes`; ETA in active time; query extension stripping; year boundaries; three new DataStore keys.
>
> **Rev. 2.1 (2026-10-22, slice-1 follow-up review):** ETA rule order made explicit (§1.8); `queryWithoutYear` strips the separators around the year (§1.8); `indexedFraction` written as float division (§1.9); new `ImageDecodeException` and an exact failure classification for `RunIndexing` (§1.5, §1.9).
>
> **Rev. 2.2 (2026-10-24, after slice 3):** `ModelDownloadPrefs` port (§1.5a, §4); `AbortReason.EMPTY_GALLERY`, so an empty gallery with full access is no longer reported as `CATALOG_FAILED` (§1.9).
>
> **Rev. 2.3 (2026-10-24, slice 6 and patches 6.1–6.3):** `RunIndexing` gains the `StageTimings` constructor parameter from patch 5.2 (§1.9); `IndexRunStore.lastExcludedCount` (§1.5a, §4); a GPU run switches the engine to GPU before its first embed, and the end-of-run engine rule applies at DONE, ABORTED and cancellation (§1.4, §1.9); the UI preload (§1.4); `IndexProgress.backend` is the backend that actually ran (§1.9); only calibrated index keys are known to `ScoringConfigProvider` (§1.7).
>
> **Rev. 2.4 (2026-10-25, patches 6.4–6.6):** `IndexRunStore` gains `bulkIndexTrigger`, and `setBulkIndexInProgress` gains a `trigger` parameter (§1.5a). New DataStore key `bulk_index_trigger` (§4). `PauseConditions.active` is documented as process-wide with hysteresis (§1.5a). `pendingCount()` no longer gates worker runs when it is 0 (§1.9).
>
> **Rev. 2.5 (2026-10-25, patch 5.3):** quantization is derived from the model file's SHA-256, so a new file gives a new index key.
>
> **Rev. 2.6 (2026-10-25, slice 7 planning):** `runtimeVersion` is not stored; the Viewer shows the runtime in use (§1.3). The Viewer's per-photo details come from a `:data`-only `MediaDetailsSource` (`slices/07-viewer.md`), which is not a contract and leaves `PhotoCatalog` unchanged.
>
> **Rev. 2.7 (2026-10-27, patch 8.2):** `AppSettings` gains `photoPermissionAsked` (§1.6) and a new DataStore key `photo_permission_asked` (§4), needed to tell "never asked" from "permanently denied" for the photo permission. New `ReconcileIndex` use case (§1.9). Nothing else changes; the backend choice stays internal to `:data`.
>
> **Rev. 2.8 (2026-10-27, patch 8.3):** `AppSettings` gains `onboardingStep` (§1.6) and a new DataStore key `onboarding_step` (§4), so a swipe-away resumes at the furthest-reached onboarding stage instead of the first unmet prerequisite. New `SearchableCount` use case (§1.9), shared by the banner and the completion notification.
>
> **Rev. 2.9 (2026-10-27, slice 9):** `AppSettings` gains `partialAccessIntroDismissed` (§1.6) and a new DataStore key `partial_access_intro_dismissed` (§4), so the limited-access intro card can be dismissed and reset. Additive; no existing signature changes.
>
> **Rev. 2.10 (2026-10-27, slice 9.1):** `AppSettings` gains `showMatchScores` (§1.6) and a new DataStore key `show_match_scores` (§4); the debug-only SharedPreferences score store is removed and this key is the only source. The results grid scrolls when `SearchUiState.appliedResultsRevision` changes (the `resultsRevision` request generation is committed on `SearchSucceeded`). The queued-run line is derived from the active run's stored access/eligible scope, not from the deferred-trigger flag alone. `Clear index` moves to Advanced; the excluded-folders subtitle is defined in §5.
>
> **Rev. 2.11 (2026-10-27, slice 9.2):** new `ChargingState` port (§1.5a) and pure `chargingDecision` / `CHARGING_THRESHOLD` (§1.8). Every indexing start goes through that policy in `IndexingCoordinator`; the periodic worker no longer carries a WorkManager charging constraint. `PhotoAccess` is the system permission state only (`PhotoCatalog.accessLevel()`), never exclusions or counts. Advanced gains the read-only index status, model management and the charging toggle; Settings keeps photo access, folders, history, storage, retry, Advanced and About. Reconcile ignores photos in excluded folders when deciding `indexingNeeded`.
>
> **Rev. 2.14 (2026-10-27, slice 9.5):** completion notification has no actions and times out; the progress notification's Pause/Resume is derived from the real run state; Excluded folders is a screen; `minScore` becomes 0.60; `RecheckAccess` moves to the single activity-resume entry point (`ResumeRecheck`); `BackgroundIndexWait` gains a state and a merge rule (REINDEX > FIRST_INDEX > update, larger pending), RUNNING appends instead of replacing. The 9.4 `0.58` note remains historical; the current value is 0.60.
>
> **Rev. 2.13 (2026-10-27, slice 9.4):** `ScoringConfig` gains `minScore` (0.58); text search hides semantic results below it, find similar does not. `IndexPhase` gains `LOADING_MODEL`/`PREPARING_GPU`. New `IndexReconciler` seam and `RecheckAccess` use case. `BackgroundIndexWait` gains `continueAfterCurrent`; the one-shot worker runs every trigger locally (`runInWorker`) and appends a continuation before WorkManager's limit. The queued-line rule is a complete table in `runtime-behaviour.md`; the run scope is written at run start. `PhotoAccessSurfaces` no longer carries the top scope hint; the allow-all explainer sheet is a UI flow over `ACTION_APPLICATION_DETAILS_SETTINGS`.
>
> **Rev. 2.12 (2026-10-27, slice 9.3):** new pure `chargingWaitMode` (§1.8) and the `:data` wait ports `ForegroundState`, `BackgroundIndexWait`/`BackgroundWait` (§1.5b). A wait is in-process only with a visible foreground app; otherwise it is the unique charging-constrained `index_when_charging` one-shot and takes no run slot. `ServiceStarter.start` gains `forceNow` for **Index now** on a service trigger. `withIndexingStopped` cancels both wait kinds. Additive except the `ServiceStarter` defaulted parameter.
>
> **Rev. 4.0 (2026-11-04, phase 2: videos; from `phase2-video.md`):** renames `Photo` → `MediaItem`, `PhotoCatalog` → `MediaCatalog`, `allPhotos` → `allMedia`, `ScoredPhoto` → `ScoredItem` (§1.2, §1.5, §1.7); `MediaKind`, `Folder.videoCount`, `MediaCatalog.videoAccess()` and `includeVideos`; `VideoFrameSource`/`VideoFrameReader`/`VideoFrame` (§1.5); `IndexedFrame`, `IndexedVideo` and the `VectorIndex` video methods (§1.5); `SearchFilters.kinds`, `SearchInput.Similar.frameMs`, `NameMatch` (§1.7); `FrameSampler`, `FrameHash`, `WorkUnits`, `FileNameMatcher.MEDIA_EXTENSIONS` (§1.8); `IndexProgress` per-kind fields, `IndexStage.EXTRACT`, the video path of `RunIndexing`, video rules for `SearchableCount` and `ReconcileIndex`, new `SetVideoIndexing` (§1.9); `AppSettings.indexVideos` and key `index_videos` (§1.6, §4); tables `video_item`, `video_frame` (§3, Room still version 1); work units for the gates (§1.5b, §1.8). Rev. notes above keep the phase-1 names.
>
> **Rev. 4.1 (2026-11-04, slice 12 closed):** no signature change. `Similar(video, null)` keeps its first-frame fallback, but the UI never sends it: Find similar is disabled for a video without a frame time (§1.9).
>
> **Rev. 4.7 (2026-11-06, slice 13 patch 13.6):** no public signature change. `CatalogEligibility` and `pruneAndWriteEligibility` are `:domain`-internal helpers used by `ReconcileIndex` and `RunIndexing`; `ForegroundCatalogReconciler` and `MediaStoreCatalogObserver` are `:data`/`:app` internals. `IndexReconciler` stays the seam. The failure-row retry signal remains `GENERATION_MODIFIED` (or `RETRY_SKIPPED`/reindex), so no API change for B.
>
> **Rev. 4.6 (2026-11-05, slice 13 patches 13.4–13.5):** `FailureLog` gains `recordSkipped` (a final first-attempt failure for a zero-decoder video), and `ReconcileIndex` gains `IndexRunStore` so every successful catalog read refreshes the stored eligible scope (§1.5a, §1.9). The Viewer separates missing from unplayable in `:app`-internal state; the pause write path is the new `SetUserPaused` use case. No other signature changes.
>
> **Rev. 4.5 (2026-11-05, slice 13 patch 13.3 and close):** no signature change. The Viewer's first-frame overlay is `:app`-internal UI state. The slice-13 contract changes since rev. 4.2 are the onboarding step string key (rev. 4.3) and the per-kind eligible counts (rev. 4.4).
>
> **Rev. 4.4 (2026-11-05, slice 13 patch 13.2):** `IndexRunStore.lastEligibleCount(): Int` becomes `lastEligibleCounts(): EligibleCounts` with the per-kind `last_eligible_photos` / `last_eligible_videos` keys (§1.5a, §4), so pending and `indexedFraction` can follow `indexVideos` without an indexing run (B2). The shared find-similar guard gains `firstFrameMs` (patch 13.2, B4); no other signature changes.
>
> **Rev. 4.3 (2026-11-05, slice 13 patch 13.1):** `AppSettings.onboardingStep` becomes `String?`, an explicit stable step key, and the DataStore key becomes `onboarding_step_key` (§1.6, §4). The old `onboarding_step` Int is read only to detect a legacy ordinal; an unknown key or a legacy ordinal is discarded and restarts onboarding at `PHOTOS` (no public installs, so no migration). No other signature changes.
>
> **Rev. 4.2 (2026-11-04, slice 13):** no signature change. `SetVideoIndexing` is implemented exactly as §1.9 specifies (off deletes inside `withIndexingStopped` and requests no trigger). `MediaDetails` gains `kind` and `durationMs`, but it remains a `:data`-only detail type outside this contract, as `slices/07-viewer.md` decided; the Viewer's new `ViewerItem` snapshot is `:app`-internal too.

Signatures are normative. Bodies, private helpers and exact file layout are not.

---

## 0. What the benchmark code establishes

The spike's LiteRT-LM usage is the reference implementation. Port it; do not re-derive it from docs.

| Fact from the benchmark | Consequence |
|---|---|
| `EmbeddingEngine(EmbeddingEngineConfig(...))`, then `initialize()`, `computeEmbedding(...)`, `close()`. All **blocking** calls. Per the LiteRT-LM docs, `computeEmbedding()` is **thread-safe** (the engine synchronises internally; calls still run one at a time on the accelerator) | The `Embedder` wraps them in `suspend` functions on `Dispatchers.IO`. `initialize()` must never run on the main thread. Not cancellable mid-call; cancellation is checked between images |
| `computeEmbedding(listOf(InputData.Image(bytes)), options)` takes **encoded image bytes** (the spike fed 512 px long-side PNG files, 120–530 KB) | **Spec change:** the `domain` image type is *encoded bytes*, not pixels. See §0.1 |
| The `listOf(...)` is the parts of **one** input, not a batch | **Spec change:** there is no batched `embedImages(list)`. One call per image |
| `EmbeddingOptions(normalize = true, insertSpecialTokens = true, outputSize = 768, visionTokensPerImage = N)` | Fixed per descriptor. The spike also L2-normalised the output again in Kotlin; keep one `l2Normalize` as a cheap guard |
| `EmbeddingEngineConfig(modelPath, backend, visionBackend = backend, audioBackend = Backend.CPU(1), cacheDir, maxInputLength = 2048, visionTokensPerImage = N)` | Same values in production. `cacheDir` is per backend (`cacheDir/litert-gpu`, `cacheDir/litert-cpu`) and holds the compiled-shader cache that cuts GPU load time |
| `Backend.GPU()` / `Backend.CPU(threadCount = 4)` | CPU threads = 4 (benchmarked). Not user-configurable |
| The query prefix `task: search result | query: ` is added by the caller; images get no prefix | The prefix belongs to the descriptor (§1.3), applied inside `embedText` |

### 0.1 Image preprocessing (decided here; verify once)

The spike embedded pre-made PNGs scaled to a 512 px long side. Real photos are 3–8 MB JPEG or HEIC, may carry EXIF rotation, and the engine's own decoder is unknown (assume JPEG/PNG only, no EXIF handling). So every image goes through one preprocessor in `data` before the embedder:

1. Decode with `ImageDecoder` (handles HEIC/HEIF, PNG, WebP, JPEG; applies EXIF orientation), downsampled at decode time so the **long side is 1024 px** (decided 2026-10-22; the spike used 512).
2. Re-encode as **JPEG, quality 90**.
3. Pass those bytes as `EncodedImage` to `Embedder.embedImage`.

The engine resizes to its own vision input, so 1024 px vs 512 px mainly changes decode cost and may slightly change quality. **Verification (part of the 0.19.1 quick check):** on the 200-photo eval set, compare recall@10, MRR and ms/image against the spike's numbers. Recall or MRR more than ~1 point lower, or a clearly slower embed, means revisiting the size or format (PNG vs JPEG).

The preprocessor is also where an unreadable file fails: decode failure counts as an indexing attempt (§3.3 `index_failure`).

---

## 1. `:domain` (pure Kotlin, no Android)

Package root: `io.github.aymanmh.hanin.domain`. Dependencies: `kotlinx-coroutines-core`, `javax.inject` (via `hilt-core`).

### 1.1 Basic types

```kotlin
@JvmInline value class MediaId(val value: Long)          // MediaStore Files _ID; unique across images and videos

/**
 * Unit-length embedding. Construct only through [of], which normalises.
 * [of] throws IllegalArgumentException for an empty, all-zero or non-finite (NaN/Inf) vector.
 * [dot] throws IllegalArgumentException when the dimensions differ.
 */
class Embedding private constructor(val values: FloatArray) {
    val dims: Int get() = values.size
    infix fun dot(other: Embedding): Float                // == cosine, both unit length
    companion object { fun of(raw: FloatArray): Embedding }
}

/** Encoded image bytes (JPEG after preprocessing). Never a Bitmap. */
class EncodedImage(val bytes: ByteArray, val mimeType: String = "image/jpeg")

enum class BackendKind { GPU, CPU }

enum class MediaKind { PHOTO, VIDEO }

enum class Engine { UI, INDEXER }   // who is asking for the model engine

/** Wall-clock time in ms. `:data` binds the system clock; tests use FakeClock. */
fun interface Clock { fun nowMs(): Long }
```

### 1.2 Media metadata

```kotlin
data class MediaItem(                // was Photo (rev. 4.0)
    val id: MediaId,
    val kind: MediaKind,
    val volume: String,              // MediaStore volume name; generation counters are per volume
    val displayName: String,
    val bucketId: Long,              // folder
    val bucketName: String,
    val dateTakenMs: Long,           // DATE_TAKEN, falling back to DATE_ADDED * 1000
    val generationModified: Long,    // GENERATION_MODIFIED. Never DATE_MODIFIED
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,            // 0 for photos
)

data class Folder(val bucketId: Long, val name: String, val photoCount: Int, val videoCount: Int)
```

### 1.3 Embedder

```kotlin
data class EmbedderDescriptor(
    val modelId: String,             // "embeddinggemma-2-text-vision-440m"
    val runtime: String,             // "litert-lm"
    val runtimeVersion: String,      // "0.19.1"
    val quantization: String,        // "bundle-" + first 12 hex chars of ModelArtifact.SHA256; changes whenever the model file changes
    val visionTokens: Int,           // 70 or 140
    val dims: Int,                   // 768
    val queryPrefix: String,         // "task: search result | query: "
) {
    /** What the index metadata row must match. Backend is deliberately excluded. */
    val indexKey: String get() = "$modelId|$runtime|$quantization|$visionTokens|$dims"
}

interface Embedder : AutoCloseable {
    val descriptor: EmbedderDescriptor
    val backend: BackendKind

    suspend fun load()                                   // idempotent; throws EmbedderLoadException
    suspend fun embedText(query: String): Embedding      // applies descriptor.queryPrefix
    suspend fun embedImage(image: EncodedImage): Embedding
    override fun close()
}

interface EmbedderFactory {
    fun create(backend: BackendKind, visionTokens: Int): Embedder
    /** Equal to create(any backend, visionTokens).descriptor, without building an engine. */
    fun descriptorFor(visionTokens: Int): EmbedderDescriptor
}

class EmbedderLoadException(message: String, cause: Throwable?) : Exception(message, cause)
class EmbedderUnavailableException(message: String) : Exception(message)  // wrong state, model missing
```

`runtimeVersion` is informational only. It is **not stored**: neither `index_metadata` nor `photo_vector` has a column for it. The Viewer info panel shows the runtime **in use**, from `descriptorFor(settings.visionTokens).runtimeVersion`, and it is logged. It is **not** part of `indexKey`, so a library update does not wipe the index. (If a LiteRT-LM update changes outputs, that is caught by the setup quick check, and a forced reindex is a deliberate code change.)

### 1.4 Model engine owner

The single owner of the loaded `Embedder` (`spec.md` §5.2). Lives in `domain` as an interface, implemented in `data`.

```kotlin
sealed interface EngineState {
    data object Unloaded : EngineState
    data class Loading(val backend: BackendKind) : EngineState
    data class Ready(val backend: BackendKind, val users: Set<Engine>) : EngineState
    data class Failed(val backend: BackendKind, val error: Throwable) : EngineState
}

interface ModelEngine {
    val state: StateFlow<EngineState>

    /**
     * Runs [block] with the loaded embedder, loading [preferred] if nothing is loaded.
     * If another backend is loaded and in use, uses that one instead (the GPU serves
     * UI queries during the bulk index). Concurrent calls are allowed (the engine is thread-safe).
     */
    suspend fun <T> use(who: Engine, preferred: BackendKind, block: suspend (Embedder) -> T): T

    /** Marks [who] as no longer needing the engine; unloads when nobody does. */
    fun release(who: Engine)

    /** Unload whatever is loaded and load [backend] (end of bulk index: GPU -> CPU). */
    suspend fun switchTo(backend: BackendKind)

    /**
     * Closes the loaded embedder (exclusive lease: waits for in-flight calls) without
     * changing the set of users. The next `use` loads again. Used by ChangeModel.
     */
    suspend fun unload()
}
```

Rules: one engine at a time. `computeEmbedding()` is thread-safe, so embed calls are **not** serialised by us; `use` only holds a shared lease that stops the engine being closed or switched mid-call. `switchTo`, `unload` and unloading on release take the lease exclusively and wait for in-flight calls. A UI query issued during the bulk index queues at the accelerator behind at most the current image (~0.65 s cold, up to ~1.3 s when slowed; `spec.md` §5.2). `release(UI)` happens when the app goes to the background; the engine unloads only if `INDEXER` is not a user.

Every load creates the embedder with `factory.create(backend, settings.visionTokens)`, reading `visionTokens` at load time. The engine never caches the token budget across loads.

**Engine and indexing runs** (implemented by `IndexingCoordinator`, patches 6.2–6.3):
- `use` serves whatever is loaded, so a run cannot rely on `preferred` to get the GPU. Before each GPU attempt the coordinator calls `switchTo(GPU)`, unless the state is already `Ready(GPU)` or `Loading(GPU)`. `switchTo` waits for an in-flight CPU load or query. A load failure is left for the run to surface as ABORTED(ENGINE_FAILED).
- **End rule.** When a GPU attempt ends (DONE, ABORTED or cancelled), the coordinator calls `switchTo(CPU)` if the UI is a user, otherwise `release(INDEXER)`. It runs under `NonCancellable`, so a cancelled run still performs it. Exception: an AUTO ABORTED(ENGINE_FAILED), which is followed directly by the CPU retry.
- Unloading on release re-checks the user set after acquiring the exclusive lease and skips the close if a user was re-added meanwhile (U-ENG 9).

**UI preload** (`:app`, the `ProcessLifecycleOwner` observer): on start, if `ModelFiles.status() == READY`, it calls `use(UI, preferred) {}` in the app scope, with `preferred` = GPU when `backendMode == GPU`, otherwise CPU. On stop it calls `release(UI)`.

### 1.5 Repositories

```kotlin
interface MediaCatalog {                                  // MediaStore; was PhotoCatalog (rev. 4.0)
    /**
     * Images and, when [includeVideos], videos, from one Files query. Throws CatalogUnavailableException
     * on missing permission or a failed query. Never returns an empty list for a failure.
     */
    suspend fun allMedia(includeVideos: Boolean): List<MediaItem>
    suspend fun folders(includeVideos: Boolean): List<Folder>
    /**
     * Preprocessed (§0.1). Throws ImageDecodeException when the bytes were read but cannot be
     * decoded or re-encoded (including ImageDecoder's own DecodeException, which is an IOException
     * and must be wrapped); throws IOException when the file cannot be opened or read.
     */
    suspend fun readImage(id: MediaId): EncodedImage      // photos only
    fun accessLevel(): PhotoAccess
    /**
     * True when READ_MEDIA_VIDEO or READ_MEDIA_VISUAL_USER_SELECTED is granted (under partial access the
     * selected videos are visible without READ_MEDIA_VIDEO). False otherwise; rare, since the system groups
     * videos with images.
     */
    fun videoAccess(): Boolean
    fun mountedVolumes(): Set<String>                     // MediaStore.getExternalVolumeNames()
    fun volumeVersions(): Map<String, String>             // MediaStore.getVersion per volume
}
enum class PhotoAccess { FULL, PARTIAL, NONE }            // from the image permission; PARTIAL = Android 14 selected photos (and videos)
class CatalogUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)
class ImageDecodeException(message: String, cause: Throwable? = null) : Exception(message, cause)  // not an IOException

/** Implemented in :data with MediaMetadataRetriever. */
interface VideoFrameSource {
    /** Opens the video. Throws IOException when it cannot be opened, ImageDecodeException when it has no decodable video track. */
    suspend fun open(id: MediaId): VideoFrameReader
}
interface VideoFrameReader : AutoCloseable {
    /** Nearest keyframe to [timeMs], upright, long side ≤ 1024 px. Throws ImageDecodeException when no frame comes back. */
    suspend fun frameAt(timeMs: Long): VideoFrame
    override fun close()
}
class VideoFrame(
    val image: EncodedImage,         // JPEG q90, as for photos
    val luma: ByteArray,             // 9 wide × 8 high grayscale, row-major, for FrameHash
)

data class IndexedPhoto(
    val id: MediaId,
    val volume: String, // maps to photo_vector.volume
    val embedding: Embedding,
    val backend: BackendKind,
    val generationModified: Long,
    val dateTakenMs: Long,
    val bucketId: Long,
    val displayName: String,
)

data class IndexedFrame(val timeMs: Long, val embedding: Embedding, val backend: BackendKind)

data class IndexedVideo(
    val id: MediaId,
    val volume: String,
    val generationModified: Long,
    val dateTakenMs: Long,
    val bucketId: Long,
    val displayName: String,
    val durationMs: Long,
    val frames: List<IndexedFrame>,  // kept frames, ascending timeMs, never empty
)

interface VectorIndex {
    suspend fun metadata(): IndexMetadata?
    /** One transaction: delete all vectors (photos, videos, frames) and failures, write [new] metadata. */
    suspend fun resetFor(new: IndexMetadata)
    suspend fun upsert(photos: List<IndexedPhoto>)
    /**
     * Removes every photo row, video row, video frame and index_failure row for [ids]. Failure
     * rows go by ID alone (media_id is unique across kinds), so an ID with only a failure row is
     * removed too.
     */
    suspend fun delete(ids: Collection<MediaId>)          // photos and videos (frames included)
    suspend fun indexedGenerations(): Map<MediaId, Long>  // for the diff; photos and videos
    /** Volume of every indexed row (photos and videos); used by the unmounted-volume guard. */
    suspend fun indexedVolumes(): Map<MediaId, String>
    /** One photo row, or null if not indexed. Source vector for Similar, Viewer info, "find similar" enablement. */
    suspend fun get(id: MediaId): IndexedPhoto?
    suspend fun count(): Int                              // items: photos + videos, not frames
    /** Emits whenever a table changes (photo or video writes); the search cache uses it to mark itself stale. */
    val changes: Flow<Unit>

    /** One transaction: replace all frames of the video, then write its video_item row and clear its failure row. */
    suspend fun upsertVideo(video: IndexedVideo)
    suspend fun getVideo(id: MediaId): IndexedVideo?
    /** The stored frame closest to [timeMs] (ties: the earlier one), or null if the video is not indexed. */
    suspend fun frame(id: MediaId, timeMs: Long): IndexedFrame?
    suspend fun videoCount(): Int
    /** Total stored video frames (Advanced → Index status); not items. */
    suspend fun frameCount(): Int
    /** One transaction: empty video_item and video_frame, and remove ALL index_failure rows of videos. */
    suspend fun deleteAllVideos()
}

data class IndexMetadata(
    val indexKey: String,            // EmbedderDescriptor.indexKey
    val modelId: String,
    val runtime: String,
    val quantization: String,
    val visionTokens: Int,
    val dims: Int,
    val createdAtMs: Long,
) {
    companion object {
        fun from(d: EmbedderDescriptor, createdAtMs: Long) = IndexMetadata(
            indexKey = d.indexKey, modelId = d.modelId, runtime = d.runtime,
            quantization = d.quantization, visionTokens = d.visionTokens, dims = d.dims,
            createdAtMs = createdAtMs,
        )
    }
}

interface FailureLog {
    /** [kind] is stored in index_failure.kind; every write path sets it. */
    suspend fun recordFailure(id: MediaId, kind: MediaKind, generationModified: Long, reason: FailureReason)
    /** Records a final first-attempt failure at MAX_ATTEMPTS (zero decodable frames, 13.4 C). */
    suspend fun recordSkipped(id: MediaId, kind: MediaKind, generationModified: Long, reason: FailureReason)
    suspend fun skipped(): Map<MediaId, SkippedPhoto>    // attempts >= MAX_ATTEMPTS; photos and videos
    /** Every index_failure row, skipped or not, with its kind; lets reconcile prune failure-only IDs. */
    suspend fun failureKinds(): Map<MediaId, MediaKind>
    suspend fun clear(id: MediaId)                        // both kinds for that ID
    suspend fun clearAll()                               // "Retry skipped"
    companion object { const val MAX_ATTEMPTS = 3 }
}
enum class FailureReason { DECODE, EMBED, IO, UNKNOWN }
data class SkippedPhoto(val id: MediaId, val attempts: Int, val reason: FailureReason, val generationModified: Long)  // photos and videos (name kept)

interface SearchHistory {
    val recent: Flow<List<String>>                        // newest first, max 20
    suspend fun add(query: String)                        // no-op when history is off; de-duplicates
    suspend fun remove(query: String)
    suspend fun clear()
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}
```

### 1.5a Ports used by the use cases

The use cases (§1.9) depend only on §1.5 and these interfaces. `:data` and `:app` implement them.

```kotlin
/** Ranking over the in-memory search cache (§3.5). Implemented by SearchCache in :data. */
interface VectorSearch {
    /** Best first, at most [k]. Rows outside [filters] or in [exclude] are never considered. */
    suspend fun topK(
        query: Embedding,
        filters: SearchFilters,
        k: Int,
        exclude: Set<MediaId> = emptySet(),
    ): List<ScoredItem>   // k items after collapsing a video's frames to its best one; [exclude] removes a whole video

    /** Items whose tokenized name matches every word (FileNameMatcher.matches); filtered (kinds included); newest first; at most [cap]. */
    suspend fun nameMatches(queryWords: List<String>, filters: SearchFilters, cap: Int): List<NameMatch>
}

/** Model file on the device. Implemented by ModelFilesImpl in :data. */
enum class ModelStatus { READY, MISSING }
interface ModelFiles {
    /** By file size against the pinned size. Cheap; never hashes. */
    fun status(): ModelStatus
    /** Full SHA-256 against the pinned hash (~1–2 s). Stores model_file_sha256 on success. */
    suspend fun verify(): Boolean
}

/** Indexing state that is not a user setting. Implemented over DataStore (§4) in :data. */
interface IndexRunStore {
    suspend fun pendingMassRemoval(): PendingMassRemoval?
    suspend fun setPendingMassRemoval(value: PendingMassRemoval?)
    suspend fun mediaStoreVersions(): Map<String, String>          // volume -> version
    suspend fun setMediaStoreVersions(versions: Map<String, String>)
    suspend fun lastAccessLevel(): PhotoAccess?
    suspend fun setLastAccessLevel(access: PhotoAccess)
    suspend fun lastEligibleCounts(): EligibleCounts               // both 0 before the first diff
    suspend fun setLastEligibleCounts(counts: EligibleCounts)
    suspend fun lastExcludedCount(): Int                            // catalog photos in excluded folders at the last diff; 0 before
    suspend fun setLastExcludedCount(count: Int)
    suspend fun lastUpdateCompletedMs(): Long                       // 0 = never
    suspend fun setLastUpdateCompletedMs(ms: Long)
    val bulkIndexInProgress: Flow<Boolean>
    /** Trigger of the service run that set the bulk flag; "" when none (patch 6.6). */
    val bulkIndexTrigger: Flow<String>
    /**
     * `true` writes the flag and [trigger] in one DataStore edit; `false` clears both in one edit.
     * Cleared only at DONE or ABORTED, never by cancellation (runtime-behaviour.md §2).
     */
    suspend fun setBulkIndexInProgress(value: Boolean, trigger: IndexTrigger? = null)
    val userPaused: Flow<Boolean>
    suspend fun setUserPaused(value: Boolean)
}
data class EligibleCounts(val photos: Int = 0, val videos: Int = 0) {
    fun total(indexVideos: Boolean): Int
    fun pending(indexVideos: Boolean, indexed: Int, skipped: Int): Int
}
data class PendingMassRemoval(val count: Int, val firstSeenMs: Long)

/**
 * Active pause reasons. Slice 4 binds an always-empty implementation; slice 5 the real one.
 * The real implementation is process-wide (patches 6.4–6.5): one hot state with one hysteresis
 * rule, fed by signals registered for the life of the process and seeded at process start.
 * Every collector and every `first()` call sees the same state (runtime-behaviour.md §3).
 */
interface PauseConditions { val active: Flow<Set<PauseReason>> }

/** Implemented by IndexingCoordinator in :data. */
interface IndexingControl {
    /** Drop/start rules of runtime-behaviour.md §1 apply. */
    fun request(trigger: IndexTrigger)
    /**
     * Stops any active run at the next photo boundary, waits for it to end, and runs [block]
     * while no run can start. Triggers arriving meanwhile are dropped.
     */
    suspend fun <T> withIndexingStopped(block: suspend () -> T): T
}

/** User's approval to download the model over mobile data. Implemented over DataStore (§4) in :data. Used from slice 8. */
interface ModelDownloadPrefs {
    val mobileDataAllowed: Flow<Boolean>
    suspend fun setMobileDataAllowed(value: Boolean)
}
```

### 1.5b Indexing wait ports (`:data`)

```kotlin
/** App visibility for the foreground/background wait hand-off. Implemented by the app lifecycle state. */
interface ForegroundState { val foreground: StateFlow<Boolean> }

data class BackgroundWait(val trigger: IndexTrigger, val pendingCount: Int)   // pendingCount in work units (§1.8 WorkUnits)

/**
 * Charging-constrained one-shot carry. `pending` is non-null only while WorkManager reports the
 * unique `index_when_charging` work as ENQUEUED or BLOCKED, never while it is RUNNING.
 */
enum class BackgroundWorkState { NONE, WAITING, RUNNING }

/** REINDEX > FIRST_INDEX > update; equal ranks keep the larger pending scope. */
fun mergeBackgroundWait(existing: BackgroundWait, incoming: BackgroundWait): BackgroundWait

interface BackgroundIndexWait {
    val pending: StateFlow<BackgroundWait?>
    val state: StateFlow<BackgroundWorkState>
    fun schedule(trigger: IndexTrigger, pendingCount: Int)
    fun cancel()
    /** Appends a continuation of the current worker run (same unique work/constraint). */
    fun continueAfterCurrent(trigger: IndexTrigger, pendingCount: Int)
}

interface ServiceStarter {
    fun start(trigger: IndexTrigger, forceNow: Boolean = false)
    fun canStartFromBackground(): Boolean
}
```

### 1.6 Settings model

```kotlin
data class AppSettings(
    val excludedBucketIds: Set<Long> = emptySet(),
    val historyEnabled: Boolean = true,
    /** "Index large batches only while charging": gated by chargingDecision (§1.8). */
    val updatesOnlyWhileCharging: Boolean = true,
    val backendMode: BackendMode = BackendMode.AUTO,
    val visionTokens: Int = 70,
    val onboardingDone: Boolean = false,
    val batteryExemptionAsked: Boolean = false,
    val photoPermissionAsked: Boolean = false,
    /**
     * Furthest-reached onboarding step as its explicit stable key (`OnboardingStep` in :app:
     * "photos", "model", "videos", "folders", "notifications", "start"); null = none persisted.
     * Not an ordinal and not `Enum.name`, so a rename or reorder is safe (patch 13.1).
     */
    val onboardingStep: String? = null,
    /** Slice 9: the limited-access intro card was dismissed or acted on; cleared for FULL/NONE/0 selected. */
    val partialAccessIntroDismissed: Boolean = false,
    /** Slice 9.1: draw the match score on result thumbnails; available in every build, off by default. */
    val showMatchScores: Boolean = false,
    /** Rev. 4.0: index and search videos. Written by onboarding and SetVideoIndexing only. */
    val indexVideos: Boolean = false,
)
enum class BackendMode { AUTO, GPU, CPU }   // AUTO = GPU for bulk index, CPU otherwise
```

### 1.7 Search

```kotlin
data class SearchFilters(
    val dateRange: DateRange? = null,
    val bucketIds: Set<Long> = emptySet(),   // empty = all folders
    val kinds: Set<MediaKind> = emptySet(),  // empty = all
)
data class DateRange(val fromMs: Long, val toMsExclusive: Long)

sealed interface SearchInput {
    data class Text(val query: String) : SearchInput
    /** [frameMs] null for a photo, or for a video opened from a name match (then its first stored frame is used). */
    data class Similar(val source: MediaId, val frameMs: Long? = null) : SearchInput
}

data class SearchResult(
    val nameMatches: List<NameMatch>,         // max 20, newest first, filtered
    val semantic: List<ScoredItem>,           // max 100 items, best first, name matches removed
    val dividerIndex: Int?,                   // first index in [semantic] below the divider; null = none
    val yearSuggestion: YearSuggestion?,
    val indexedFraction: Float,               // drives the "X% indexed" notice; items
)
data class ScoredItem(               // was ScoredPhoto (rev. 4.0)
    val id: MediaId,
    val kind: MediaKind,
    val score: Float,                // a video's best frame
    val frameMs: Long?,              // that frame's time; null for photos
)
data class NameMatch(val id: MediaId, val kind: MediaKind)
data class YearSuggestion(val year: Int, val queryWithoutYear: String)

data class ScoringConfig(
    val floor: Float,          // 0.64
    val gap: Float,            // 0.09
    val minScore: Float = 0.60f, // hide text search semantic results below this; find similar ignores it
    val topK: Int = 100,
    val nameMatchCap: Int = 20,
) {
    companion object { val DEFAULT = ScoringConfig(floor = 0.64f, gap = 0.09f, minScore = 0.60f) }
}

/**
 * Thresholds per index key. Only calibrated keys are known: currently the 70-token key, with DEFAULT.
 * Any other key (including 140 tokens, until E-2) returns DEFAULT and logs a warning with the index key only.
 */
interface ScoringConfigProvider { fun forIndex(indexKey: String): ScoringConfig }
```

### 1.8 Pure functions (unit-tested, no I/O)

```kotlin
object Divider {
    /** Index of the first semantic result below max(floor, best - gap). Result 0 is never below. */
    fun index(scores: FloatArray, config: ScoringConfig): Int?
}

object FileNameMatcher {
    /** Image and video extensions stripped from a query that ends with ".<ext>" (case-insensitive). Was IMAGE_EXTENSIONS. */
    val MEDIA_EXTENSIONS: Set<String> = setOf(
        "jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif",
        "mp4", "mov", "3gp", "mkv", "webm", "m4v",
    )
    /** Split on `_`, `-`, `.`, whitespace; lowercase; drop the extension (the part after the last `.`). */
    fun tokenize(fileName: String): Set<String>
    /**
     * Same splitting and lowercasing. The last token is dropped only if the trimmed query ends
     * with "." + one of MEDIA_EXTENSIONS ("IMG_1234.jpg" -> [img, 1234]; "beach jpg" keeps "jpg").
     */
    fun tokenizeQuery(query: String): List<String>
    /** True if every query word equals a file-name word. An empty query matches nothing. */
    fun matches(queryWords: List<String>, nameWords: Set<String>): Boolean
}

object YearDetector {
    /**
     * The first standalone year 1900..2099, or null. "Standalone" = not preceded or followed by a
     * letter or digit: (?<![\p{L}\p{N}])(19\d\d|20\d\d)(?![\p{L}\p{N}]).
     * "20230712" and "in2023" are not years; "2023_trip" and "2019-07" are.
     * queryWithoutYear: the year and every separator character directly before and after it
     * (whitespace, `_`, `-`, `.`, `,`, `/`) are replaced by one space; then whitespace is collapsed
     * and the result trimmed. "2023_trip" -> "trip"; "summer 2019-07" -> "summer 07";
     * "beach-2023-party" -> "beach party"; "2023" -> "".
     */
    fun detect(query: String): YearSuggestion?
}

object IndexDiff {
    data class Plan(
        val toIndex: List<MediaId>,          // photos newest first, then videos newest first
        val toRemove: Set<MediaId>,
        val toReindex: List<MediaId>,        // generation changed; photos newest first, then videos newest first
    )
    /**
     * eligible = catalog - excluded folders; toIndex = eligible - indexed - skipped;
     * toRemove = indexed - eligible; toReindex = indexed with a higher catalog generation.
     * A skipped photo whose generation changed is moved back into toIndex.
     * For photos on a volume in [rebuiltVolumes] (MediaStore version changed), an indexed photo is
     * reindexed when its catalog generation != the stored one (not only when higher).
     * Rules apply per item, photo or video. [indexed] covers both kinds (VectorIndex.indexedGenerations).
     * Must only be called with a successful catalog read (MediaCatalog throws otherwise).
     */
    fun plan(
        catalog: List<MediaItem>,
        excludedBucketIds: Set<Long>,
        indexed: Map<MediaId, Long>,
        skipped: Map<MediaId, SkippedPhoto>,
        rebuiltVolumes: Set<String> = emptySet(),
    ): Plan
}

object EtaEstimator {
    /**
     * All times are ACTIVE indexing time since the run started (paused time excluded);
     * RunIndexing keeps that clock. An implicit RateSample(0, 0) at run start always exists.
     * Rules, applied in this order (the first that matches wins):
     * 1. remaining == 0 -> Single(0).
     * 2. latest photosDone < MIN_SAMPLES_PHOTOS -> Unknown (in either phase).
     * 3. no rate can be computed (latest atMs == 0) -> Unknown.
     * 4. elapsedMs < RANGE_PHASE_MS -> rate over all samples; Range(t, t * RANGE_FACTOR).
     * 5. otherwise -> rate over the samples inside the last ROLLING_WINDOW_MS; if fewer than two
     *    samples fall inside it, the two most recent samples; Single(t). A sparse window falls
     *    back as stated and never produces Unknown on its own.
     * Rate between two samples = Δphotos / Δms. If Δms == 0 or Δphotos == 0 over the chosen
     * samples, use the overall rate (latest photosDone / latest atMs), which rules 2–3 guarantee
     * is defined and positive. t = remaining / rate, rounded to whole ms.
     * The estimator never reads a clock; pause handling is RunIndexing's (tested in U-RUN 9).
     */
    fun estimate(remaining: Int, samples: List<RateSample>, elapsedMs: Long): Eta
}
data class RateSample(val atMs: Long, val photosDone: Int)
sealed interface Eta {
    data object Unknown : Eta                              // fewer than ~20 photos measured
    data class Range(val minMs: Long, val maxMs: Long) : Eta
    data class Single(val ms: Long) : Eta
}

/** The hand-off decision for a waiting run (slice 9.3). */
enum class ChargingWaitMode { IN_APP, BACKGROUND }
fun chargingWaitMode(inForeground: Boolean): ChargingWaitMode

/** The one charging policy for every indexing start (slice 9.2). */
const val CHARGING_THRESHOLD = 100
enum class ChargingDecision { RUN_NOW, WAIT_FOR_CHARGER }
fun chargingDecision(
    trigger: IndexTrigger,
    pendingCount: Int,                // work units (rev. 4.0)
    updatesOnlyWhileCharging: Boolean,
    charging: Boolean,
    indexNow: Boolean = false,
): ChargingDecision

/** Rev. 4.0: which frames of a video are sampled. */
object FrameSampler {
    const val INTERVAL_MS = 5_000L
    const val MAX_FRAMES = 30
    /** n = clamp(ceil(durationMs / INTERVAL_MS), 1, MAX_FRAMES). 0 for durationMs <= 0. */
    fun frameCount(durationMs: Long): Int
    /** t_i = (i + 0.5) * durationMs / n, rounded down to whole ms; ascending; empty for durationMs <= 0. */
    fun times(durationMs: Long): List<Long>
}

/** Rev. 4.0: near-duplicate frames, compared before embedding. */
object FrameHash {
    /**
     * Calibrated by D-20 on the S22 (2026-11-04): 6 keeps keyframe repeats and does not drop
     * distinct frames. Valid only for the luma definition of §3.3b (9x8, luminance
     * 0.299 R + 0.587 G + 0.114 B, rounded); any other colour path needs its own calibration.
     */
    const val DEDUPE_MAX_DISTANCE = 6
    /**
     * dHash: bit (r, c) = luma[r][c] > luma[r][c + 1], for 8 rows x 8 columns of a 9-wide x 8-high input.
     * Bytes are read as unsigned (0..255). Throws on a size other than 72.
     */
    fun dHash(luma: ByteArray): Long
    fun distance(a: Long, b: Long): Int                  // popcount(a xor b)
    fun isNearDuplicate(a: Long, b: Long): Boolean = distance(a, b) <= DEDUPE_MAX_DISTANCE
}

/**
 * Rev. 4.0: the cost unit for pendingCount, escalation (> 50, > 500), the charging gate (> 100), the
 * background-wait merge, progress and the ETA. Labels the user reads count items, never units.
 */
object WorkUnits {
    /** 1 for a photo, FrameSampler.frameCount(durationMs) for a video (at least 1). */
    fun of(item: MediaItem): Int
}
```

The access level (`PhotoAccess`) comes only from `MediaCatalog.accessLevel()` (the system
permission state). Excluded folders, indexed counts and eligible counts never change it.

### 1.9 Use cases

Use cases are implemented in `:domain` against the interfaces of §1.5 and §1.5a. `:data` provides the implementations. Their tests are JVM tests in `:domain` with fakes.

#### `SearchPhotos`

```kotlin
class SearchPhotos @Inject constructor(
    private val engine: ModelEngine,
    private val vectorIndex: VectorIndex,
    private val vectorSearch: VectorSearch,
    private val runStore: IndexRunStore,
    private val settings: SettingsRepository,
    private val scoring: ScoringConfigProvider,
) {
    /** Caller debounces (~200 ms). Throws IndexMismatchException if engine and index keys differ. */
    suspend operator fun invoke(input: SearchInput, filters: SearchFilters): SearchResult
}
class IndexMismatchException(val engineKey: String, val indexKey: String) : Exception()
```

Behaviour:
1. `vectorIndex.metadata()` is null → return an empty result with `indexedFraction = 0f`.
2. **Text:** `engine.use(UI, preferred)`, where `preferred` is GPU if `backendMode == GPU`, else CPU. Inside the block, if `embedder.descriptor.indexKey != metadata.indexKey`, throw `IndexMismatchException`; otherwise call `embedText`. Name matches come from `vectorSearch.nameMatches(FileNameMatcher.tokenizeQuery(q), filters, config.nameMatchCap)`. Semantic results come from `topK(…, config.topK, exclude = nameMatches)`. The year suggestion comes from `YearDetector` and is never applied.
3. **Similar:** for a photo `vectorIndex.get(source)`; for a video `vectorIndex.frame(source, frameMs ?: 0)` (the first stored frame when `frameMs` is null; rev. 4.1: the UI never sends a null `frameMs` for a video, because Find similar is disabled for a name match). Null means an empty result. No embedder call and no key check. No name matches. `exclude = {source}` (the whole video). `yearSuggestion = null`.
4. `dividerIndex = Divider.index(semantic scores, scoring.forIndex(metadata.indexKey))`, on item scores (a video's best frame); `minScore` likewise (text only).
5. `indexedFraction` (items): `eligible = runStore.lastEligibleCounts().total(settings.indexVideos)`. If eligible is 0, the value is `1f`; otherwise `min(1f, vectorIndex.count().toFloat() / eligible)`. The per-kind split lets the fraction follow the video scope without a run (patch 13.2, B2).
6. It does not write search history. The UI does that on submit or when a result is opened.

#### `RunIndexing`

```kotlin
class RunIndexing @Inject constructor(
    private val catalog: MediaCatalog,
    private val frames: VideoFrameSource,                         // rev. 4.0
    private val vectorIndex: VectorIndex,
    private val failureLog: FailureLog,
    private val engine: ModelEngine,
    private val embedderFactory: EmbedderFactory,
    private val modelFiles: ModelFiles,
    private val settings: SettingsRepository,
    private val runStore: IndexRunStore,
    private val pauses: PauseConditions,
    private val clock: Clock,
    private val stageTimings: StageTimings = StageTimings.NONE,   // patch 5.2
) {
    /**
     * Catalog read + diff, no writes: work units (§1.8 WorkUnits) of toIndex + toReindex. Throws CatalogUnavailableException.
     * Used only for the > 500 escalation and the > 50 foreground decision; a count of 0 does not
     * skip the run, because the plan may still contain removals (patch 6.6).
     */
    suspend fun pendingCount(): Int = pendingScope().units

    /** Work units, item count and whether the pending plan contains videos (rev. 4.0). */
    suspend fun pendingScope(): IndexScope

    /** Work units of every eligible item; FIRST_INDEX/REINDEX and the charging gate use this. */
    suspend fun eligibleCount(): Int = eligibleScope().units

    suspend fun eligibleScope(): IndexScope

    /** One run: diff, then embed photos in batches of [batchSize] and videos one at a time on [backend], checkpointing after each batch and each video. */
    fun run(trigger: IndexTrigger, backend: BackendKind, batchSize: Int = 16): Flow<IndexProgress>
}

/** Rev. 4.0: work units for gates/progress, items for labels, and whether videos are in scope. */
data class IndexScope(val units: Int, val items: Int, val hasVideos: Boolean)

/** Implemented by RunIndexingRunner in :data; the coordinator's scheduling view of RunIndexing. */
interface IndexingRunner {
    suspend fun pendingScope(): IndexScope
    suspend fun eligibleScope(): IndexScope
    suspend fun pendingCount(): Int = pendingScope().units
    suspend fun eligibleCount(): Int = eligibleScope().units
    /** Cheap permission check for the run-start log line. */
    fun accessLevel(): PhotoAccess
    fun run(trigger: IndexTrigger, backend: BackendKind): Flow<IndexProgress>
}

enum class IndexTrigger { FIRST_INDEX, APP_OPEN, PERIODIC, RETRY_SKIPPED, REINDEX }

data class IndexProgress(
    val phase: IndexPhase,
    val done: Int,                   // work units
    val total: Int,                  // work units
    val skipped: Int,
    val backend: BackendKind?,       // the backend that actually embeds (see below), not the requested one
    val msPerPhoto: Float?,          // rolling median per embed (photo or frame); name kept
    val eta: Eta,                    // from work units
    val pause: PauseReason?,
    val abort: AbortReason?,         // non-null only when phase == ABORTED
    // rev. 4.0:
    val kind: MediaKind?,            // part of the plan being worked on; null in DIFFING, loading phases and when done
    val photosDone: Int, val photosTotal: Int,
    val videosDone: Int, val videosTotal: Int,
)
enum class IndexPhase { DIFFING, LOADING_MODEL, PREPARING_GPU, INDEXING, PAUSED, SWITCHING_BACKEND, DONE, ABORTED }
enum class PauseReason { THERMAL, LOW_BATTERY, BATTERY_SAVER, USER }
enum class AbortReason { NO_PERMISSION, CATALOG_FAILED, EMPTY_GALLERY, MODEL_MISSING, ENGINE_FAILED, INDEX_MISMATCH }
```

`pauses` is the pause input: `run` reads `pauses.active` between photos and, while paused, waits with `active.first { it.isEmpty() }`. It is a constructor dependency (`PauseConditions`), not a `run` parameter and not a raw `Flow<Set<PauseReason>>`. Whether a worker-path run waits or is stopped at that point is decided by `IndexingCoordinator` (`runtime-behaviour.md` §1), not by `RunIndexing`.

`stageTimings` records the per-photo duration of each stage, measured with the injected `Clock`; it feeds the per-minute diagnostics line (patch 5.2, rev. 4.0). The full contract, in `:domain`:

```kotlin
enum class IndexStage { READ, EMBED, UPSERT, EXTRACT }
// READ: MediaCatalog.readImage (decode, resize, JPEG encode)
// EMBED: Embedder.embedImage (photo or video frame)
// UPSERT: one VectorIndex.upsert transaction, divided by the photos in the batch
// EXTRACT: open + frame extraction + hash, per sampled video frame

interface StageTimings {
    /** [photosInBatch] applies only to UPSERT; the other stages are always one item. */
    fun record(stage: IndexStage, durationMs: Long, photosInBatch: Int = 1)
    /** Counts one sampled video frame that was embedded (true) or dropped as a near-duplicate (false). */
    fun recordFrame(embedded: Boolean) = Unit
    /** Counts a later video frame that failed to decode and was left out of its video. */
    fun recordFrameFailure() = Unit
    companion object { val NONE: StageTimings }  // records nothing
}
```

The `:data` accumulator behind the diagnostics line keeps one minute of samples and exposes: `readMs`, `embedMs`, `upsertMs`, `extractMs` (medians; `-` when empty), and the integer counters `framesEmbedded`, `framesDropped`, `framesFailed`. The per-minute line prints all of them. `framesDropped` counts near-duplicate frames; `framesFailed` counts later-frame decode failures (the video still indexes with the frames it has).

`run` ends at DONE. For a GPU run, `IndexingCoordinator` switches the engine to GPU before the flow starts (§1.4), emits `SWITCHING_BACKEND` after the flow completes, applies the end rule of §1.4, and emits the final DONE. On ABORTED or cancellation it applies the same end rule without emitting `SWITCHING_BACKEND`. `RunIndexing` never emits `SWITCHING_BACKEND`.

**Backend in progress.** `IndexProgress.backend` is the backend that does the work: before the first embed, the backend of the loaded engine if it is `Ready`, otherwise the requested one; from the first `use` onwards, `embedder.backend`. Every later emission (PAUSED, ABORTED, DONE) carries it. The coordinator state and the diagnostics line take the backend from the progress.

`run` behaviour, in order:
1. `modelFiles.status() == MISSING` → ABORTED(MODEL_MISSING).
2. `catalog.accessLevel() == NONE` → ABORTED(NO_PERMISSION). `allMedia(includeVideos = settings.indexVideos && catalog.videoAccess())` throws → ABORTED(CATALOG_FAILED). Empty catalog (no photos and no videos) with FULL access → ABORTED(EMPTY_GALLERY) (not a failure for the UI: "No photos found on this device"). Nothing is deleted in either case.
3. `expected = IndexMetadata.from(embedderFactory.descriptorFor(settings.visionTokens), clock.nowMs())`. If `metadata()` is null, call `resetFor(expected)`. If the stored key differs from `expected.indexKey` → ABORTED(INDEX_MISMATCH).
4. When `indexVideos` is on but `videoAccess()` is false, indexed videos are treated like vectors on an unmounted volume: never removed, nothing embedded. `rebuiltVolumes` = volumes whose `catalog.volumeVersions()` value differs from `runStore.mediaStoreVersions()`. A volume with no stored version is not rebuilt. Then `IndexDiff.plan(…, rebuiltVolumes)`.
5. **Removals:** keep only ids whose `indexedVolumes()` volume is in `mountedVolumes()`. If access is PARTIAL, apply them immediately (no mass guard). Otherwise, if the removal set is more than 30% of `count()` and more than 500 items, use `pendingMassRemoval()`:
   - nothing pending → store `(n, now)`, skip the removals;
   - pending, `now − firstSeenMs ≥ 10 min`, n within ±10% → apply and clear;
   - pending, within ±10%, less than 10 min old → skip, keep the pending value;
   - pending, n outside ±10% → replace with `(n, now)`, skip.

   Below the threshold: clear any pending value and apply.
6. `setLastEligibleCounts(EligibleCounts(photos, videos))`, `setLastExcludedCount(catalog photos in excluded folders)`, `setLastAccessLevel(access)`. `ReconcileIndex` writes the same values after every successful catalog read, so a deletion/revocation refreshes the scope without a run (13.4 A).
7. **INDEXING:** `toReindex` first, then `toIndex` (each photos first, then videos), via `engine.use(INDEXER, backend)`. A partial photo batch is upserted before the first video. Videos follow the video path below. An empty plan goes straight to step 8 without calling `engine.use`. Cancellation and `pauses.active` are checked between photos; active time stops while paused. One `upsert` per batch. Failures are classified by the step that threw, then by type, first match wins:

   | Step | Exception | Result |
   |---|---|---|
   | any | `CancellationException` | rethrown; never recorded |
   | `readImage` | `ImageDecodeException` | `recordFailure(PHOTO, DECODE)` |
   | `readImage` | `IOException` | `recordFailure(PHOTO, IO)` |
   | `readImage` | anything else | `recordFailure(PHOTO, UNKNOWN)` |
   | `use` / `embedImage` | `EmbedderLoadException` | ABORTED(ENGINE_FAILED); nothing recorded for the photo (the coordinator handles the AUTO GPU→CPU fallback) |
   | `embedImage` | anything else | `recordFailure(PHOTO, EMBED)` |
   **Video path**, per video:
   1. `durationMs <= 0` → `recordSkipped(VIDEO, DECODE)` without opening it (final; counts as skipped, 13.4 C).
   2. `frames.open(id)`, then for each `t` in `FrameSampler.times(durationMs)`: `frameAt(t)` → `FrameHash.dHash` → dropped if `isNearDuplicate` with the last kept frame (counts as one done work unit) → otherwise `embedImage` and keep. The first frame is always kept.
   3. After the last time: `upsertVideo` with the kept frames. This is the video's checkpoint. If no frame was kept (and no earlier step failed), `recordSkipped(VIDEO, DECODE)` and no row is written (13.4 C).
   4. Cancellation and `pauses.active` are checked **between frames**. A paused run keeps the current video's frames in memory and continues; a cancelled run, or a worker-path stop, discards them (at most 30 units redone).
   5. The reader is closed when the video ends, fails or is cancelled.
   6. Failures, first match wins:

   | Step | Exception | Result |
   |---|---|---|
   | any | `CancellationException` | rethrown; never recorded |
   | `open` | `ImageDecodeException` | `recordSkipped(VIDEO, DECODE)`; the video is not indexed (final, 13.4 C) |
   | `open` | `IOException` | `recordFailure(VIDEO, IO)` |
   | `frameAt`, first frame | `ImageDecodeException` | `recordSkipped(VIDEO, DECODE)`; the video is not indexed (final) |
   | `frameAt`, later frame | `ImageDecodeException` | that frame is left out; the video is indexed with the frames it has. `StageTimings.recordFrameFailure()` increments the `framesFailed` diagnostics counter (logged as a count) |
   | `frameAt` | `IOException` | `recordFailure(VIDEO, IO)`; its frames are discarded |
   | `use` / `embedImage` | `EmbedderLoadException` | ABORTED(ENGINE_FAILED), as for photos |
   | `embedImage` | anything else | `recordFailure(VIDEO, EMBED)`; its frames are discarded |
   | any | anything else | `recordFailure(VIDEO, UNKNOWN)` |
8. **DONE:** `setMediaStoreVersions(catalog.volumeVersions())` (only here, so an interrupted run retries the `!=` comparison). For APP_OPEN, PERIODIC and RETRY_SKIPPED also `setLastUpdateCompletedMs(now)`.

`bulkIndexInProgress`, `bulkIndexTrigger` and `userPaused` are written by the coordinator and the service, not by `RunIndexing`.

#### `SearchableCount`

The one searchable-count definition (patch 8.3, item C), used by the banner and the completion notification.

```kotlin
class SearchableCount @Inject constructor(
    private val catalog: MediaCatalog,
    private val vectorIndex: VectorIndex,
    private val settings: SettingsRepository,
) {
    /** indexed ∩ currently eligible (access level, excluded folders). Null when the catalog cannot be read. */
    suspend operator fun invoke(exposed: Collection<MediaItem>? = null): Int?
}
```

Counts items (photos + videos). Null `exposed` reads `allMedia(includeVideos = settings.indexVideos && catalog.videoAccess())`. `exposed` lets a caller pass a catalog it already holds; null reads MediaStore. Excluded folders are
applied here, so a folder whose vectors have not been removed yet does not inflate the count.

#### `ReconcileIndex`

Runs at app start and on every resume (patch 8.2, item D).

```kotlin
/** Testable permission-result seam; `ReconcileIndex` implements it. */
fun interface IndexReconciler {
    suspend operator fun invoke(): ReconcileResult
}

class ReconcileIndex @Inject constructor(
    private val catalog: MediaCatalog,
    private val vectorIndex: VectorIndex,
    private val failureLog: FailureLog,
    private val embedderFactory: EmbedderFactory,
    private val settings: SettingsRepository,
    private val runStore: IndexRunStore,
    private val clock: Clock,
) : IndexReconciler {
    override suspend operator fun invoke(): ReconcileResult
}

sealed interface ReconcileResult {
    data object NoChange : ReconcileResult
    /** The catalog could not be read; nothing was deleted. */
    data object Unavailable : ReconcileResult
    data class Changed(
        val removed: Int,
        val purged: Boolean,
        val indexingNeeded: Boolean,   // added or edited photos: the caller requests APP_OPEN
    ) : ReconcileResult
}
```

- `NONE` access → purge: `vectorIndex.resetFor(IndexMetadata.from(descriptorFor(visionTokens), now))` removes every vector and failure row (the metadata row is rewritten).
- Otherwise it compares both directions: indexed − exposed is pruned except vectors on an unmounted volume; exposed − indexed (or a changed generation) means `indexingNeeded`.
- Failure-only IDs (`failureLog.failureKinds()` without a vector row) are pruned too when exposed no longer contains them; they are part of the rescan-deferral count and of `removed`.
- A failed catalog read returns `Unavailable` and deletes nothing.
- `mountedVolumes()`/`indexedVolumes()` supply the unmounted-volume guard.
- After a successful catalog read it writes the eligible scope (photos, videos, excluded, access) through `IndexRunStore`, exactly as the run's DIFFING does; `NONE` access writes zero. The values only change when the catalog or access changed. This keeps `pending` at 0 after a deletion/revocation that starts no run (13.4 A).
- **Videos (rev. 4.0):** it reads the catalog as the run does (`allMedia(includeVideos = settings.indexVideos && catalog.videoAccess())`). With `indexVideos` on but no video access, video rows are left out of the comparison (never pruned, never `indexingNeeded`). With `indexVideos` off, any leftover video rows are pruned. A new or edited video sets `indexingNeeded`. The rescan-like-exposure deferral counts items.

#### `RecheckAccess`

```kotlin
class RecheckAccess @Inject constructor(
    private val reconcile: IndexReconciler,
    private val indexing: IndexingControl,
) {
    /** Serialized, idempotent; requests APP_OPEN only when Changed.indexingNeeded. */
    suspend operator fun invoke()
}
```

#### `SetUserPaused` (rev. 4.6, patch 13.5 F)

```kotlin
class SetUserPaused @Inject constructor(
    private val runStore: IndexRunStore,
) {
    /** Sole writer; returns [paused]. */
    suspend operator fun invoke(paused: Boolean): Boolean
    /** Flips the persisted value and returns the new state (notification action). */
    suspend fun toggle(): Boolean
}
```

The in-app control, the notification action and the dev tools all reach this use case; every surface observes `IndexRunStore.userPaused` (through `IndexingCoordinator.userPaused`). The mutex serialises a double tap. `IndexingCoordinator` exposes `suspend fun setUserPaused(value)`, `suspend fun toggleUserPaused(): Boolean`, `pause()` and `resume()` as thin delegations. The notification's PendingIntent carries one `TOGGLE_PAUSE` command and is rebuilt from the observed state.

#### `ChangeModel`

```kotlin
class ChangeModel @Inject constructor(
    private val modelFiles: ModelFiles,
    private val embedderFactory: EmbedderFactory,
    private val vectorIndex: VectorIndex,
    private val settings: SettingsRepository,
    private val engine: ModelEngine,
    private val indexing: IndexingControl,
    private val clock: Clock,
) {
    /** Throws ModelVerificationException if the model file fails verification; nothing is changed then. */
    suspend operator fun invoke(newVisionTokens: Int)
}
class ModelVerificationException : Exception()
```

Order:
1. `modelFiles.verify()`. Failure → throw, change nothing.
2. Inside `indexing.withIndexingStopped { … }`:
   - `vectorIndex.resetFor(IndexMetadata.from(embedderFactory.descriptorFor(newVisionTokens), clock.nowMs()))`;
   - `settings.update { it.copy(visionTokens = newVisionTokens) }`;
   - `engine.unload()`.
3. `indexing.request(REINDEX)`.

Crash recovery: a crash between `resetFor` and the settings write leaves the index key and the engine key different. Search then throws `IndexMismatchException`, whose "Rebuild index" action calls `ChangeModel(currentTokens)`. "Clear index" in Settings is `ChangeModel(current visionTokens)`.

`FindSimilar` is not a separate class: `SearchInput.Similar` reuses the stored vector of the source photo or video frame (no embedder call). It is unavailable for items not yet indexed (`VectorIndex.get(id) == null` for a photo, `getVideo(id) == null` for a video), and, from rev. 4.1, for a video without a frame time (a name match).

#### `SetVideoIndexing` (rev. 4.0)

```kotlin
class SetVideoIndexing @Inject constructor(
    private val vectorIndex: VectorIndex,
    private val settings: SettingsRepository,
    private val indexing: IndexingControl,
) {
    suspend operator fun invoke(enabled: Boolean)
}
```

- `true`: `settings.update { it.copy(indexVideos = true) }`, then `indexing.request(APP_OPEN)`. The normal start path applies (charging gate, > 500 escalation).
- `false`: inside `indexing.withIndexingStopped { vectorIndex.deleteAllVideos(); settings.update { it.copy(indexVideos = false) } }`. This bypasses the diff and the large-drop guard (an explicit user action), and `withIndexingStopped` also cancels any charging wait.
- `indexVideos` changes only through this use case and onboarding.

---

## 2. `:embedding-litert`

### 2.1 Model artifact config

```kotlin
object ModelArtifact {
    const val MODEL_ID = "embeddinggemma-2-text-vision-440m"
    const val REPO = "litert-community/embeddinggemma-2-text-vision-440m-litert-lm"
    const val COMMIT = "e301f74d5551b0c2641bd5cb4652a76239d5c5f8"
    const val FILE = "embeddinggemma-2-text-vision-440m.litertlm"
    const val SHA256 = "92dcbea108899e5d6e30d919b0744f90d9967e80c67a4ab5503ac16d54f62eb0"
    const val SIZE_BYTES = 387_710_976L  // verified download, 2026-10-22
    val URL = "https://huggingface.co/$REPO/resolve/$COMMIT/$FILE"
}
```

### 2.2 `LiteRtEmbedder`

Port of the benchmark's `LiteRtRuntime`:

- Constructor: `(modelFile: File, cacheRoot: File, backend: BackendKind, visionTokens: Int)`. CPU threads fixed at 4, `maxInputLength` 2048, `audioBackend = Backend.CPU(1)`, `cacheDir = cacheRoot/litert-<gpu|cpu>`.
- Engine calls run on `Dispatchers.IO` (blocking native calls). `computeEmbedding()` is thread-safe per the LiteRT-LM embedding docs; `load()` (`initialize()`) is never called on the main thread.
- `load()` wraps `initialize()`; on failure it closes the half-built engine (as the spike does) and throws `EmbedderLoadException`.
- `embedText` prepends `descriptor.queryPrefix`.
- Output: `Embedding.of(result.embedding)`; assert `dims == 768`.
- Manifest: the two `<uses-native-library>` entries from `toolchain-versions.md` go in `:app`.
- R8: keep rules for `com.google.ai.edge.litertlm.**` (JNI).

`LiteRtEmbedderFactory.descriptorFor(t)` builds the same descriptor that `create(_, t)` puts on the embedder (tested by U-DESC).

---

## 3. `:data`: Room schema

Database `photo_index.db`, version 1 (the video tables were added in place in rev. 4.0, before any public release), `exportSchema = true` (schemas in `data/schemas/`). Platform SQLite.

### 3.1 `photo_vector`

| Column | Type | Notes |
|---|---|---|
| `media_id` | INTEGER PK | MediaStore `_ID` |
| `volume` | TEXT NOT NULL | |
| `embedding` | BLOB NOT NULL | 768 × float16, little-endian (1536 bytes) |
| `backend` | TEXT NOT NULL | `GPU` / `CPU` |
| `generation_modified` | INTEGER NOT NULL | |
| `date_taken_ms` | INTEGER NOT NULL | |
| `bucket_id` | INTEGER NOT NULL | |
| `display_name` | TEXT NOT NULL | |
| `indexed_at_ms` | INTEGER NOT NULL | From the injected `Clock` |

Indexes: none beyond the primary key (all search happens on the in-memory cache; the diff reads the whole table).

float16 conversion lives in `data` (`android.util.Half` or a manual bit conversion); `domain` only sees `FloatArray`.

### 3.2 `index_metadata` (exactly one row)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | always 1 |
| `index_key` | TEXT NOT NULL | `EmbedderDescriptor.indexKey` |
| `model_id`, `runtime`, `quantization` | TEXT NOT NULL | |
| `vision_tokens`, `dims` | INTEGER NOT NULL | |
| `created_at_ms` | INTEGER NOT NULL | |

### 3.3 `index_failure`

| Column | Type | Notes |
|---|---|---|
| `media_id` | INTEGER PK | |
| `attempts` | INTEGER NOT NULL | skipped when ≥ 3 |
| `kind` | TEXT NOT NULL | `MediaKind`: `PHOTO` or `VIDEO` (patch 11.1) |
| `reason` | TEXT NOT NULL | `FailureReason` |
| `generation_modified` | INTEGER NOT NULL | at the last attempt |
| `last_attempt_ms` | INTEGER NOT NULL | |

A successful embed deletes the row. `delete(ids)` removes the failure row for every ID passed in, whatever its kind and whether or not a vector row exists, because `media_id` is unique across photos and videos. `deleteAllVideos` removes every row with `kind = VIDEO`, including videos that never acquired a `video_item` row. Reconcile and the run's removal step pass failure-only IDs (no vector row) to `delete` when their item is gone from MediaStore; with `indexVideos` on and no video access, video failure rows are kept. The table is not shown anywhere except the skipped-items list (photos and, with video indexing on, videos; 13.4 C).

### 3.3a `video_item` (rev. 4.0)

| Column | Type | Notes |
|---|---|---|
| `media_id` | INTEGER PK | Files `_ID` |
| `volume` | TEXT NOT NULL | |
| `generation_modified` | INTEGER NOT NULL | |
| `date_taken_ms` | INTEGER NOT NULL | |
| `bucket_id` | INTEGER NOT NULL | |
| `display_name` | TEXT NOT NULL | |
| `duration_ms` | INTEGER NOT NULL | |
| `frame_count` | INTEGER NOT NULL | kept frames |
| `indexed_at_ms` | INTEGER NOT NULL | |

### 3.3b `video_frame` (rev. 4.0)

| Column | Type | Notes |
|---|---|---|
| `media_id` | INTEGER NOT NULL | part of the PK |
| `frame_ms` | INTEGER NOT NULL | requested time; part of the PK |
| `embedding` | BLOB NOT NULL | 768 × float16, as `photo_vector` |
| `backend` | TEXT NOT NULL | `GPU` / `CPU` |

The 9×8 luma that `FrameHash` consumes is made from the scaled frame with luminance
`0.299 R + 0.587 G + 0.114 B`, rounded to a byte, before the frame is embedded. D-20
(S22, 2026-11-04) calibrated `FrameHash.DEDUPE_MAX_DISTANCE = 6` on that definition: the drop
rate was 18.3% (26/142), 24 of them distance-0 keyframe repeats, while distinct frames measured
5–12 (static clip), 9–26 (screen recording) and ≥13 (all other clips). Changing the luma weights
or the downscale path invalidates the threshold and needs a new D-20 pass.

Primary key `(media_id, frame_ms)`; its leading column serves deletes by video. No foreign key: deletes go through `VectorIndex`, in transactions. `index_failure` (§3.3) holds video failures too; its `kind` column separates them from photos.

### 3.4 `search_history`

| Column | Type | Notes |
|---|---|---|
| `query` | TEXT PK | trimmed, case preserved; re-adding updates the timestamp |
| `used_at_ms` | INTEGER NOT NULL | |

Trimmed to the newest 20 on each insert.

### 3.5 In-memory search cache

- `SearchCache` implements `VectorSearch` (§1.5a).
- `FloatArray` of `n × 768` (row-major) plus parallel arrays: `MediaId`, `dateTakenMs`, `bucketId`, tokenized file name. Rev. 4.0: rows are photos and video frames, with parent `MediaId`, `MediaKind` and `frameMs` per row; filters (date, folder, kind) use the parent's values; name tokens are kept once per item.
- About 31 MB per 10k photos; ~3 KB per frame row (1,000 one-minute videos ≈ 12k frames ≈ +37 MB). Brute-force dot product over the filtered rows.
- Rebuilt from the table when marked stale by `VectorIndex.changes`, at most once every ~20 s during the bulk index; the previous snapshot serves searches while rebuilding.

---

## 4. `:data`: DataStore keys (Preferences)

File: `settings.preferences_pb`.

| Key | Type | Default | Maps to |
|---|---|---|---|
| `excluded_bucket_ids` | `Set<String>` | empty | `AppSettings.excludedBucketIds` (Long as string) |
| `history_enabled` | Boolean | true | `historyEnabled` |
| `updates_only_charging` | Boolean | true | `updatesOnlyWhileCharging`: "Index large batches only while charging" (the key name is historical; the policy is `chargingDecision` in §1.8) |
| `backend_mode` | String | `AUTO` | `backendMode` |
| `vision_tokens` | Int | 70 | `visionTokens` |
| `onboarding_done` | Boolean | false | `onboardingDone` |
| `battery_exemption_asked` | Boolean | false | `batteryExemptionAsked` |
| `photo_permission_asked` | Boolean | false | `photoPermissionAsked`: the system photo dialog returned at least once (permanent-denial inference) |
| `onboarding_step_key` | String | absent | `AppSettings.onboardingStep`: the furthest-reached step's explicit stable key; cleared on completion and by reset-onboarding. The old `onboarding_step` Int is read only to detect a legacy ordinal, which is discarded and restarts onboarding at `PHOTOS` (patch 13.1) |
| `partial_access_intro_dismissed` | Boolean | false | `AppSettings.partialAccessIntroDismissed`: the limited-access intro card was dismissed or acted on; reset to false when access is FULL, NONE or PARTIAL with 0 selected |
| `index_videos` | Boolean | false | `AppSettings.indexVideos` (rev. 4.0): written only by onboarding and `SetVideoIndexing` |
| `show_match_scores` | Boolean | false | `AppSettings.showMatchScores`: draw the two-decimal match score on result thumbnails; the only source for the overlay (the old debug store is gone) |
| `bulk_index_in_progress` | Boolean | false | `IndexRunStore.bulkIndexInProgress`: interrupted-run detection on app open |
| `bulk_index_trigger` | String | "" | `IndexRunStore.bulkIndexTrigger`: an `IndexTrigger` name, written and cleared together with `bulk_index_in_progress` (patch 6.6) |
| `user_paused` | Boolean | false | `IndexRunStore.userPaused`: survives process death |
| `model_file_sha256` | String | "" | Last verified hash of the installed model file (`ModelFilesImpl`) |
| `mediastore_versions` | `Set<String>` | empty | `IndexRunStore.mediaStoreVersions`: `volume=version` pairs (`runtime-behaviour.md` §4.3) |
| `pending_mass_removal` | Int | 0 | `IndexRunStore.pendingMassRemoval.count` (0 = none) (`runtime-behaviour.md` §4.4) |
| `pending_mass_removal_at_ms` | Long | 0 | `IndexRunStore.pendingMassRemoval.firstSeenMs` |
| `last_access_level` | String | "" | `IndexRunStore.lastAccessLevel` (`""` = null) |
| `last_eligible_photos` | Int | 0 | `IndexRunStore.lastEligibleCounts().photos` |
| `last_eligible_videos` | Int | 0 | `IndexRunStore.lastEligibleCounts().videos` |
| `last_excluded_count` | Int | 0 | `IndexRunStore.lastExcludedCount` (banner "excluded" count) |
| `last_update_completed_ms` | Long | 0 | `IndexRunStore.lastUpdateCompletedMs` (Samsung delay hint) |
| `mobile_data_allowed_for_download` | Boolean | false | `ModelDownloadPrefs.mobileDataAllowed`: user approved the model download on mobile data |

`visionTokens` changes only through `ChangeModel`, never by writing the key directly. The indexing keys (`bulk_index_in_progress`, `bulk_index_trigger`, `user_paused`, `mediastore_versions`, `pending_mass_removal*`, `last_*`) are accessed only through `IndexRunStore`; `mobile_data_allowed_for_download` only through `ModelDownloadPrefs`.

---

## 5. Settled small decisions

| Item | Value |
|---|---|
| Batch size between checkpoints | 16 photos |
| Search history size | 20 |
| CPU threads | 4 |
| Preprocessed image | long side 1024 px, JPEG q90, EXIF applied |
| Engine concurrency | embed calls concurrent (engine is thread-safe); shared lease vs exclusive lease for close/switch/unload |
| Debounce | 200 ms (in the ViewModel) |
| Use-case location | `:domain`, against port interfaces (§1.5a) |
| Pause state | One hot `StateFlow` per process with one hysteresis rule; signals registered once at process start (patches 6.4–6.5) |
| Results scroll-to-top | `SearchUiState.resultsRevision` increments per request; `appliedResultsRevision` is set when `SearchSucceeded` applies the result set. The grid scrolls to item 0 when the applied generation changes; a configuration change or recomposition does not. |
| Queued-run line | `queuedRunVisible(active, queued, activeAccess, currentAccess, activeEligible, currentEligible)`: a deferred service trigger always shows; a deferred update shows only when the active run's stored diff used a different access level or eligible count. |
| Excluded-folders subtitle | `None` when the set is empty; `N folders` otherwise; add `· M photos` only from the already-loaded folder counts (no extra scan). |
| Match-score overlay | `AppSettings.showMatchScores` (default false) is the only state; the toggle is in Advanced in every build, and the overlay label is `search_match_score`. The old debug SharedPreferences store is removed. |
| Photo access | Only `MediaCatalog.accessLevel()` (the system permission) decides FULL/PARTIAL/NONE. Exclusions and indexed/eligible counts never feed it. |
| Charging gate | `chargingDecision` runs in `IndexingCoordinator` before every local run. With the setting on and unplugged, every trigger waits only above `CHARGING_THRESHOLD` (100); FIRST_INDEX/REINDEX pending is all eligible, update pending is new/changed. A foreground wait holds the run slot; a background wait is the charging one-shot. Both observe "Index now". |
| Waiting UI | `IndexingCoordinatorState.waitingForCharger/waitingTrigger/waitingPending`; the banner shows "Waiting for charger · N photos" with **Index now**. Rev. 4.0: `waitingPending` is work units; the state gains `waitingItems: Int` and `waitingHasVideos: Boolean`, and the label becomes "N photos and videos" when videos are pending. The final unplug rule: only the start is gated, a started run continues. |
| Video frames (rev. 4.0) | Every 5 s, at most 30 per video, nearest keyframe, long side 1024 px, JPEG q90; dHash dedupe before embedding; a video is checkpointed whole |
| Work units (rev. 4.0) | 1 per photo, `FrameSampler.frameCount` per video. Gates, merge, progress and ETA use units; labels use items |
