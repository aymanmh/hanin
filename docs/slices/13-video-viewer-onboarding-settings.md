# Slice 13: Video player, onboarding and settings

**Prerequisites:** slice 12, D-23 passed. **Next:** E-2/E-3, then the first release.

> **Rev. 1 (2026-11-04):** planned from the phase-2 design; the normative text is in the rev. 4.0 documents. **Spec change:** this slice adds Media3 (`media3-exoplayer`, `media3-ui`) to the catalog; re-check the latest stable version at setup.
>
> **Rev. 2 (2026-11-04, after slice 12 closed):** replaces slice 12.1's interim video routing (external open, photo-only snapshot); Find similar is disabled for a video without a matching moment (a name match), in the grid and the Viewer; the D-3 re-run carried from slice 12 is in Done when.
>
> **Rev. 3 (2026-11-04, slice implemented):** Media3 **1.11.1** re-checked as the latest stable and added to `:app` (no compileSdk, AGP or Kotlin change). Video taps open the Viewer; `ResultsSnapshotHolder` stores `List<ViewerItem>` and the pager keys are `"media-${id.value}"`. One shared `ExoPlayer` opens paused at `frameMs` with `CLOSEST_SYNC`, follows the decisions table, has no event logger and reports through `viewerErrorLine(PLAYER, …)` only. Find similar is disabled for a video without a frame time in the grid and the Viewer. Onboarding has the `VIDEOS` step (skipped when the catalog has none); Settings has the **Search videos** toggle through `SetVideoIndexing`, the video index in Storage used, video counts in excluded-folder rows, the "photos and videos" limited-access copy and the video-aware Quality warning; the slice-11 dev-tools switch is gone; About lists Media3. The estimate helper lives in `:domain` next to `EtaEstimator` (deviation from the `:data` line below; see the report). Tests: U-VSET 1–3, U-VIEW 10/12/13, U-SEARCH 16/18/19, U-ONB 7–9, U-ETA 8. `check`, `:app:compileBenchmarkKotlin` and `:app:compileReleaseKotlin` pass. Device checks remain for the human.
>
> **Rev. 4 (2026-11-05, slice closed):** device set D-3 (re-run), D-10, D-11, D-14, D-15, D-18, D-24 and D-25 passed on 2026-11-05; D-25 confirmed the 0.9 s/work-unit estimate, so open item 14 is closed with no per-video term. Patches 13.1–13.3 fix the reported bugs and the ordinal persistence; see "Patches 13.1–13.3". Tests added: U-ONB 10, U-VIEW 14–16, U-VSET 4, U-DUR 1–5; device checks D-26 and D-27 added. **Status: Closed.**
>
> **Rev. 6 (2026-11-06, reopened then closed for 13.6):** the device re-check of 13.4–13.5 passed D-28–D-33 except the split-screen stale-pending case. **Status: Reopened for 13.6**, then **Closed** after the patch. Background: a photo deleted while the app stayed in the foreground (split screen) left pending at 1 until a search/background cycle. Patch 13.6 adds a process-STARTED, debounced MediaStore observer that runs reconcile (never an indexing run), and routes every missing-item prune through one helper that writes the eligible scope with the delete. The B question (what clears a video failure row) is answered in the spec and the report; the current `GENERATION_MODIFIED`-only rule is unchanged because it is not broken. See "Patches 13.6".
>
> **Rev. 5 (2026-11-05, reopened then closed):** the device re-check of 13.1–13.3 found new bugs. **Status: Reopened for 13.4–13.5**, then **Closed** after both patches. Patch 13.4 fixes the stuck pending after a deletion/revocation, the photo-only completion copy, corrupt-video handling (indexing, Viewer placeholder, Skipped screen) and the notification ETA seconds. Patch 13.5 fixes the missing model-import loading state and the paused/running split between the app and the notification. See "Patches 13.4–13.6".

