# Slice 12: Video search and results

**Prerequisites:** slice 11, D-22 passed. **Next:** slice 13.

> **Rev. 1 (2026-11-04):** planned from the phase-2 design; the normative text is in the rev. 4.0 documents.
>
> **Rev. 2 (2026-11-04, slice 12.1):** a video result tile opens the video externally through the kind-aware Open with action until slice 13; the Viewer's paging snapshot contains photo IDs only. The type filter is three segmented FilterChips. `VideoThumbnail` carries `volume` for non-primary volumes.
>
> **Rev. 3 (2026-11-04, slice 12 closed):** D-23 passed. The D-3 re-run figures were not recorded and move to slice 13's Done when. Find similar on a video name match is disabled from slice 13 (closing notes).

## Read first
- `AGENTS.md` (Bundle-storable lazy keys, strings in resources)
- `runtime-behaviour.md` §7.2 (results only show rows the loaded catalog knows), §7.3 (minimum score)
- `spec.md` §4.4 (videos, type chip), §5.3–§5.5
- `code-contracts.md` §1.5a (`VectorSearch`), §1.7, §1.8 (`MEDIA_EXTENSIONS`), §1.9 `SearchPhotos`, §3.5
- `slices/06-search-ui.md`

## Goal
Text search and find similar return photos and videos, one tile per video at its best moment, with a type filter and video badges in the grid.

## Decisions (settled; do not re-open)

| Question | Decision |
|---|---|
| Cache rows | Photos and frames in one matrix, with parent ID and kind per row |
| Video score | Best frame; that frame's time travels in `ScoredItem.frameMs` |
| `topK` | k items after collapsing; a video appears once |
| Thumbnail | `ContentResolver.loadThumbnail` through a small Coil `Fetcher` for a `VideoThumbnail(id, volume)` data type. No `coil-video` |
| Type chip | All / Photos / Videos as three segmented FilterChips; hidden while `indexVideos` is off; resets with the other filters |
| Find similar | From a frame vector; excludes the whole source video |
| Minimum score | `minScore` on item scores (best frame); find similar ignores it, as today |

## Build

### `:domain`
- `SearchFilters.kinds`, `SearchInput.Similar.frameMs`, `ScoredItem`, `NameMatch`, `SearchResult` (`code-contracts.md` §1.7).
- `FileNameMatcher.MEDIA_EXTENSIONS` gains the video extensions.
- `SearchPhotos`: the `Similar` and `indexedFraction` changes of `code-contracts.md` §1.9. Divider and `minScore` on item scores.

### `:data`
- `SearchCache`:
  - Rebuild reads photos and video frames. Parallel arrays gain `parentId` and `kind`; frame rows carry `frameMs`; name tokens per item (for name matching, one entry per item, not per frame).
  - `topK`: mask by filters (date, folder and kind apply per row via the parent's values), score every row, keep the best row per parent, return the top k items.
  - `nameMatches`: photos and videos, newest first, honouring `kinds`.
  - Same rebuild throttle (~20 s during a bulk run).

### `:app`
- Search screen:
  - Type filter next to Date and Folders as three segmented FilterChips (All / Photos / Videos). Filter reset rules of `spec.md` §4.4 include it.
  - Grid tiles for videos: `VideoThumbnail(id, volume)` through the Coil fetcher, play icon, duration (bottom right), "at 1:23" from `frameMs` (bottom left, omitted for name matches). Time formatting through the helper U-VIEW 11 tests (built here, in `:app`).
  - Grid lazy keys are built from `id.value` (Bundle-storable, one per item, unique across photos and videos since IDs are Files `_ID`s).
  - Multi-select Share: `ACTION_SEND_MULTIPLE`, MIME `image/*`, `video/*` or `*/*` for a mix.
  - "Find similar" from a grid tile passes `frameMs` for videos.
  - The "X% indexed" notice uses the item fraction.
  - The match-score overlay draws on video tiles from `ScoredItem.score`.
  - The loaded catalog the reducer checks rows against includes videos (`allMedia(includeVideos = …)`), so video rows are not dropped as unknown.
- A video result tile opens the video in an external app via the same kind-aware Open with action (`ACTION_VIEW` on the video content URI, read-URI permission, correct volume); in-app video viewing stays in slice 13. Photo tiles still open the Viewer, and the Viewer's paging snapshot contains photo IDs only, so swiping from a photo never reaches a video.

## Not in this slice
- The player, onboarding, Settings (slice 13).
- Matching-frame thumbnails and timeline markers (after release).
- Scoring adjustments per kind (only if E-3 calls for them).

## Tests
U-NAME 9–10, U-CACHE 5–8, U-SEARCH 11–14, U-FLOOR 4, U-VIEW 11 (time formatting, used by the grid badge), plus the slice 12.1 routing tests U-SEARCH 16–18. All phase-1 search tests pass with the renamed types.

## Done when
- [x] `./gradlew check` passes.
- [x] D-23 passed. If videos crowd out relevant photos, record the examples for E-3; do not tune in this slice. **Passed 2026-11-04.**
- [ ] D-3 re-run with 10k photos plus 12k frames: cache rebuild and search times recorded (pass: rebuild < 4 s, search < 150 ms). **Not recorded at close; carried to slice 13.**
- [x] The report lists every deviation from this slice. **Slice 12.1: no behaviour deviations; U-SEARCH 15 was already taken, so the routing tests are 16–18.**

## Closing notes

- **Find similar on a video name match.** A name-match tile has no `frameMs`, so it sends `Similar(video, null)`, which by contract uses the video's first stored frame (U-SEARCH 12). In D-23 the result could not be told apart from noise: the first frame is arbitrary (often black or a title card). Decision: slice 13 disables Find similar for a video without a matching moment, in the grid and in the Viewer. The domain fallback stays defined but the UI never sends it.
- **Interim routing.** Slice 12.1's external open for video tiles and the photo-only paging snapshot are replaced in slice 13.
