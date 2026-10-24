# Slice 6: Search UI

**Prerequisites:** slices 0–5. **Next:** slice 7.

## Read first
- `spec.md` §4.1, §4.3, §4.4, §5.4, §5.5
- `code-contracts.md` §1.5a (`VectorSearch`), §1.7, §1.9 (`SearchPhotos`), §3.5
- `test-plan.md` U-SEARCH, D-9

## Goal
The app's main use: type a description, see the right photos, refine with filters, find similar. Plus the Home screen with the indexing banner.

## Build

**`:domain`**
- `SearchPhotos` body (the class already exists from slice 1), exactly as `code-contracts.md` §1.9 behaviour 1–6:
  - null metadata → empty result;
  - text queries through `ModelEngine.use(UI, preferred)` with the key check inside the block (`IndexMismatchException`);
  - name matches via `VectorSearch.nameMatches` (max 20, newest first, filtered);
  - semantic results via `VectorSearch.topK(…, exclude = nameMatches)`;
  - divider on semantic scores with the top result exempt;
  - year suggestion;
  - `indexedFraction` from `VectorIndex.count()` and `IndexRunStore.lastEligibleCount()`;
  - `SearchInput.Similar` uses `VectorIndex.get(source)` and excludes the source photo;
  - no history writes.
- Add `FakeVectorSearch` to the domain fakes.

**`:data`**
- `ScoringConfigProvider` with `ScoringConfig.DEFAULT` for the current index key; unknown key → default plus a warning log.
- `SearchCache` (slice 3) already implements `VectorSearch`. Make sure it is bound and switched into bulk mode while a GPU run is active.
- The UI registers as an engine user while the app is in the foreground and releases on background (`ProcessLifecycleOwner`). Reuse the existing slice-5 observer; do not add a second observer.

**`:app`**
- **Home:**
  - search bar (search-as-you-type, 200 ms debounce in the ViewModel), hint "Describe a photo…";
  - recent searches: tap to search, swipe or icon to delete, "Clear all";
  - no photo grid.
- **Indexing banner on Home:**
  - reads coordinator state, the CPU-fallback flag and the Samsung hint from the coordinator; it recomputes none of them;
  - collapsed: one line with progress, ETA or pause reason;
  - expanded: indexed/pending/skipped/excluded counts, backend and speed, thermal state, Pause/Resume, and "N photos skipped" → a simple list screen of display names;
  - "Using CPU (slower)" and the Samsung delay hint appear here when flagged;
  - "X% indexed" notice while incomplete;
  - abort reasons shown with their action (grant permission, download model, retry, rebuild index).
- **Results:**
  - adaptive grid (Coil 3 thumbnails from content URIs);
  - name-match section with a "file name" label;
  - divider line "Less relevant" with dimmed items below;
  - filter chips: date presets + custom range (Material date range picker), folders bottom sheet with counts;
  - year chip "Filter to 2023?";
  - long-press multi-select with Share and Open with (`ACTION_SEND_MULTIPLE` / `ACTION_VIEW` with read URI permission);
  - per-photo menu with "Find similar", disabled when `VectorIndex.get(id) == null`; the source photo is shown as a thumbnail chip in the search bar.
- Filter persistence and reset rules exactly as `spec.md` §4.4.
- Errors:
  - `IndexMismatchException` → a message with "Rebuild index". It calls a stub that shows "Coming in Settings" until slice 9, when it becomes `ChangeModel(current visionTokens)`;
  - model missing → a message pointing to the dev tools for now.
- Tapping a result opens a placeholder Viewer route (slice 7 implements it).
- Search history is saved by the ViewModel through `SearchHistory.add` on submit or when a result is opened, not on every keystroke. `SearchPhotos` never writes it.

> **Built as (slice 6, patches 6.1–6.3):**
> - Home and Results are one destination; back clears the search (`SearchReducer.backHandled`). Screen rules live in a pure `SearchReducer` (U-UI 1–5); banner counts in `BannerCounts` (U-UI 6).
> - Open with is single-selection only; Share takes any number.
> - Year-only queries show no chip.
> - `ScoringConfigProviderImpl` knows only the 70-token key.
> - Banner `excluded` reads `IndexRunStore.lastExcludedCount` (written in DIFFING); `pending` follows `spec.md` §4.3.
> - The app-start observer preloads the UI engine: skipped when the model is missing, GPU when the backend mode forces GPU, otherwise CPU.
> - `IndexingCoordinator` switches the engine to GPU before each GPU attempt and applies the end rule at DONE, ABORTED and cancellation; progress reports the actual backend.
> - `RunIndexing` takes the patch 5.2 `StageTimings` parameter.
> - Dev tools: a backend selector (AUTO/GPU/CPU) in the Index panel, writing `backendMode` through `SettingsRepository`.
> - The model-missing message still points to the dev tools; slice 8 replaces it.

## Not in this slice
- Viewer content, onboarding, Settings screens, partial-access banner (slice 8).

## Tests
U-SEARCH (1–10), in `:domain`. U-UI (1–6), in `:app`. From the patches: U-ENG 9, U-SET 3 (extended), U-RUN 13, U-COORD 12–13.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-9 (human): on the indexed S22 gallery, specific, typical and generic queries, a file-name query (including one typed with `.jpg`), a "query 2023" query, find similar and both filters behave as the spec says; search-as-you-type feels immediate on CPU.
- [ ] D-9b (human): a first index with the app open runs on GPU and search works during it; an aborted run leaves no GPU memory held.
