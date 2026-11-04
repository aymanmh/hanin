# Slice 10: Video catalog and frame extraction

**Prerequisites:** slices 0–9. **Next:** slice 11.

> **Rev. 1 (2026-11-04):** planned from the phase-2 design; the normative text is in the rev. 4.0 documents.

## Read first
- `AGENTS.md` (hard rules, especially privacy in logs and no new dependencies)
- `spec.md` §3.6 (video frames), §4.1 (limited access with videos), §6.1, §11 items 10–14
- `code-contracts.md` rev. 4.0 note (the renames), §1.1, §1.2, §1.5 (`MediaCatalog`, `VideoFrameSource`), §1.8 (`FrameSampler`, `FrameHash`, `WorkUnits`, `FileNameMatcher.MEDIA_EXTENSIONS`)
- `runtime-behaviour.md` §6.1 (permissions), §6.2 (`<queries>`)
- `test-plan.md` U-SAMPLE, U-HASH, D-20, D-21
- `runtime-behaviour.md` §4 (the MediaStore query, permissions, volume versions), §7.1 (permission states)
- `spec.md` §4.7 (the photo-access sheet and its request paths)
- `code-contracts.md` §0.1 (the image preprocessor this slice reuses for frames)

## Goal
The catalog returns photos and videos from one query, and a video's frames can be extracted, scaled, encoded and hashed, measured on the S22. Nothing is indexed or shown to the user yet.

## Decisions (settled; do not re-open)

| Question | Decision |
|---|---|
| Type names | Mechanical renames first (`Photo` → `MediaItem`, `PhotoCatalog` → `MediaCatalog`, `allPhotos` → `allMedia`, `ScoredPhoto` → `ScoredItem`), in a commit of their own with no behaviour change |
| Query | One Files query (`runtime-behaviour.md` §4.2). The two-query fallback is built only if D-21 fails |
| Videos in the catalog | Only when `includeVideos` is true. Until slice 11 adds the setting, callers pass `false`, so photo behaviour is unchanged |
| Extraction | `MediaMetadataRetriever.getScaledFrameAtTime(t, OPTION_CLOSEST_SYNC, 1024, 1024)`, then JPEG q90 |
| Hash input | A 9 × 8 grayscale copy of the scaled frame, made in `:data`; `:domain` sees only bytes |
| Dependencies | None new. Media3 is not used in `:data` |

## Build

### Renames
- The renames listed in the `code-contracts.md` rev. 4.0 note, across all modules and tests. `./gradlew check` passes with no other change. Commit.

### `:domain`
- `MediaKind`, the new `MediaItem` fields (`kind`, `durationMs`), `Folder.videoCount`.
- `MediaCatalog` as in `code-contracts.md` §1.5, with `includeVideos` and `videoAccess()`.
- `VideoFrameSource`, `VideoFrameReader`, `VideoFrame`.
- `FrameSampler`, `FrameHash`, `WorkUnits` (pure).
- `FileNameMatcher.MEDIA_EXTENSIONS` (the rename; the video extensions are added in slice 12 with their tests).
- Every existing caller passes `includeVideos = false`.

### `:data`
- **Catalog:** the Files query of `runtime-behaviour.md` §4.2 with `MEDIA_TYPE` and `DURATION` in the projection. `kind` from `MEDIA_TYPE`. `durationMs` from `DURATION` (0 when missing). Folder counts per kind. Same failure rules as phase 1 (`CatalogUnavailableException`; never an empty list for a failure).
- **`videoAccess()`:** `READ_MEDIA_VIDEO` or `READ_MEDIA_VISUAL_USER_SELECTED` granted (`code-contracts.md` §1.5).
- **`VideoFrameSourceImpl`:** opens a `MediaMetadataRetriever` on the item's content URI (`setDataSource(context, uri)`), on `Dispatchers.IO`.
  - `frameAt(t)`: `getScaledFrameAtTime(t * 1000, OPTION_CLOSEST_SYNC, 1024, 1024)`; null → `ImageDecodeException`.
  - Orientation: check on the S22 whether the returned frame is already upright (D-20). If it is not, rotate by `METADATA_KEY_VIDEO_ROTATION` here. Record the result in the slice report.
  - JPEG q90 through the same encoder as the photo preprocessor. The 9 × 8 grayscale copy from the scaled bitmap (`Bitmap.createScaledBitmap` to 9 × 8, then luminance). Both bitmaps recycled.
  - `setDataSource` failures → `IOException`; a video with no video track → `ImageDecodeException`. Error messages are never logged (they can contain paths).
  - `close()` releases the retriever.
- No indexing changes.

### `:app`
- Manifest: `READ_MEDIA_VIDEO`. `<queries>` for `video/*` `ACTION_VIEW` and `ACTION_SEND`.
- Every permission request path adds `READ_MEDIA_VIDEO` (onboarding, NONE, **Add or change selected photos**); one system dialog each. The permission-state derivation (`GRANTED_FULL`, `PARTIAL`, …) and `PhotoAccess` are unchanged; the persisted "asked before" flag still works because the request is the same call.
- **Dev tools, "Video frames" panel** (benchmark and debug builds only): pick up to 20 videos from the catalog, extract their frames with `FrameSampler.times`, and write to the app's external files dir: each frame as JPEG, plus a CSV with media ID, frame index, requested time, extract ms, hash, distance to the last kept frame, and whether `DEFAULT` would drop it. Summary line: median and p95 extract ms. Runs on the screen and in a short screen-off mode (start, then turn the screen off).
- **Dev tools, "Catalog" panel:** photo and video counts, full and partial access (for D-21).

## Not in this slice
- Indexing videos, the video tables, the setting, any UI outside dev tools.
- The two-query fallback (only if D-21 fails).

## Tests
U-SAMPLE 1–5, U-HASH 1–4. Every existing test passes after the renames.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-20 recorded: orientation, HDR, extract times (screen on and off), keyframe spacing, the chosen `DEDUPE_MAX_DISTANCE` and its drop rate. Open items 10, 11 and 14 in `spec.md` §11 are updated.
- [ ] D-21 passed, or the fallback built and D-21 re-run.
- [x] D-15 (limited access) re-run: unchanged behaviour with the new permission set. **Passed 2026-11-04.**
- [ ] The report lists every deviation from this slice.
