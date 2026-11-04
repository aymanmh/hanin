# Slice 11: Video storage and indexing

**Prerequisites:** slice 10, with D-20 and D-21 recorded. **Next:** slice 12.

> **Rev. 1 (2026-11-04):** planned from the phase-2 design; the normative text is in the rev. 4.0 documents.
>
> **Status (2026-11-04):** built; patch 11.1 applied (`index_failure.kind`, `framesFailed`, contract docs). `check` passes; D-22 and the D-7, D-8b, D-8c and D-18 re-runs passed. D-22 average frame drop rate 31%. **Slice 11 closed.**

## Read first
- `AGENTS.md` (privacy in logs; deterministic coroutine tests)
- `spec.md` §4.3 (banner), §4.7 (Index status), §5.3, §6.2–§6.8, §7, §10 rules 17–21
- `code-contracts.md` §1.5 (`VectorIndex` video methods), §1.6 (`indexVideos`), §1.8 (`IndexDiff`, `WorkUnits`), §1.9 `RunIndexing` (video path), §3.3a–§3.3b, §4 (`index_videos`), §5 (Waiting UI)
- `runtime-behaviour.md` §1–§4 (triggers, charging gate and continuation, state machine, pause rules, guards), §7.2 (reconcile)
- `code-contracts.md` §1.5b (wait ports), §1.8 `chargingDecision`, §1.9 `SearchableCount`, `ReconcileIndex`
- `code-contracts.md` §1.9 `RunIndexing` (the phase-1 order of checks, which stays)
- `slices/05-2-diagnostics-patch.md` (per-stage timing)

## Goal
With `indexVideos` on, every run indexes photos and then videos in the same plan, checkpointing each video as a whole, with the phase-1 guarantees intact: no accidental wipes, pause and resume, restart after process death, at most one batch or one video redone.

## Decisions (settled; do not re-open)

| Question | Decision |
|---|---|
| Run shape | One plan: photo reindexes, new photos, video reindexes, new videos, each newest first. No new trigger |
| Video checkpoint | `upsertVideo` after the video's last frame, in one transaction |
| Boundary | A partial photo batch is upserted before the first video |
| Pause in a video | In place: frames kept in memory. Worker-path stop or cancellation: the current video's frames are discarded |
| Work units | 1 per photo, `FrameSampler.frameCount` per video; drives `pendingCount`, escalation, progress and ETA |
| Dedupe | `FrameHash.isNearDuplicate` against the last kept frame, before embedding, with the value chosen in D-20 |
| Charging gate | Compares work units; the label counts items |
| Reconcile | Sees videos as the run does; without video access it never prunes or requests for videos |
| Missing video permission | No video embeds, no video removals; photos unaffected |
| Schema | Room version 1, edited in place; `exportSchema` updated. Development phones clear data |

## Build

### `:domain`
- `IndexedFrame`, `IndexedVideo`; the `VectorIndex` additions of `code-contracts.md` §1.5.
- `AppSettings.indexVideos` (default false).
- `IndexDiff.plan` over `List<MediaItem>` with the ordering rule of `code-contracts.md` §1.8. Generations, skipped items and `rebuiltVolumes` work per item as before.
- `IndexProgress` additions (`code-contracts.md` §1.9). `IndexStage.EXTRACT`.
- `RunIndexing`:
  - `frames: VideoFrameSource` constructor parameter.
  - `catalog.allMedia(includeVideos = settings.indexVideos && catalog.videoAccess())`.
  - When `indexVideos` is on but `videoAccess()` is false: indexed videos are treated like vectors on an unmounted volume (never removed) and nothing is embedded for videos.
  - Empty-gallery and large-drop guards over items (`runtime-behaviour.md` §4.4).
  - `pendingCount()` in work units.
  - The video path of `code-contracts.md` §1.9 `RunIndexing`, with its failure table.
  - ETA samples in work units; a dropped frame counts as done.
  - `msPerPhoto` becomes the rolling median per embed (photo or frame); the field keeps its name.
- `SearchableCount` and `ReconcileIndex` per `code-contracts.md` §1.9 and `runtime-behaviour.md` §4.4 point 5.
- `chargingDecision`, `BackgroundWait` and `mergeBackgroundWait` are fed work units (no signature change).

### `:data`
- Room: `video_item`, `video_frame` (`code-contracts.md` §3.3a–§3.3b). DAOs. `VectorIndexImpl` additions:
  - `upsertVideo`: in one transaction, delete the video's frames, insert the new ones, upsert the `video_item` row, clear its failure row.
  - `delete`, `indexedGenerations`, `indexedVolumes`, `count`: both kinds.
  - `resetFor`, `deleteAllVideos`: as in `code-contracts.md` §1.5.
  - `changes` fires on video writes.
- Settings: `index_videos` key.
- `SearchCache`: no change yet (it reads photos only until slice 12). Video writes still mark it stale; that is harmless.
- `IndexingCoordinator`: escalation, foreground and charging decisions read `pendingCount()` (now work units) as before. `IndexingCoordinatorState` gains `waitingItems` and `waitingHasVideos` (`code-contracts.md` §5, Waiting UI). Worker continuation needs no change: the checkpoint is the last complete batch or video.
- Diagnostics: frames embedded, frames dropped, `EXTRACT` median in the per-minute line.

### `:app`
- Banner: the photo/video parts and per-kind counts (`spec.md` §4.3), from `IndexProgress.kind` and the per-kind counters; the waiting label from `waitingItems`/`waitingHasVideos`.
- Settings → Advanced → Index status: videos in library, videos indexed, frames stored.
- Dev tools: an "Index videos" switch that writes `indexVideos` and requests an `APP_OPEN` update when enabled (replaced by `SetVideoIndexing` in slice 13), and "Clear index" that also clears videos.
- `IndexingService` special-use subtype text updated.

## Not in this slice
- Search over videos, the type chip, video tiles (slice 12).
- The player, onboarding, the Settings toggle, `SetVideoIndexing` (slice 13).

## Tests
U-DIFF 9–11, U-GUARD 11–13, U-RUN 15–24, U-COORD 20, U-DAO 9–13, U-WORK 6–7, U-REC 7–10, U-SEARCH 15. Fakes: `FakeVideoFrameSource` (scripted frames per ID, with configurable luma, failures and delays), and `FakeVectorIndex` gains the video methods. All phase-1 tests pass unchanged except for the renames and the `IndexProgress` constructor.

## Done when
- [x] `./gradlew check` passes.
- [x] D-22 passed (first index with videos, kill mid-video, log check, charging wait, resume without pruning). **Passed 2026-11-04.**
- [x] D-7, D-8b, D-8c and D-18 re-run with videos in the plan; pass as before, with "at most one batch or one video redone". **All passed 2026-11-04.**
- [x] The report lists every deviation from this slice and the drop rate seen in D-22. **D-22 average drop rate: 31%.**