## Read first
- `AGENTS.md` (privacy in logs, Bundle-storable keys, strings in resources)
- `spec.md` §4.1 (limited access), §4.2 (onboarding), §4.5 (Viewer), §4.7 (Settings), §4.8, §7
- `code-contracts.md` §1.9 `SetVideoIndexing`
- `toolchain-versions.md` (Media3)
- `runtime-behaviour.md` §7.1 (onboarding steps and restore)
- `slices/07-viewer.md` (pager, snapshot, missing files, error logging)
- `slices/12-video-search.md` (closing notes; the slice 12.1 routing this slice replaces)
- `slices/08-onboarding-model.md`, `slices/09-settings-release.md`

## Goal
A video result opens in an in-app player paused at the matching moment; onboarding and Settings let the user include or drop videos, with honest time estimates.

## Decisions (settled; do not re-open)

| Question | Decision |
|---|---|
| Player | One shared `ExoPlayer` in the Viewer, attached to the settled page only; `PlayerView` (`media3-ui`) through `AndroidView` with its standard controls |
| Opening | Prepared and **paused** at `frameMs` (0 for a name match), `SeekParameters.CLOSEST_SYNC`; `playWhenReady = false` |
| Audio | Normal sound when played; `setAudioAttributes(…, handleAudioFocus = true)` |
| Lifecycle | Page change: pause, detach. `ON_STOP`: pause, remember the position, release. `ON_START`: re-prepare at that position, paused |
| Snapshot | `ViewerItem(id, kind, frameMs)` per entry; pager keys `"media-${id.value}"` |
| Onboarding step | `VIDEOS` between `MODEL` and `FOLDERS`, with real counts and the estimate; skipped when there are no videos; restore clamps to it |
| Turning off | Confirmation, then `SetVideoIndexing(false)` |
| Video tile tap | Opens the Viewer like a photo tile; slice 12.1's `OpenExternally` route and the photo-only snapshot are removed. Open with stays as an explicit action |
| Find similar without a moment | Disabled for a video with no `frameMs` (a name match), in the grid menu and the Viewer, same treatment as a not-yet-indexed item. `Similar(video, null)` stays defined in `:domain` (first stored frame) but the UI never sends it |

## Build

### `:domain`
- `SetVideoIndexing` (`code-contracts.md` §1.9).

### `:data`
- `MediaDetailsSource` moves to the Files URI so it covers videos; `MediaDetails` gains `kind` and `durationMs`. `existing` works for both kinds.
- Estimate helper for onboarding and Settings: eligible videos' work units × 0.9 s, as a range up to 2x (pure function, tested with the ETA helpers).

### `:app`
- **Catalog:** add Media3 (`toolchain-versions.md`). `:app` only.
- **Search screen:**
  - A video tile tap emits `NavigateToViewer` like a photo; remove the slice 12.1 `OpenExternally` tap route (the shared `openMediaExternally` stays for the Open with actions). The snapshot is built from all result items as `ViewerItem`s (name matches with `frameMs = null`), replacing `viewerIds()`.
  - The tile menu's Find similar is disabled for a video name match (no `frameMs`).
- **Viewer:**
  - `ResultsSnapshotHolder` stores `List<ViewerItem>`; the nav key keeps `startId`. After process death the single item's kind comes from `MediaDetailsSource.details`.
  - Video pages: thumbnail until settled; then the shared player per the decisions above. No zoom.
  - Info sheet for videos (`spec.md` §4.5), with "Opened at 1:23" and "Frames indexed".
  - Find similar on a video uses the opened frame (`frameMs`); disabled when the item has no `frameMs` (opened from a name match).
  - Share and Open with use the video's MIME type.
  - Player errors: the placeholder page and one `viewerErrorLine` (class name and media ID only). ExoPlayer's `EventLogger` is never added.
