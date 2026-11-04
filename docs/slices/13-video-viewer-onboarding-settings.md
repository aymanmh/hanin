# Slice 13: Video player, onboarding and settings

**Prerequisites:** slice 12, D-23 passed. **Next:** E-2/E-3, then the first release.

> **Rev. 1 (2026-11-04):** planned from the phase-2 design; the normative text is in the rev. 4.0 documents. **Spec change:** this slice adds Media3 (`media3-exoplayer`, `media3-ui`) to the catalog; re-check the latest stable version at setup.

## Read first
- `AGENTS.md` (privacy in logs, Bundle-storable keys, strings in resources)
- `spec.md` §4.1 (limited access), §4.2 (onboarding), §4.5 (Viewer), §4.7 (Settings), §4.8, §7
- `code-contracts.md` §1.9 `SetVideoIndexing`
- `toolchain-versions.md` (Media3)
- `runtime-behaviour.md` §7.1 (onboarding steps and restore)
- `slices/07-viewer.md` (pager, snapshot, missing files, error logging)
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

## Build

### `:domain`
- `SetVideoIndexing` (`code-contracts.md` §1.9).

### `:data`
- `MediaDetailsSource` moves to the Files URI so it covers videos; `MediaDetails` gains `kind` and `durationMs`. `existing` works for both kinds.
- Estimate helper for onboarding and Settings: eligible videos' work units × 0.9 s, as a range up to 2x (pure function, tested with the ETA helpers).

### `:app`
- **Catalog:** add Media3 (`toolchain-versions.md`). `:app` only.
- **Viewer:**
  - `ResultsSnapshotHolder` stores `List<ViewerItem>`; the nav key keeps `startId`. After process death the single item's kind comes from `MediaDetailsSource.details`.
  - Video pages: thumbnail until settled; then the shared player per the decisions above. No zoom.
  - Info sheet for videos (`spec.md` §4.5), with "Opened at 1:23" and "Frames indexed".
  - Find similar on a video uses the opened frame (`frameMs`).
  - Share and Open with use the video's MIME type.
  - Player errors: the placeholder page and one `viewerErrorLine` (class name and media ID only). ExoPlayer's `EventLogger` is never added.
- **Onboarding:** `OnboardingStep.VIDEOS` and the screen of `spec.md` §4.2; the restore rule and the persisted step per `runtime-behaviour.md` §7.1; the excluded-folders step shows photo and video counts.
- **Settings:** "Search videos" toggle with the estimate (on) or the confirmation (off), through `SetVideoIndexing`. Storage used shows the video index. The Quality warning mentions videos. Excluded folders rows show "N photos · M videos". Limited-access strings per `spec.md` §4.1. The dev-tools switch from slice 11 is removed.
- **About:** Media3 in third-party licenses.

## Not in this slice
- Timeline markers, matching-frame thumbnails, autoplay (after release).
- Picture-in-picture, background playback, a media session or notification.

## Tests
U-VSET 1–3, U-VIEW 10 and 12 (11 is slice 12), U-ONB 7–9, and the estimate helper (added to U-ETA as 8: 100 one-minute videos → 1,200 units → "about 18–36 min").

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-24 and D-25 passed.
- [ ] D-10 re-run with mixed photo and video results (swiping, missing files, process death, log check).
- [ ] D-11, D-14, D-15 and D-18 re-run with videos on (fresh install; R8 release build plays a video; limited access; charging).
- [ ] The report lists every deviation from this slice.
