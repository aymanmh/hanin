# Slice 4: Indexing core

**Prerequisites:** slices 0–3. **Next:** slice 5.

## Read first
- `runtime-behaviour.md` §2, §4 (all)
- `code-contracts.md` §1.2, §1.5 (`PhotoCatalog`, `VectorIndex`), §1.5a, §1.9 (`RunIndexing`, `IndexProgress`, `AbortReason`)
- `spec.md` §6.1–6.4
- `test-plan.md` U-GUARD, U-RUN, D-4, D-5
- `AGENTS.md` "Build and run": run `check` and the `assemble*` tasks in separate Gradle invocations

## Goal
A correct, safe indexing run: read MediaStore, compute the diff with all wipe guards, embed in checkpointed batches, record failures. Started from the dev tools inside the app process, no background service yet.

> **Note from slice 3:** `IndexedPhoto` now has `volume: String` (maps to
> `photo_vector.volume`). Slice 4 must populate it from `Photo.volume` when
> constructing each `IndexedPhoto`; `VectorIndex.indexedVolumes()` and the
> unmounted-volume guard depend on it.

## Build

**`:domain`**
- `RunIndexing` body (the class already exists from slice 1), exactly as `code-contracts.md` §1.9, steps 1–8:
  - model-file, access and catalog checks with `AbortReason`s (an empty gallery with full access is `EMPTY_GALLERY`, a failed read is `CATALOG_FAILED`);
  - index metadata initialisation or INDEX_MISMATCH;
  - `rebuiltVolumes` from `IndexRunStore.mediaStoreVersions()`;
  - removals with the mounted-volume filter and the mass-removal rules (skipped under PARTIAL access);
  - `lastEligibleCount` / `lastAccessLevel`;
  - INDEXING in batches through `ModelEngine.use(INDEXER, backend)`, one upsert per batch;
  - failures via `FailureLog`, classified exactly as the table in §1.9 step 7;
  - cancellation and `PauseConditions.active` checked between photos;
  - an active-time clock for `EtaEstimator` (paused time excluded);
  - MediaStore versions and `lastUpdateCompletedMs` stored at DONE.
- `pendingCount()`: catalog read + diff, no writes.
- Fakes in `:domain/src/test`: `FakePhotoCatalog`, `FakeVectorIndex`, `FakeFailureLog`, `FakeEmbedder`, `FakeEmbedderFactory`, `FakeModelEngine`, `FakeModelFiles`, `FakeIndexRunStore`, `FakePauseConditions`, `FakeSettingsRepository`.

**`:data`**
- `MediaStorePhotoCatalog : PhotoCatalog`:
  - query, projection, MIME list and date fallback exactly as `runtime-behaviour.md` §4.2;
  - `accessLevel()` from the two permissions;
  - `mountedVolumes()`, `volumeVersions()`;
  - `readImage(id)` opens the content URI and runs `ImagePreprocessor`. Decoder or re-encode failures are wrapped in `ImageDecodeException`; open/read failures stay `IOException`;
  - throws `CatalogUnavailableException` on missing permission or any query failure, and never returns an empty list for a failure.
- `folders()` grouped by `BUCKET_ID` with counts.
- `NoPauseConditions : PauseConditions` (always an empty set), bound by Hilt. Slice 5 replaces it.
- `IndexingCoordinator` (minimal):
  - a singleton with a `Mutex` so only one run executes;
  - calls `RunIndexing.run(trigger, backend)`;
  - exposes `progress: StateFlow<IndexProgress?>`.

  It does not implement `IndexingControl` yet; trigger rules beyond "one at a time" come in slice 5.

**`:app`**
- Manifest: `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED`.
- A small permission helper requesting both together (used by the dev tools now, by onboarding in slice 8).

**Dev tools:** an **Index panel**:
- request permission; show the access level and catalog count;
- "Run index" with a backend choice. It runs in an app-wide scope, not `viewModelScope`, so leaving the screen does not cancel it;
- live `IndexProgress`, including the abort reason as plain text; `EMPTY_GALLERY` reads "No photos found on this device" and is not shown as an error (the Home banner in slice 6 uses the same wording);
- counts (indexed / skipped / pending).

There is no "simulate mass removal" button: the guards are proven by unit tests (U-GUARD).

## Not in this slice
- Foreground service, wake lock, workers, notifications, real pause conditions, app-open trigger, `IndexingControl`, search UI.

## Tests
U-GUARD (1–10), U-RUN (1–10), all in `:domain`.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-4 (human): a few hundred real photos indexed from the dev tools; editing one photo in the gallery app and re-running re-embeds only that one.
- [ ] D-5 (human): with the permission revoked, a run aborts (NO_PERMISSION) and the row count is unchanged.
- [ ] The report states the exact `./gradlew` invocations used and confirms `check` was run on its own.