- **Onboarding:** `OnboardingStep.VIDEOS` and the screen of `spec.md` §4.2; the restore rule and the persisted step per `runtime-behaviour.md` §7.1; the excluded-folders step shows photo and video counts.
- **Settings:** "Search videos" toggle with the estimate (on) or the confirmation (off), through `SetVideoIndexing`. Storage used shows the video index. The Quality warning mentions videos. Excluded folders rows show "N photos · M videos". Limited-access strings per `spec.md` §4.1. The dev-tools switch from slice 11 is removed.
- **About:** Media3 in third-party licenses.

## Patches 13.1–13.3

### 13.1 — Ordinal fix and follow-ups
- **Onboarding persistence.** The furthest step is persisted as an explicit stable key (`photos`, `model`, `videos`, `folders`, `notifications`, `start`) under `onboarding_step_key`, never as an ordinal and never `Enum.name`. `SavedStateHandle` uses the same keys. A legacy Int ordinal (old `onboarding_step` key or saved state) or an unknown key is discarded and restarts the flow at `PHOTOS`; there are no public installs, so no value is migrated. The rest of the persisted settings were audited: `backendMode`, `lastAccessLevel` and `bulkIndexTrigger` store enum **names** (not ordinals), and the in-memory search cache's `MediaKind.ordinal` is not persisted. `onboardingStep` was the only ordinal-encoded persisted setting.
- **Viewer Info.** A video opened without a frame (a name match) shows "Frames indexed" only; "Opened at" and the backend row are hidden. With a frame, both remain. U-VIEW 14.
- **spec.md §4.7** storage text now matches the implementation: model MB, index-database MB, then "Video index: N videos · M frames"; no separate video MB figure.
- **D-26** added: force a player error and confirm one `viewerErrorLine(PLAYER, …)` with no path, URI or message.
- **Open item 14 closed.** D-25 confirmed the 0.9 s/work-unit estimate; no per-video extraction term.

### 13.2 — Bug fixes
- **B1** kind-aware placeholder: a video page says "This video is no longer available". U-VIEW 15.
- **B2** pending after turning videos off. Root cause: the stored eligible count mixed photos and videos, the off path deletes the video rows and requests no trigger, and nothing recomputed the count, so `eligible - indexed` kept the video count. Eligible counts are now stored per kind (`last_eligible_photos` / `last_eligible_videos`); pending and `indexedFraction` use `EligibleCounts.total(indexVideos)`, and the settings observer recomputes the banner immediately. U-VSET 4.
- **B3** "Checking the media library…" when video indexing is on.
- **B4** find similar for a name-match video: enabled using its earliest indexed frame when it has frames, disabled only with none; the frame is resolved before `Similar` is built, so `Similar(video, null)` is never sent. Decision-log entry supersedes the slice-13 rule. U-SEARCH 19 and U-VIEW 13 updated.
- **B5** hint is "Describe a photo or video…" when video indexing is on; the typo does not exist in the tree (the old strings used "min"/"h").
- **B6** Settings section renamed **Media access** (static). Enabling videos now requests `READ_MEDIA_VIDEO` (with `READ_MEDIA_VISUAL_USER_SELECTED` on API 34+) when access is missing; `videoAccess()` already accepted the selection grant.
- **B8** one shared duration/range formatter: equal formatted bounds collapse to one value, both-under-a-minute shows "less than a minute", ranges use one plural unit and an en dash ("5–10 minutes"), and every unit uses plurals. Onboarding and both Settings dialogs route through it. U-DUR 1–5.
- Photo-only copy audit: home hint, banner checking, search-results empty, banner abort strings, the skipped link and the retry/toast copy, the Index status access label, the indexing notification/worker copy and the permission-abort text now use media/item wording or an `indexVideos` variant. The **Skipped photos** screen and its empty/unavailable copy stay photo-specific because that screen still lists photos only (reported as a finding, not fixed here).

