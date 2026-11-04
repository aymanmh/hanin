# Slice 13: Video player, onboarding and settings

**Prerequisites:** slice 12, D-23 passed. **Next:** E-2/E-3, then the first release.

> **Rev. 1 (2026-11-04):** planned from the phase-2 design; the normative text is in the rev. 4.0 documents. **Spec change:** this slice adds Media3 (`media3-exoplayer`, `media3-ui`) to the catalog; re-check the latest stable version at setup.
>
> **Rev. 2 (2026-11-04, after slice 12 closed):** replaces slice 12.1's interim video routing (external open, photo-only snapshot); Find similar is disabled for a video without a matching moment (a name match), in the grid and the Viewer; the D-3 re-run carried from slice 12 is in Done when.
>
> **Rev. 3 (2026-11-04, slice implemented):** Media3 **1.11.1** re-checked as the latest stable and added to `:app` (no compileSdk, AGP or Kotlin change). Video taps open the Viewer; `ResultsSnapshotHolder` stores `List<ViewerItem>` and the pager keys are `"media-${id.value}"`. One shared `ExoPlayer` opens paused at `frameMs` with `CLOSEST_SYNC`, follows the decisions table, has no event logger and reports through `viewerErrorLine(PLAYER, …)` only. Find similar is disabled for a video without a frame time in the grid and the Viewer. Onboarding has the `VIDEOS` step (skipped when the catalog has none); Settings has the **Search videos** toggle through `SetVideoIndexing`, the video index in Storage used, video counts in excluded-folder rows, the "photos and videos" limited-access copy and the video-aware Quality warning; the slice-11 dev-tools switch is gone; About lists Media3. The estimate helper lives in `:domain` next to `EtaEstimator` (deviation from the `:data` line below; see the report). Tests: U-VSET 1–3, U-VIEW 10/12/13, U-SEARCH 16/18/19, U-ONB 7–9, U-ETA 8. `check`, `:app:compileBenchmarkKotlin` and `:app:compileReleaseKotlin` pass. Device checks remain for the human.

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

## Not in this slice
- Timeline markers, matching-frame thumbnails, autoplay (after release).
- Picture-in-picture, background playback, a media session or notification.

## Tests
U-VSET 1–3, U-VIEW 10, 12 and 13 (11 is slice 12), U-SEARCH 16 and 18 rewritten and 19 new, U-ONB 7–9, and the estimate helper (added to U-ETA as 8: 100 one-minute videos → 1,200 units → "about 18–36 min").

## Done when
- [x] `./gradlew check` passes. **2026-11-04.**
- [ ] D-24 and D-25 passed.
- [ ] D-3 re-run with 10k photos plus 12k frames, carried from slice 12: rebuild and search times recorded (pass: rebuild < 4 s, search < 150 ms).
- [ ] D-10 re-run with mixed photo and video results (swiping, missing files, process death, log check).
- [ ] D-11, D-14, D-15 and D-18 re-run with videos on (fresh install; R8 release build plays a video; limited access; charging).
- [ ] The report lists every deviation from this slice.
