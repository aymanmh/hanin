# Phase 2: video indexing (spec delta)

**Status: history (2026-11-04).** Merged into `spec.md` (rev. 4.0), `code-contracts.md` (rev. 4.0), `runtime-behaviour.md` (rev. 4.0), `test-plan.md` (rev. 4.0), `toolchain-versions.md` and `AGENTS.md`. Those documents are normative; this file records how the phase-2 design was reached and is not given to the coding agent as a working document.

**Sources:** the phase-2 design interview (2026-10-27) and the complexity review that followed it. The decisions are final unless a device check below says otherwise.

**When:** after slice 9, before the first public release. v1 ships with photos and videos. Room stays at **version 1**, edited in place; development phones clear the app's data and reindex once.

---

## 1. Product (`spec.md` §1)

- Phase 2 is in v1. The product line becomes: search the **photos and videos** on the phone with natural language.
- Videos are optional. The user chooses during onboarding (with a time estimate) and can change it in Settings.
- Videos are searched by **frames**: a frame every 5 s, near-duplicate frames dropped, at most 30 frames per video. A result opens in an in-app player, paused at the matching moment.
- Not in phase 2: audio or speech, video as the query, editing or trimming, timeline markers for other matching moments (candidate after release), matching-frame grid thumbnails (candidate after release).
- Still read-only: the app never edits, moves or deletes the user's files.

---

## 2. Decisions