### 13.3 — Viewer first frame
- **B7** the thumbnail stays over the PlayerView until `Player.Listener.onRenderedFirstFrame` for the current preparation (including the `ON_START` re-prepare); an indeterminate spinner joins it after ~500 ms; a page change or release resets the state. U-VIEW 16; D-27.

## Patches 13.4–13.6

### 13.4 — Video follow-ups
- **A — stuck pending after a deletion or revocation.** Root cause: the banner's inactive pending is `eligible − indexed − skipped`, but `eligible` is the snapshot written by the last diff (`last_eligible_photos` / `last_eligible_videos`, slice 3 contract, first written by slice 4, consumed by the slice-6 banner). A deletion lowers the real eligible set and the searchable row count while the snapshot stays at the old value, and nothing triggers a run for a deletion, so `pending` stays 1. Reconcile pruned the orphan row but never refreshed the snapshot. Fix: `ReconcileIndex` now records the same eligible scope a run would (photos, videos, excluded, access) after every successful catalog read, including `NoChange` and `PruneDeferred`; a `NONE` access records 0. It still prunes rows/frames for removed items, so search cannot return them. U-REC 13–16; D-28 (and D-12, which should have caught the revocation case, is extended).
- **B — completion copy.** The completion notification now uses the `indexing_done_text_videos` / `indexing_done_up_to_date_videos` plurals when `indexVideos` is on. The rest of the notification copy was re-audited: title "Indexing media", progress "%d of %d items", diffing "Checking the media library", paused "Paused: reason", aborted "Indexing stopped", failures "Media access is off"/"The model is missing…" and the worker "Preparing to index new media" were already media/item wording. U-NOTIF 3; D-29.
- **C — corrupt video.** Indexing already never writes a `video_item` with zero frames; it wrote a failure row with attempts = 1, so `skipped()` stayed empty and the run reported nothing. A zero-frame video (no decodable frame, a missing video track or a duration ≤ 0) now calls `FailureLog.recordSkipped`: one failure row at the skip threshold, counted as skipped on the first run, no video row. A partially decodable video still keeps the frames it got. The Viewer separates missing (not in MediaStore/no access) from unplayable (player error on an existing item): "This video can't be played" keeps Info and Open with, and D-26's one `viewerErrorLine(PLAYER, …)` rule is unchanged. The Skipped screen lists photos and videos once videos can be skipped, with a video badge/duration, the kind-aware title/empty/unavailable copy and the same row rule as the Home count. U-RUN 25–26, U-VIEW 17, U-SKIP 1–3; D-30.
- **D — notification ETA seconds.** The seconds range uses the same collapse rule as `DurationFormat` (rounded bounds that land on one value show "About N s left"), via a seconds extension of the helper. U-DUR 6; D-31.
- Docs: spec decision log gains the missing/unplayable split and the zero-frame failure rule; code contracts gain `FailureLog.recordSkipped` and the reconcile scope; runtime behaviour records the scope refresh. Test plan rev. 4.7.

### 13.6 — Foreground catalog changes
- **A — pending stale in the foreground.** Root cause: with the app visible in split screen there is no activity resume, so only `ReconcileIndex`-on-start/resume refreshed the eligible snapshot. A search's count refresh reads the current catalog (the deleted row is no longer searchable) while the stored eligible count stays at the old value, so `eligible − indexed` shows pending 1. No search/viewer code deletes index rows; they filter or mark missing. Fix: (1) one `pruneAndWriteEligibility` helper now performs every missing-item delete for `ReconcileIndex` and the run's removals/failure-only rows and writes the eligible scope in the same call; (2) a process-STARTED MediaStore `ContentObserver` watches images, plus videos while `indexVideos` is on, debounces 1.5 s, and runs `ReconcileIndex`. It unregisters on STOP; ON_START/app-resume reconcile remains the background fallback. It never requests a run: new/edited items follow the existing `APP_OPEN`/periodic trigger rules. U-REC 17–18, U-OBS 1–3; D-28 extended.
- **B — video failure-row reset (report only).** A failure row is cleared by a successful `upsert`/`upsertVideo` (which deletes the same-kind row), by `delete`, by `resetFor`/`deleteAllVideos`, and by "Retry skipped" (`clearAll`). A skipped item is retried when its `GENERATION_MODIFIED` changes (the diff compares generations), on a reindex that resets the table, or via "Retry skipped". `SIZE` or `DATE_MODIFIED` changes alone do not reset it. This is documented in spec §6.4 and the decision log; no code change.

### 13.5 — Pre-existing bugs
- **E — model import has no loading state.** The three user entry points are onboarding → Model, the Home model-missing banner and Settings → Advanced. All three now call one process-wide `ModelImportController` (mutex-guarded `idle / loading / ready / failed`, with copied-byte progress) and observe its state. During a load the surfaces show "Loading model…" in place and disable another import, a download, a backend change (Advanced chips) and leaving the onboarding step (`BackHandler` + disabled Back/Next). Success returns to the normal state; a failure shows the import error with the existing retry action and leaves the previous model untouched, because `ModelImporter` still installs only after size + SHA-256 verification. The second-tap no-op is enforced by the controller's `tryLock` and the reducer, not by recomposition. The dev-tools external install (benchmark only) already has its own `installingModel` guard and is not a user import path. U-IMPORT 1–3; D-32.
- **F — pause/resume split.** Before: one `user_paused` DataStore key existed, but three coordinator write methods (`setUserPaused`, `pause`, `resume`) and the notification carried its own pause/resume command; the service posted a notification rebuilt from a `StateFlow` value that could still be the old one immediately after the write. The in-app banner/Index status and the notification thus had separate "intent" paths and could disagree after a double tap or process restart. Fix: `SetUserPaused` is the only writer (mutex, persisted, toggle returns the new state); the coordinator's methods and the notification call it, both sides observe `IndexingCoordinator.userPaused`, and the notification has one `TOGGLE_PAUSE` PendingIntent that flips the observed state and is rebuilt only after that state catches up. U-PAUSE 7–9; D-33 and D-18 (8).

## Not in this slice
- Timeline markers, matching-frame thumbnails, autoplay (after release).
- Picture-in-picture, background playback, a media session or notification.

## Tests
U-VSET 1–3, U-VIEW 10, 12 and 13 (11 is slice 12), U-SEARCH 16 and 18 rewritten and 19 new, U-ONB 7–9, and the estimate helper (added to U-ETA as 8: 100 one-minute videos → 1,200 units → "about 18–36 min"). Patches 13.4–13.5 add U-REC 13–16, U-NOTIF 3, U-DAO 18, U-RUN 25–26, U-VIEW 17, U-SKIP 1–3, U-DUR 6, U-IMPORT 1–3 and U-PAUSE 7–9; patch 13.6 adds U-REC 17–18 and U-OBS 1–3.

## Done when
- [x] `./gradlew check` passes. **2026-11-04**, again for patches 13.1–13.3 on **2026-11-05**, again for patches 13.4–13.5 on **2026-11-05**, and again for patch 13.6 on **2026-11-06** (`:app:compileBenchmarkKotlin` and `:app:compileReleaseKotlin` pass too).
- [x] D-24 and D-25 passed. **2026-11-05.**
- [x] D-3 re-run with 10k photos plus 12k frames, carried from slice 12: rebuild and search times recorded (pass: rebuild < 4 s, search < 150 ms). **Passed 2026-11-05.**
- [x] D-10 re-run with mixed photo and video results (swiping, missing files, process death, log check). **Passed 2026-11-05.**
- [x] D-11, D-14, D-15 and D-18 re-run with videos on (fresh install; R8 release build plays a video; limited access; charging). **Passed 2026-11-05.**
- [x] The report lists every deviation from this slice.