| # | Topic | Decision |
|---|---|---|
| V-1 | Sampling | `n = clamp(ceil(duration / 5 s), 1, 30)` frames at `t_i = (i + 0.5) × duration / n`. Videos up to 2.5 min get one frame about every 5 s; longer videos get 30 frames spread evenly. No length or size limit |
| V-2 | Frame extraction | `MediaMetadataRetriever.getScaledFrameAtTime(t, OPTION_CLOSEST_SYNC, 1024, 1024)`: nearest keyframe, long side 1024 px, then JPEG q90 like photos (§3.5 of the spec). The **requested** time is stored |
| V-3 | Near-duplicates | 64-bit dHash of a 9×8 grayscale copy of the frame, compared with the last **kept** frame of the same video; Hamming distance ≤ `DEDUPE_MAX_DISTANCE` (start 6, set by D-20) → dropped before embedding. The first frame is always kept |
| V-4 | Storage | New tables `video_item` and `video_frame`. `photo_vector` unchanged. Same float16 vectors, same backend column |
| V-5 | Checkpoint | A video counts as indexed only when all its kept frames and its `video_item` row are written in one transaction |
| V-6 | Run shape | **One run, one plan.** The plan holds photos and videos; order: reindexed photos, new photos, reindexed videos, new videos, each newest first. No new trigger, no chaining; the run slot, bulk flag, pause and cancellation rules are unchanged |
| V-7 | Catalog | One MediaStore query on the Files collection returns images and videos. The diff, the wipe guards and the volume versions work over that single list |
| V-8 | Permission | `READ_MEDIA_IMAGES` + `READ_MEDIA_VIDEO` (+ `READ_MEDIA_VISUAL_USER_SELECTED` on 34+) in every request that asks today: onboarding, the NONE request and **Add or change selected photos**. Android shows one "photos and videos" dialog. The video choice controls indexing only. `PhotoAccess` still comes from the image permission alone |
| V-9 | Onboarding | The video choice comes **after** the permission step, so it can show the real number of videos and an estimate from their durations (possible now that the permission no longer depends on the choice) |
| V-10 | Turning videos off | Always deletes the video index, after one confirmation that states the rebuild time. Runs with indexing stopped, outside the diff and its large-drop guard |
| V-11 | Results | One tile per video, scored by its best frame. Badges: duration, play icon, and the matching moment ("at 1:23") |
| V-12 | Grid thumbnail | The system thumbnail (`ContentResolver.loadThumbnail`), through a small Coil fetcher. No `coil-video`. Revisit after release |
| V-13 | Type filter | A third chip, **All / Photos / Videos**, applied before ranking like Date and Folders. Shown only while video indexing is on |
| V-14 | Player | Media3 ExoPlayer with `media3-ui`'s `PlayerView`, opened **paused** at the matching moment (`SeekParameters.CLOSEST_SYNC`). Normal sound when played. No zoom on videos |
| V-15 | Find similar | Uses the stored vector of the frame the Viewer opened at. Returns photos and videos |
| V-16 | Index key | Unchanged: videos share the photo index key. A token-budget change wipes and rebuilds photos and videos together |
| V-17 | Work units | Escalation (> 50 foreground, > 500 service), the charging gate (> 100), the background-wait merge and the ETA count **work units**: 1 per photo, `n` (V-1) per video. A frame dropped as a near-duplicate counts as done. Labels the user reads count items (photos, videos), never units |
| V-18 | Failures | Per video, in the existing `index_failure` table (MediaStore IDs are unique across images and videos): 3 attempts, then skipped |
| V-19 | Reconcile | `ReconcileIndex` (every resume) and `SearchableCount` see videos exactly as the run does: exposed = photos + (videos when `indexVideos` and `videoAccess()`). Without video access, video vectors are kept and never pruned |
| V-20 | Scores | `minScore` (0.60) and the divider apply to item scores (a video's best frame). The match-score overlay shows that score on video tiles |

---

## 3. UI (`spec.md` §4)

### 3.1 Onboarding (§4.2, `runtime-behaviour.md` §7.1)
New step `VIDEOS` after the model step: `PHOTOS, MODEL, VIDEOS, FOLDERS, NOTIFICATIONS, START`. It needs the permission (for the counts) but not the model; placing it after MODEL keeps the photo/model start unchanged.

> **Search your videos too?** You have *N* videos (*H* hours in total). Indexing them adds about *X–2X h* to the first index. You can change this later in Settings.
> [Include videos] [Photos only]

- *X* = estimated work units of all eligible videos × 0.9 s (the measured S22 GPU average, `spec.md` §6.5); the range follows the ETA rule (up to 2x).
- *N* = 0 → the step is skipped and video indexing stays off (it can be turned on later).
- The choice is stored in `AppSettings.indexVideos`. The excluded-folders step shows photo and video counts per folder (video counts only when the choice was Include).
- Step restore (`runtime-behaviour.md` §7.1): a persisted step at or below `MODEL` with a READY model now becomes `VIDEOS` (was `FOLDERS`). Inserting the step shifts the persisted ordinals; there are no public installs, so development phones reset onboarding once.
- The video step's choice is written when the user taps a button, so a process death on the step shows it again.

### 3.2 Home banner (§4.3)
- While a run is active, the banner shows its part: *"Indexing photos · 1,230 / 6,091"*, then *"Photos done · indexing videos · 40 / 512"*. The part comes from where the run is in its plan (`IndexProgress.kind`).
- Progress bar and ETA use work units (V-17). The loading phases (`LOADING_MODEL`, `PREPARING_GPU`) are unchanged.
- Charging wait: *"Waiting for charger · N photos"* becomes *"Waiting for charger · N photos and videos"* when the pending plan contains videos; N counts items. The gate itself compares work units.
- Expanded counts per kind: indexed, pending, skipped, excluded for photos and for videos (videos only while video indexing is on).

### 3.3 Results (§4.4)
- Video tiles: system thumbnail, a play icon, the duration (bottom right) and the matching moment (bottom left, "at 1:23"; omitted for a name match).
- Type chip **All / Photos / Videos** next to Date and Folders. Same reset rules as the other filters. Hidden while video indexing is off.
- Name matches include video file names; the query's trailing extension is stripped for video extensions too (`mp4`, `mov`, `3gp`, `mkv`, `webm`, `m4v`).
- Multi-select Share works across photos and videos (`ACTION_SEND_MULTIPLE` with `*/*` when mixed). Open with stays single-item.
- `minScore` and the divider use the video's best-frame score; the match-score overlay (`showMatchScores`) shows it too. Name matches show none, as today.
- Scroll-to-top, the no-match state and the limited-access footer are unchanged; their counts and wording cover videos (§3.7).

### 3.4 Viewer (§4.5)
- The pager holds photos and videos in result order.
- A video page shows the system thumbnail until it settles. Then a single shared `ExoPlayer` attaches to it, prepared and **paused** at the matching moment, with `PlayerView`'s standard controls (play/pause, time bar). A name match opens at 0:00.
- Leaving the page pauses and detaches the player. The app going to the background pauses it and releases it; returning re-prepares at the last position.
- No zoom on video pages. Swiping between pages works as for photos.
- Actions: Share (video MIME), Open with (`ACTION_VIEW`, usually starts at 0:00 in the other app), Find similar (from the opened frame, disabled when the video is not indexed), Info.
- Info for a video: date, size, resolution (rotation-corrected), duration, path, the opened moment, frames indexed, the backend of the opened frame, model, token budget, runtime in use.
- Missing files: same rules as photos (placeholder, skipped when swiping). A player error is logged like a Viewer error (exception class and media ID only).

### 3.5 Settings (§4.7)
- **Search videos** toggle.
  - On: stores the setting and requests `APP_OPEN` (which escalates to the GPU service above 500 work units). Shows the same estimate as onboarding first.
  - Off: confirmation *"Delete the video index? N videos. Turning videos back on indexes them again, about X–2X h."* Confirm → `SetVideoIndexing(false)` (§5.8).
- Storage used shows the video index separately.
- Excluded folders screen: each row shows "N photos · M videos" while video indexing is on.
- Advanced → Index status adds videos in library, videos indexed and frames stored.
- Advanced → Quality warning: the rebuild covers videos too; the time estimate includes them. **Clear index** clears videos as well (it is `ChangeModel`).

### 3.6 About (§4.8)
- Third-party licenses add Media3 (Apache 2.0).

### 3.7 Limited access (§4.3, §4.4, §4.7)
- The Android 14+ picker shares photos and videos together. With `indexVideos` on, the limited-access copy says "photos and videos" (intro card, Results footer, no-match variant, Settings row "N selected photos and videos"); with it off, today's wording stays. Counts come from `SearchableCount` (items).
- `photoAccessSurfaces` is unchanged; only its count input and string resources change.

---

## 4. Architecture (`spec.md` §5)

### 4.1 Modules
No new module. `:domain` gains the video types, the frame sampler, the dHash comparison and the video path of `RunIndexing`. `:data` gains the frame source and the video tables. `:app` gains the player and the thumbnail fetcher.

### 4.2 Vector store (§5.3)
- `video_item`: one row per indexed video. `video_frame`: one row per kept frame, keyed by `(media_id, frame_ms)`.
- The search cache holds photo rows and frame rows in one matrix, with a parent media ID and kind per row. ~3 KB per row in memory: 1,000 one-minute videos (~12k frames) add ~37 MB to the ~31 MB per 10k photos. Brute force stays fine below ~100k rows.
- Scoring collapses frames to their video: a video's score is its best frame's score, and that frame's time travels with the result.
- `resetFor` clears the video tables too.

### 4.3 Scoring (§5.4)
- The divider is computed on item scores (a video's best frame). Same config per index key.
- **Known risk:** a video gets up to 30 chances to score high, so videos may rank above equally relevant photos. E-3 measures this; the fix, if needed, is a per-kind adjustment in `ScoringConfig`, not a code-path change.

### 4.4 Search pipeline (§5.5)
- Step 3: filters gain the kind mask.
- Step 4: cosine over the masked rows, collapse frames to items (max), top 100 **items**.
- Step 5: name matches over photo and video names.
- "Find similar" takes a source item and, for a video, a frame time; it uses that frame's stored vector and excludes the whole source video.

---

## 5. Contracts (`code-contracts.md`)

Signatures are normative, as in phase 1.

### 5.1 Renames (§1.2, §1.5)
Mechanical renames, done in slice 10 before anything else:

| Phase 1 | Phase 2 |
|---|---|
| `Photo` | `MediaItem` |
| `PhotoCatalog` | `MediaCatalog` |
| `PhotoCatalog.allPhotos()` | `MediaCatalog.allMedia()` |
| `ScoredPhoto` | `ScoredItem` |
| `Folder.photoCount` | `Folder.photoCount` + `Folder.videoCount` |

`PhotoAccess` keeps its name; it now describes access to photos and videos together (they are one permission group in the system UI). `IndexedPhoto` keeps its name and stays photo-only.

### 5.2 Basic types (§1.1, §1.2)

```kotlin
enum class MediaKind { PHOTO, VIDEO }

data class MediaItem(
    val id: MediaId,                 // Files _ID; unique across images and videos
    val kind: MediaKind,
    val volume: String,
    val displayName: String,
    val bucketId: Long,
    val bucketName: String,
    val dateTakenMs: Long,
    val generationModified: Long,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,            // 0 for photos
)

data class Folder(val bucketId: Long, val name: String, val photoCount: Int, val videoCount: Int)
```

### 5.3 Catalog and frames (§1.5)

```kotlin
interface MediaCatalog {
    /**
     * Images and, when [includeVideos], videos, from one Files query. Throws CatalogUnavailableException
     * on missing permission or a failed query; never returns an empty list for a failure.
     */
    suspend fun allMedia(includeVideos: Boolean): List<MediaItem>
    suspend fun folders(includeVideos: Boolean): List<Folder>
    suspend fun readImage(id: MediaId): EncodedImage      // photos only; unchanged contract
    fun accessLevel(): PhotoAccess
    /**
     * True when READ_MEDIA_VIDEO or READ_MEDIA_VISUAL_USER_SELECTED is granted (under partial access the
     * selected videos are visible without READ_MEDIA_VIDEO). False otherwise; rare, since the system groups
     * videos with images.
     */
    fun videoAccess(): Boolean
    fun mountedVolumes(): Set<String>
    fun volumeVersions(): Map<String, String>
}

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
    val luma: ByteArray,             // 9 × 8 grayscale, row-major, for FrameHash
)
```

### 5.4 Pure functions (§1.8)

```kotlin
object FrameSampler {
    const val INTERVAL_MS = 5_000L
    const val MAX_FRAMES = 30
    /** n = clamp(ceil(durationMs / INTERVAL_MS), 1, MAX_FRAMES). 0 for durationMs <= 0. */
    fun frameCount(durationMs: Long): Int
    /** t_i = (i + 0.5) * durationMs / n, rounded down to whole ms; ascending; empty for durationMs <= 0. */
    fun times(durationMs: Long): List<Long>
}

object FrameHash {
    const val DEDUPE_MAX_DISTANCE = 6   // start value; set by D-20
    /**
     * dHash: bit (r, c) = luma[r][c] > luma[r][c + 1], for 8 rows x 8 columns of a 9-wide x 8-high input.
     * Bytes are read as unsigned (0..255). Throws on a size other than 72.
     */
    fun dHash(luma: ByteArray): Long
    fun distance(a: Long, b: Long): Int                  // popcount(a xor b)
    fun isNearDuplicate(a: Long, b: Long): Boolean = distance(a, b) <= DEDUPE_MAX_DISTANCE
}

object WorkUnits {
    /** 1 for a photo, FrameSampler.frameCount(durationMs) for a video (at least 1). */
    fun of(item: MediaItem): Int
}
```

`FileNameMatcher.IMAGE_EXTENSIONS` becomes `MEDIA_EXTENSIONS`, adding `mp4`, `mov`, `3gp`, `mkv`, `webm`, `m4v`.

`IndexDiff.plan` takes `List<MediaItem>` and the generations of photos and videos together (`VectorIndex.indexedGenerations()` covers both). Its rules are unchanged per item. New ordering rule: `toReindex` and `toIndex` each list photos newest first, then videos newest first.

### 5.5 Vector index (§1.5)

```kotlin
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
    // phase 1, unchanged signatures:
    suspend fun metadata(): IndexMetadata?
    suspend fun resetFor(new: IndexMetadata)              // now also clears video_item and video_frame
    suspend fun upsert(photos: List<IndexedPhoto>)
    suspend fun delete(ids: Collection<MediaId>)          // photos and videos (frames included)
    suspend fun indexedGenerations(): Map<MediaId, Long>  // photos and videos
    suspend fun indexedVolumes(): Map<MediaId, String>    // photos and videos
    suspend fun get(id: MediaId): IndexedPhoto?           // photos only
    suspend fun count(): Int                              // photos + videos (items, not frames)
    val changes: Flow<Unit>                               // also on video writes

    // phase 2:
    /** One transaction: replace all frames of the video, then write its video_item row. */
    suspend fun upsertVideo(video: IndexedVideo)
    suspend fun getVideo(id: MediaId): IndexedVideo?
    /** The stored frame closest to [timeMs] (ties: the earlier one), or null if the video is not indexed. */
    suspend fun frame(id: MediaId, timeMs: Long): IndexedFrame?
    suspend fun videoCount(): Int
    /** One transaction: empty video_item and video_frame, and remove index_failure rows of videos. */
    suspend fun deleteAllVideos()
}
```

`index_failure` rows of videos are told apart by the caller (the IDs come from `video_item` or the catalog); `FailureLog` itself is unchanged.

### 5.6 Search (§1.7)

```kotlin
data class SearchFilters(
    val dateRange: DateRange? = null,
    val bucketIds: Set<Long> = emptySet(),
    val kinds: Set<MediaKind> = emptySet(),   // empty = all
)

sealed interface SearchInput {
    data class Text(val query: String) : SearchInput
    /** [frameMs] null for a photo, or for a video opened from a name match (then the first stored frame is used). */
    data class Similar(val source: MediaId, val frameMs: Long? = null) : SearchInput
}

data class ScoredItem(
    val id: MediaId,
    val kind: MediaKind,
    val score: Float,
    val frameMs: Long?,              // best frame of a video; null for photos
)

data class NameMatch(val id: MediaId, val kind: MediaKind)

data class SearchResult(
    val nameMatches: List<NameMatch>,
    val semantic: List<ScoredItem>,
    val dividerIndex: Int?,
    val yearSuggestion: YearSuggestion?,
    val indexedFraction: Float,
)
```

`VectorSearch.topK` returns `List<ScoredItem>` (k items after collapsing frames) and `nameMatches` returns `List<NameMatch>`. Both honour `filters.kinds`.

`SearchPhotos` keeps its name and behaviour, with:
- `Similar`: for a photo, `vectorIndex.get(source)`; for a video, `vectorIndex.frame(source, frameMs ?: 0)`. Null → empty result. `exclude = {source}` (the whole video).
- `indexedFraction`: `count()` (items) over `lastEligibleCount` (items).

### 5.7 Indexing (§1.9)

```kotlin
class RunIndexing @Inject constructor(
    private val catalog: MediaCatalog,
    private val frames: VideoFrameSource,                 // new
    /* the phase-1 parameters, unchanged */
)

data class IndexProgress(
    val phase: IndexPhase,
    val done: Int,                   // work units
    val total: Int,                  // work units
    val skipped: Int,
    val backend: BackendKind?,
    val msPerPhoto: Float?,          // rolling median per embed (photo or frame)
    val eta: Eta,                    // from work units
    val pause: PauseReason?,
    val abort: AbortReason?,
    // phase 2:
    val kind: MediaKind?,            // part of the plan being worked on; null in DIFFING and when done
    val photosDone: Int, val photosTotal: Int,
    val videosDone: Int, val videosTotal: Int,
)
```

`pendingCount()` returns work units. `IndexStage` (patch 5.2) gains `EXTRACT` (open + frame extraction + hash, per frame).

**Video path of `run`**, per video in the plan:
1. `frames.open(id)`, then for each `t` in `FrameSampler.times(durationMs)`: `frameAt(t)` → `FrameHash.dHash` → drop if `isNearDuplicate` with the last kept frame → otherwise embed with `engine.use(INDEXER, backend)` and keep. A dropped frame counts as one done work unit.
2. When all times are processed: `upsertVideo` with the kept frames (never empty, since the first frame is always kept). This is the video's checkpoint.
3. Pending photos (a partial photo batch) are upserted before the first video starts, so the photo/video boundary is a checkpoint.
4. Cancellation and pause are checked **between frames**. A paused run keeps the frames of the current video in memory and continues. A cancelled run, or a worker-path run stopping for a pause, discards the current video's frames (at most 30 work units redone).
5. Failures, by step, first match wins:

   | Step | Exception | Result |
   |---|---|---|
   | any | `CancellationException` | rethrown, never recorded |
   | `open` | `ImageDecodeException` | `recordFailure(DECODE)` for the video |
   | `open` | `IOException` | `recordFailure(IO)` |
   | `frameAt` (first frame) | `ImageDecodeException` | `recordFailure(DECODE)`; the video is not indexed |
   | `frameAt` (later frame) | `ImageDecodeException` | that frame is skipped; the video is indexed with the frames it has. Logged as a count |
   | `frameAt` | `IOException` | `recordFailure(IO)` for the video; its frames are discarded |
   | `use` / `embedImage` | `EmbedderLoadException` | ABORTED(ENGINE_FAILED), as for photos |
   | `embedImage` | anything else | `recordFailure(EMBED)` for the video; its frames are discarded |
   | any | anything else | `recordFailure(UNKNOWN)` |

   A video with `durationMs <= 0` is recorded as DECODE without opening it.
6. The reader is closed when the video ends, fails or is cancelled.

### 5.7a `SearchableCount` and `ReconcileIndex` (§1.9)

Signatures unchanged except the catalog type (`MediaCatalog`) and `exposed: Collection<MediaItem>?`. Behaviour:
- Both read `allMedia(includeVideos = settings.indexVideos && catalog.videoAccess())`.
- `SearchableCount` = indexed items (photos + videos) ∩ eligible items.
- `ReconcileIndex`:
  - prunes indexed − exposed per item, with the unmounted-volume guard;
  - when `indexVideos` is on but `videoAccess()` is false, video rows are left out of the comparison (never pruned, never `indexingNeeded`);
  - when `indexVideos` is off, video rows should not exist; any left over (a crash inside `SetVideoIndexing`) are pruned;
  - `NONE` access purges photos and videos (`resetFor` already covers the video tables);
  - the rescan-like-exposure deferral (U-REC 6) counts items;
  - a new or edited video sets `indexingNeeded`.

### 5.7b Charging gate and waits (§1.5b, §1.8)
- `chargingDecision(pendingCount = …)`, `BackgroundWait.pendingCount` and `mergeBackgroundWait` use work units. `CHARGING_THRESHOLD` stays 100 (≈ 100 photos or ~8 one-minute videos).
- `IndexingCoordinatorState` gains `waitingItems: Int` and `waitingHasVideos: Boolean` for the label (§3.2); `waitingPending` stays the gate's work units.
- Worker continuation (8-minute budget): the checkpoint is a whole video, so a timeout mid-video discards at most 30 frames. A video costs at most ~3 min on background CPU (30 × ~6 s), so every execution completes at least one video and continuations always make progress.

### 5.8 Use case `SetVideoIndexing`

```kotlin
class SetVideoIndexing @Inject constructor(
    private val vectorIndex: VectorIndex,
    private val settings: SettingsRepository,
    private val indexing: IndexingControl,
) {
    suspend operator fun invoke(enabled: Boolean)
}
```

- `true`: `settings.update { it.copy(indexVideos = true) }`, then `indexing.request(APP_OPEN)`.
- `false`: inside `indexing.withIndexingStopped { vectorIndex.deleteAllVideos(); settings.update { it.copy(indexVideos = false) } }`. Removals bypass the diff and the large-drop guard (an explicit user action). `withIndexingStopped` also cancels any charging wait (in-app or the `index_when_charging` one-shot), as for `ChangeModel`.
- `true` goes through the normal start path, so the charging gate applies (a large video backlog unplugged waits for the charger).
- `indexVideos` changes only through this use case and onboarding.

### 5.9 Settings and DataStore (§1.6, §4)

`AppSettings.indexVideos: Boolean = false`. DataStore key `index_videos` (Boolean, default false).

### 5.10 Room schema (§3, still version 1)

**`video_item`**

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

**`video_frame`**

| Column | Type | Notes |
|---|---|---|
| `media_id` | INTEGER NOT NULL | part of the PK |
| `frame_ms` | INTEGER NOT NULL | requested time; part of the PK |
| `embedding` | BLOB NOT NULL | 768 × float16, as `photo_vector` |
| `backend` | TEXT NOT NULL | `GPU` / `CPU` |

Primary key `(media_id, frame_ms)`; its leading column serves deletes by video. No foreign key (deletes go through `VectorIndex`, in transactions).

---

## 6. Runtime behaviour (`runtime-behaviour.md`)

### 6.1 Who runs indexing (§1)
- No new trigger. The escalation rule counts work units: more than 500 → `IndexingService` on GPU; more than 50 → the worker goes foreground.
- `FIRST_INDEX` covers videos when `indexVideos` is on, so the completion notification comes when photos **and** videos are done.

### 6.2 State machine (§2)
Unchanged states. INDEXING works through the photo part, then the video part (V-6). A photo batch is the checkpoint for photos; a whole video is the checkpoint for videos.

### 6.3 MediaStore (§4)
- **Permissions (§4.1):** request `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` and, on 34+, `READ_MEDIA_VISUAL_USER_SELECTED` in one request, on every path that requests today (onboarding, NONE, "Add or change selected photos"). `PhotoAccess` is derived from the image permission as before. If `videoAccess()` is false while `indexVideos` is on, videos are not queried, their vectors are **kept** (like an unmounted volume), and the banner offers "Allow video access".
- **Query (§4.2):** `MediaStore.Files.getContentUri(VOLUME_EXTERNAL)`.
  - Selection: `(MEDIA_TYPE = IMAGE AND MIME_TYPE IN (<image list>)) OR (MEDIA_TYPE = VIDEO AND MIME_TYPE LIKE 'video/%')`, the video half only when videos are included.
  - Projection: the phase-1 columns plus `MEDIA_TYPE` and `DURATION`.
  - Default matching (no pending or trashed items).
  - **To verify (D-21):** the Files query returns the selected items under partial access on Android 14+ and 16. Fallback if it does not: two queries (Images, Video) merged behind the same `allMedia` contract, with the shared volume versions. The contract does not change either way.
- **Change detection (§4.3):** unchanged. Generations are per volume across the Files table, so photos and videos share the same rules.
- **Guards (§4.4):** they work over items (photos + videos). Empty with FULL access = no images **and** no videos. The large-drop check counts items. Turning videos off never goes through the guard (§5.8).
- **Included video MIME types:** every `video/*` that MediaStore returns. A file the retriever cannot decode is a DECODE failure, not an exclusion.

### 6.4 Manifest (§6)
- Permission `READ_MEDIA_VIDEO`.
- `<queries>`: add `ACTION_VIEW` and `ACTION_SEND` for `video/*`.
- The `IndexingService` special-use subtype text: "photo and video indexing".
- R8: Media3 ships its own consumer rules; the release check (D-14) covers playback.

---

## 7. Diagnostics and privacy (`spec.md` §7)
- The per-minute line adds frames embedded, frames dropped as near-duplicates, and the `EXTRACT` stage median.
- Allowed: media IDs, frame times, counts and exception class names. Never logged: names, paths, queries, MediaStore URIs, and `MediaMetadataRetriever` or ExoPlayer error messages (they can contain paths).
- ExoPlayer runs without its event logger in every variant.

---

## 8. Toolchain (`toolchain-versions.md`)

| Library | Version | Artifacts |
|---|---|---|
| Media3 | **1.11.1** (stable, 2026-10-26) | `androidx.media3:media3-exoplayer`, `androidx.media3:media3-ui` |

Catalog entries:
```toml
media3 = "1.11.1"
androidx-media3-exoplayer = { module = "androidx.media3:media3-exoplayer", version.ref = "media3" }
androidx-media3-ui = { module = "androidx.media3:media3-ui", version.ref = "media3" }
```
Re-check the version at slice 13 setup (latest stable only). `media3-inspector-frame` (`FrameExtractor`) was considered for extraction and not taken: the platform retriever needs no dependency, and `:data` must not depend on Media3.

`spec.md` §8.1 library list gains Media3 (`:app` only).

---

## 9. Rules that must hold (additions to `spec.md` §10)

17. A video is indexed only when all its kept frames and its `video_item` row are written in one transaction.
18. Turning video indexing off deletes the video index through `SetVideoIndexing`, with indexing stopped, never through the diff.
19. Videos never use a separate trigger or run: one plan, photos before videos.
20. Missing video permission never removes video vectors.
21. Frames are extracted only by the indexing run and the dev tools, and only vectors are stored, never frame images; the grid uses system thumbnails.

---

## 10. Tests (`test-plan.md`)

### Unit
**U-SAMPLE: `FrameSampler`** (slice 10)
1. Duration 0 or negative → 0 frames, no times.
2. 3 s → 1 frame at 1,500 ms. 7 s → 2 frames at 1,750 and 5,250 ms.
3. 60 s → 12 frames, 5,000 ms apart, first at 2,500 ms.
4. 150 s → 30 frames; 151 s → 30 frames; 2 h → 30 frames spread evenly, last one before the end.
5. Times are ascending and all `< durationMs`.

**U-HASH: `FrameHash`** (slice 10)
1. A flat image hashes to 0; a left-to-right brightness ramp (darker on the right) hashes to all ones.
2. `distance` of a hash with itself is 0; with its bitwise inverse 64. Luma values above 127 compare as unsigned (200 > 100).
3. Two frames that differ by small noise (±3 grey levels) are near duplicates; two different scenes are not.
4. A wrong input size throws.

**U-NAME 9–10** (slice 12)
9. `tokenizeQuery("VID_20240101_120000.mp4")` = [vid, 20240101, 120000].
10. `tokenizeQuery("beach mp4")` keeps `mp4`.

**U-DIFF 9–11** (slice 11)
9. Videos and photos in one catalog: `toIndex` lists all photos newest first, then all videos newest first, whatever the dates.
10. A video with a higher generation → `toReindex`, after the photo reindexes.
11. Excluded folders exclude their videos too.

**U-GUARD 11–13** (slice 11)
11. Catalog with no images and no videos under FULL access → `ABORTED(EMPTY_GALLERY)`; with videos only → no abort.
12. The large-drop check counts photos and videos together.
13. `videoAccess()` false with `indexVideos` on → no video removals, no video embeds, photos indexed normally.

**U-RUN 15–24** (slice 11)
15. A video's frames and its row are written in one `upsertVideo`, after its last frame.
16. A frame within `DEDUPE_MAX_DISTANCE` of the last kept frame is not embedded and counts as done.
17. The first frame is always kept, even when every frame is identical.
18. A partial photo batch is upserted before the first video starts.
19. Cancellation in the middle of a video: no `upsertVideo` for it; earlier videos stay.
20. A pause in the middle of a video: no embeds while paused; after resuming the video completes with all its frames in one `upsertVideo`.
21. Failure classification per §5.7, including: a later frame failing to decode leaves the video indexed without that frame; the first frame failing records DECODE.
22. `durationMs <= 0` → DECODE recorded, `open` never called.
23. Progress: `done`/`total` in work units; `kind` switches from PHOTO to VIDEO at the boundary; per-kind counts add up.
24. The reader is closed on success, failure and cancellation.

**U-COORD 20** (slice 11): `pendingCount()` in work units: 400 photos + 20 one-minute videos (240 units) → escalates to the service; 400 photos alone does not.

**U-WORK 6–7** (charging policy, slice 11)
6. 90 photos + one 60 s video (12 units) = 102 units → waits; 90 photos alone → runs.
7. Background-wait merge compares work units; the waiting label carries items (`waitingItems`, `waitingHasVideos`).

**U-REC 7–10** (slice 11)
7. With `indexVideos` on and video access, a video removed from MediaStore is pruned and a new one sets `indexingNeeded`.
8. With `indexVideos` on and `videoAccess()` false, no video row is pruned and none requests a run.
9. With `indexVideos` off, leftover video rows are pruned.
10. `NONE` access purges photos and videos.

**U-SEARCH 15** (searchable count, slice 11): photos + videos indexed ∩ eligible; a video in an excluded folder is not counted.

**U-DAO 9–13** (slice 11)
9. `upsertVideo` then `getVideo`: all fields and frames equal.
10. `upsertVideo` for an existing video replaces its frames (no leftovers when the new set is smaller).
11. `delete` removes photos and videos with their frames; `indexedGenerations` and `indexedVolumes` include both kinds.
12. `resetFor` and `deleteAllVideos` empty the video tables; `deleteAllVideos` leaves photos and their failure rows.
13. `frame(id, t)`: exact match, nearest, tie → earlier, unknown video → null.

**U-CACHE 5–8** (slice 12)
5. A video's score is its best frame's score, and `frameMs` is that frame's time.
6. `k` counts items: 100 results even when one video has 30 high-scoring frames; a video appears once.
7. `kinds = {PHOTO}` never returns a video, even its best frame; `{VIDEO}` never a photo; empty = both.
8. `exclude` of a video removes all its frames.

**U-SEARCH 11–14 and U-FLOOR 4** (slice 12)
11. `Similar(video, frameMs)` uses that frame's stored vector, makes no embedder call, and excludes the whole video.
12. `Similar(video, null)` uses the first stored frame.
13. Name matches include videos and honour `kinds`.
14. `indexedFraction` counts items.

U-FLOOR 4. A video whose best frame scores 0.61 and other frames 0.55 is kept; one whose best frame is 0.59 is hidden.

**U-ONB 7–9** (slice 13)
7. Step order `PHOTOS, MODEL, VIDEOS, FOLDERS, NOTIFICATIONS, START`; a persisted step at or below MODEL with a READY model restores to VIDEOS.
8. Zero videos in the catalog → VIDEOS is skipped forwards and backwards; `indexVideos` stays false.
9. The choice is persisted on tap; a process death before the tap restores to VIDEOS.

**U-VSET: `SetVideoIndexing`** (slice 13)
1. Off: `deleteAllVideos` and the settings write happen inside `withIndexingStopped`; no trigger requested.
2. On: settings written, then `APP_OPEN` requested.
3. Off while a run is active: the run stops first; no video upsert happens after `deleteAllVideos`.

**U-VIEW 10–12** (slice 13)
10. The snapshot carries kind and frame time per item; a duplicate ID still appears once.
11. Time formatting: 0 → "0:00", 83,000 → "1:23", 3,723,000 → "1:02:03".
12. `viewerErrorLine` for a player error with a path in its message contains neither the path nor the message.

### Device checks (human, S22)

| ID | Slice | Check | Pass |
|---|---|---|---|
| D-20 | 10 | **Frame extraction** (dev tools): 20 videos covering portrait and landscape phone recordings, a 4K HDR (10-bit) clip, a slow-motion clip, a screen recording, a downloaded `webm`/`mkv`, a 1-hour video. Dump the extracted frames and timings | Frames upright and not washed out; per-frame extract time recorded (median, p95, screen on and off); keyframe spacing noted; `DEDUPE_MAX_DISTANCE` chosen from the static and moving clips (record the drop rate). No pass/fail for times, only numbers |
| D-21 | 10 | **Files query and permission**: full access, then Android 14+ partial access with 3 photos and 2 videos selected (via **Add or change selected photos**) | The system dialog says "photos and videos"; catalog counts match the gallery app; under partial access exactly the 5 selected items and `videoAccess()` true. If not, switch to the two-query fallback (§6.3) and re-run |
| D-22 | 11 | **First index with videos** (benchmark build, GPU, screen off): a gallery with videos; then kill the app mid-video (`am kill`) and reopen | Photos finish first, then videos; banner shows both parts; the ETA range holds; after the kill the run resumes with at most the current video redone; the completion notification comes at the end of the video part. Export the log and search it for paths and names: none. Then, unplugged with the charging setting on, add 90 photos and two 1-minute videos: the banner waits ("N photos and videos"); resume the app several times: no video vector is pruned |
| D-23 | 12 | **Video search**: specific, typical and generic queries that should hit a moment inside a video; type chip; find similar from a video; name match on `VID_…` | Results and badges look right; the moment shown is within ~1–2 s of the visible content; videos do not crowd out equally relevant photos (else see E-3); with **Show match scores** on, video tiles show their best-frame score |
| D-24 | 13 | **Player**: open video results (portrait, landscape, HDR, long), play, swipe away and back, background and return, rotate, delete the video in the gallery app while open, Share/Open with/Find similar/Info | Opens paused on the matching frame; plays with sound; one player at a time; no crash; missing video shows the placeholder; log has no paths |
| D-25 | 13 | **Onboarding and toggle**: fresh install with videos; choose Include; swipe the app away on the video step and reopen; later turn off (confirm), then on again; repeat with limited access | The estimate shows real counts; the app reopens on the video step; off deletes the video index (storage drops) and hides the type chip; on reindexes videos (charging gate and > 500 escalation as for photos); limited-access copy says "photos and videos" |

**E-3: video quality** (before release, with E-2). 20 videos with labelled moments, mixed with the 200-photo set. Report recall@10 and MRR for video queries, and how often a video outranks a labelled-relevant photo for photo queries. Decides whether `ScoringConfig` needs a per-kind adjustment (§4.3).

D-11 (fresh install), D-14 (release build), D-15 (limited access) and D-18 (charging policy) are re-run after slice 13 with videos on.

---

## 11. Open items
1. `DEDUPE_MAX_DISTANCE` (D-20).
2. Frame orientation and HDR tone-mapping from `MediaMetadataRetriever` on the S22 (D-20). If frames come out sideways, rotate using `METADATA_KEY_VIDEO_ROTATION` in `:data`; if HDR is washed out, record it as a known limitation.
3. Files query under partial access (D-21).
4. Video score inflation from max-over-frames (E-3).
5. Per-frame cost: the estimate assumes extraction adds little to the ~0.9 s embed. D-20 measures it; if extraction is slow with the screen off, the onboarding estimate gets a per-video term.

---

## 12. Decision log (additions to `spec.md` Appendix B)

| Topic | Considered | Decided | Why |
|---|---|---|---|
| Phase 2 timing | After v1 | Before v1, after slice 9 | Ship photos and videos together; no migration for public users |
| Schema change | v1 → v2 migration | Edit version 1 in place | No public database exists yet |
| Video run | Separate chained run with a VIDEO trigger | One plan: photos, then videos | Same user-visible order with no new trigger, chaining or resume rules (complexity review) |
| Turning videos off | Ask: delete or keep hidden | Always delete, after a confirmation | No hidden state or stale vectors; avoids the large-drop guard (complexity review) |
| Video permission | Requested only if the user opts in | Always requested with images | One dialog on Android 13+, one `PhotoAccess` value (complexity review) |
| Onboarding video step | Before the permission | After the permission | Shows real counts once the permission no longer depends on the choice |
| Grid thumbnail | Matching frame via `coil-video` | System thumbnail | No new library, no per-tile decode; revisit after release |
| Timeline markers | Above-divider frames on the seek bar | Best moment only | Optional; revisit after release (complexity review) |
| Catalog | Two queries (Images, Video) | One Files query | One list for the diff, guards and volume versions; fallback kept if D-21 fails |
| Near-duplicates | Embedding cosine after embedding | dHash before embedding | Saves the expensive step |
| Timestamp | Exact frame | Nearest keyframe | Exact decoding can cost as much as the embed |
| Sampling | 2 s / cap 60; 10 s / cap 20; hard stop | 5 s, cap 30, interval stretches | Bounded cost, long videos covered end to end |
| Grouping | One tile per moment | One tile per video, best frame | A video cannot fill the grid |
| Frame extraction | Media3 `FrameExtractor` | `MediaMetadataRetriever` | No dependency in `:data`; Media3 stays in `:app` |
| Gate units | Charging gate and escalation count items | Count work units; labels count items | A 2 h video costs 30 embeds, a photo one; the gate is about time |
| Onboarding position | Before or after the folders step | `VIDEOS` between MODEL and FOLDERS | The folder counts depend on the choice; MODEL stays the second step |
