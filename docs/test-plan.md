# Test plan

Every test has an ID. Slice docs list the IDs they must make pass. Three kinds:

- **Unit (U-)**: JVM tests in `src/test`, run by `./gradlew check`. Written by the coding agent.
- **Eval (E-)**: quality measurement on the phone through the dev tools, read by the human.
- **Device (D-)**: manual checks on the Galaxy S22 by the human.

> **Rev. 2 (2026-10-22, after slice 1):** new cases U-EMB 4–5, U-NAME 7–8, U-YEAR 6–7, U-DIFF 8, U-ETA 5–6, U-ENG 7–8, U-DESC, U-GUARD 8–10, U-RUN 7–8, U-SEARCH 8–10, U-CHANGE 3–4. U-GUARD, U-RUN, U-SEARCH and U-CHANGE moved to `:domain` (the use cases live there).
>
> **Rev. 2.1 (2026-10-22):** U-ETA 1 and 6 rewritten (pause behaviour now lives only in U-RUN 9), U-ETA 7 added; U-YEAR 6–8 assert `queryWithoutYear`; U-RUN 10 (failure classification) added; U-PRE 2 (decode errors wrapped) added.
>
> **Rev. 2.2 (2026-10-24, after slice 3):** U-DAO 8 and U-SET 4 added; U-GUARD 2 changed (`EMPTY_GALLERY`).
>
> **Rev. 2.3 (2026-10-24, after slice 4):** U-RUN 11 (mid-run permission loss) and U-RUN 12 (first progress emission carries the current skipped count) added.
>
> **Rev. 2.4 (2026-10-24, patch 5.1):** U-COORD 8–11 added (bulk flag rules); D-5b, D-7b added; D-6 now lists its pass thresholds.
>
> **Rev. 2.5 (2026-10-24, after the slice 5 device checks):** D-6, D-7, D-7b, D-8 recorded as passed. The D-6 pass clause is reworded: the real run is a ~10-minute sawtooth, not one step (see below and `spec.md` Appendix A.6). E-1 results recorded and the gate reworded to compare against the same device and backend. New: U-DIAG 1–4 and D-6b (patch 5.2, `slices/05-2-diagnostics-patch.md`), D-6c (sustained CPU run).
>
> **Rev. 2.6 (2026-10-25, patches 6.4–6.6, Battery Saver fixes):** New: U-PAUSE 5–6, U-RUN 13–14, U-COORD 14–19, U-SET 5, U-UPD 1–3 and U-NOTIF 1–2. The slice-6 engine cases U-COORD 12A–D and 13A–D are now documented (they were already in the code). New device check D-8b; D-7 and D-7b must be re-run after patch 6.6. D-9 has been run; its findings are not yet recorded. Patches 6.4–6.6 were developed under the working names 6.1–6.3:
> - 6.4: process-wide pause signals, `APP_OPEN` runs pause in place, worker runs stop on a pause, trigger logging.
> - 6.5: one hot pause state, so hysteresis holds; idle state after a worker stop.
> - 6.6: null-intent restart, persisted bulk trigger, deletion-only worker runs.
>
> **Rev. 2.7 (2026-10-25, patch 5.3):** U-DESC 2–4 added; the descriptor's quantization is now derived from the model file's SHA-256.
>
> **Rev. 3.0 (2026-10-25, slices 5–6 closed):** D-7 re-run after patch 6.6, D-8b (all steps) and D-9 passed. Only the D-7b re-run after patch 6.6 is still open from slices 5–6; it does not block slice 7.
>
> **Rev. 2.9 (2026-10-25):** D-6b passed and D-6c recorded (`spec.md` A.7). D-8b step 4 passed. New D-8c (pause during the last photo or mid-batch), passed.
>
> **Rev. 2.8 (2026-10-25, slice 7 planning):** U-VIEW 1–8 added; D-10 extended (HEIC and very large images, return from the gallery app, process death in the Viewer, info panel, log check).
>
> **Rev. 3.1 (2026-10-25, slice 7 closed):** U-VIEW 9 added (duplicate IDs). D-10 passed and gains step (10), revoked photo permission while the Viewer is open. U-COORD tests are deterministic after patch 7.2 (a test race, not a coordinator bug); the coordinator tests no longer use real delays.

> **Rev. 3.4 (2026-10-27, slice 9.6):** documented LiteRT-LM cache sizes and measured cold/warm load times; D-19 gains the App-info Clear-cache check.
>
> **Rev. 3.3 (2026-10-27, slice 9.5):** U-NOTIF notification actions per run state; U-WORK background-wait merge/running-defer cases; U-ACCESS activity-resume and idempotence; D-15 Home-return step; D-18 notification pause/resume and completion; D-19 Excluded folders screen and alignment; floor boundary 0.5999/0.60.
>
> **Rev. 3.2 (2026-10-27, slice 8 closed):** Device QA for patches 8.2–8.4 is recorded in `manual-qa.md` (run log at its end); the slice-8 items verified on device and the ones covered by JVM tests only are listed in `slices/08-onboarding-model.md` (closing notes). New for slice 9: U-DBG 1–2 and D-16 (debug similarity score overlay).
>
> **Rev. 4.0 (2026-11-04, phase 2: videos; from `phase2-video.md`):** new families U-SAMPLE, U-HASH (slice 10), U-VSET (slice 13); additions U-NAME 9–10, U-DIFF 9–11, U-GUARD 11–13, U-RUN 15–24, U-COORD 20, U-DAO 9–16, U-WORK 6–7, U-REC 7–10, U-SEARCH 11–15, U-CACHE 5–8, U-FLOOR 4, U-ETA 8, U-ONB 7–9, U-VIEW 10–12; device checks D-20–D-25; eval E-3. Re-runs with videos on: D-7, D-8b, D-8c, D-10, D-11, D-14, D-15, D-18. Existing IDs are unchanged.
>
> **Rev. 4.1 (2026-11-04, slice 11 and patch 11.1 closed):** D-22 passed. D-7, D-8b, D-8c and D-18 re-run with videos in the plan and passed. U-DAO 14–16 added by patch 11.1. D-18 is re-run once more after slice 13.
>
> **Rev. 4.2 (2026-11-04, slice 12):** U-DAO 17 and U-REC 11–12 added: an `index_failure` row for an ID with no vector row is removed by `delete` and pruned by reconcile when the item is gone; a video failure-only row is kept while video access is missing.
>
> **Rev. 4.3 (2026-11-04, slice 12.1):** U-SEARCH 16–18 added: a video result tile opens externally until slice 13, a photo tile still opens the Viewer, and the Viewer paging snapshot is photo-only.
>
> **Rev. 4.4 (2026-11-04, slice 12 closed):** D-23 passed; its D-3 re-run is carried to slice 13. Slice 13 rewrites U-SEARCH 16 and 18 (video taps open the Viewer, the snapshot carries both kinds) and adds U-SEARCH 19 and U-VIEW 13 (Find similar disabled for a video name match). D-24 gains that check.
>
> **Rev. 4.8 (2026-11-06, slice 13 patch 13.6):** U-REC 17 (the shared prune helper deletes rows/failures and writes the eligible scope together, pending 0), U-REC 18 (a row dropped outside a run is reconciled back to pending 0), and U-OBS 1–3 (the foreground MediaStore observer debounces one reconcile per burst, never runs while backgrounded, and advances the Home revision). D-28 is extended for split-screen deletions while Home, a search, or the Viewer is visible. Both A findings are in the spec decision log; the B failure-reset behaviour is recorded at §6.4.
>
> **Rev. 5.0 (2026-11-07, slice 14):** D-34–D-37 add the rebrand/icon/splash/About device checks; D-38 adds Help in patch 14.2; D-39 is the 1.0.0 install check. U-HELP (Help section/deep-link state) and U-PENDING (pending clamp) are added in patches 14.2–14.3; U-DL5 gains the non-pinned-hash case. The eval path example uses the new `io.github.aymanmh.hanin` application ID (the Kotlin package moved to `io.github.aymanmh.hanin` in 14.5.4).
>
> **Rev. 5.1 (2026-11-07, slice 14 patch 14.4):** D-40 adds the Settings layout check (light/dark, largest font, dividers within groups only). D-39 is corrected to a fresh install: there are no existing users and the applicationId changed, so an in-place upgrade over a previous release is not meaningful.
>
> **Rev. 5.2 (2026-11-07, slice 14 patch 14.5):** D-41 adds the palette contrast check, D-42 the post-package-move smoke test, and D-43 the in-place 1.0.0 update. The Kotlin package moves to `io.github.aymanmh.hanin`; the applicationId, signing identity and Worker FQNs stay unchanged.
>
> **Rev. 4.7 (2026-11-05, slice 13 patches 13.4–13.5):** U-REC 13–16 (reconcile refreshes the stored eligible scope: a deleted or revoked photo/video leaves pending 0 and no orphan rows), U-DAO 18 (recordSkipped), U-NOTIF 3 (the completion copy follows `indexVideos`), U-RUN 25–26 (a zero-frame video is a final skip; a partially decodable video keeps its frames), U-VIEW 17 (missing vs unplayable), U-SKIP 1–3 (the Home skipped count equals the screen rows; the screen lists videos), U-DUR 6 (seconds ETA collapse), U-IMPORT 1–3 (one model-load state, no-op second tap), U-PAUSE 7–9 (one `SetUserPaused` writer; persistence and racing writes). D-28–D-33 added; D-12 and D-18 extended, and D-12 is the existing check that should have caught the revocation/delete pending bug.
>
> **Rev. 4.6 (2026-11-05, slice 13 patches 13.1–13.3 closed):** U-ONB 10 (stable step keys), U-VIEW 14 (name-match Info rows), U-VIEW 15 (kind-aware placeholder), U-VIEW 16 (first-frame overlay), U-VSET 4 (per-kind eligible counts), U-DUR 1–5 (duration/range collapse), and device checks D-26 (player error logging) and D-27 (long-video first frame) added. U-SEARCH 19 and U-VIEW 13 are updated for the earliest-frame name-match rule (B4). D-3 (re-run), D-10, D-11, D-14, D-15, D-18, D-24 and D-25 passed on 2026-11-05.
>
> **Rev. 4.5 (2026-11-04, slice 13 implemented):** U-SEARCH 16 and 18 are rewritten and 19 added; U-VIEW 10, 12 and 13, U-VSET 1–3, U-ONB 7–9 and U-ETA 8 are in the code. U-VIEW 10 uses `ViewerItem`; U-VIEW 12 uses the new `PLAYER` error kind. No test ID was taken; U-SEARCH 19 was free.

Fakes live in a `testFixtures`-style `fake` package per module (no mocking library). Domain-level fakes live in `:domain/src/test`: `FakeEmbedder` (deterministic vectors from a seed, configurable delay and failures), `FakeEmbedderFactory`, `FakeModelEngine`, `FakePhotoCatalog`, `FakeVectorIndex`, `FakeVectorSearch`, `FakeFailureLog`, `FakeIndexRunStore`, `FakePauseConditions`, `RulePauseConditions` (a hot fake that applies the real pause rule, for hysteresis), `FakeModelFiles`, `FakeIndexingControl`, `FakeSettingsRepository`, `FakeClock`.

Rev. 4.0 fakes: `FakeVideoFrameSource` (scripted frames per ID, with configurable luma, decode/IO failures and delays); `FakeVectorIndex` and `FakeVectorSearch` gain the video methods; `FakeMediaCatalog` replaces `FakePhotoCatalog` (rename) and takes videos and a `videoAccess` flag.

Coroutine tests follow the `AGENTS.md` rule: `runTest` with the test scheduler, no real `delay` or polling, and waits on the event under test rather than an earlier state flag.

---

## Unit tests

### `:domain` (slice 1)

**U-EMB: `Embedding`**
1. `of()` normalises to unit length (tolerance 1e-5).
2. `of()` on an all-zero vector throws.
3. `dot` of identical vectors ≈ 1; of orthogonal vectors ≈ 0.
4. `of()` with a NaN or an infinite value throws.
5. `dot` of vectors with different dims throws.

**U-DIV: `Divider.index`** (FLOOR 0.64, GAP 0.09 unless stated)
1. Empty scores → `null`.
2. One score → `null` (the top result is never below).
3. Best 0.82, then 0.75, 0.74, 0.70 → divider 0.73 → index 3.
4. Best 0.70, then 0.68, 0.65, 0.63, 0.55 → divider 0.64 (floor) → index 3.
5. Best 0.69, then 0.68, 0.66, 0.62 → divider 0.64 → index 3.
6. Best 0.60 (below the floor), then 0.58 → index 1 (top exempt, the rest below).
7. Cliff 0.728 → 0.66 → divider 0.64 → `null` (documented accepted gap).
8. All scores above the divider → `null`.
9. A score exactly equal to the divider counts as **above**.

**U-NAME: `FileNameMatcher`**
1. `tokenize("IMG_20230712_123456.jpg")` = {img, 20230712, 123456}.
2. `tokenize("Screenshot 2023-07-12 at 10.15.png")` = {screenshot, 2023, 07, 12, at, 10, 15}.
3. `tokenize("Holiday.Beach.HEIC")` = {holiday, beach}.
4. Query "2023" matches name 2, not name 1.
5. Query "beach holiday" matches name 3 (order irrelevant); "beach sunset" does not (every word must match).
6. Case-insensitive; empty query matches nothing.
7. `tokenizeQuery("IMG_1234.jpg")` = [img, 1234] and matches the name `IMG_1234.JPG`; `tokenizeQuery("Holiday.Beach.HEIC")` = [holiday, beach].
8. `tokenizeQuery("beach jpg")` keeps `jpg` (no leading `.`): [beach, jpg].
9. `tokenizeQuery("VID_20240101_120000.mp4")` = [vid, 20240101, 120000]. (Slice 12.)
10. `tokenizeQuery("beach mp4")` keeps `mp4`. (Slice 12.)

**U-YEAR: `YearDetector`**
1. "beach 2023" → 2023, query without year "beach".
2. "2023 beach" → 2023, "beach".
3. "20230712" → none. "in2023" → none. "1899" and "2100" → none. "1900" and "2099" → found.
4. "2019 vs 2023" → the first year only (2019).
5. Whitespace is normalised in `queryWithoutYear`.
6. "2023_trip" → 2023, query without year "trip" (underscore is a separator).
7. "summer 2019-07" → 2019, "summer 07".
8. "beach-2023-party" → 2023, "beach party"; "2023" alone → 2023, "".

**U-DIFF: `IndexDiff.plan`**
1. New photos go to `toIndex`, newest `dateTakenMs` first.
2. Indexed photos missing from the catalog go to `toRemove`.
3. Higher catalog generation → `toReindex`; equal or lower → nothing.
4. Photos in excluded folders: never in `toIndex`; already indexed ones go to `toRemove`.
5. Skipped photos with the same generation are not in `toIndex`.
6. Skipped photos with a changed generation are back in `toIndex`.
7. A photo is never in two lists.
8. With the photo's volume in `rebuiltVolumes`, a *lower* catalog generation → `toReindex`; on a volume not in `rebuiltVolumes`, a lower generation → nothing.
9. Videos and photos in one catalog: `toIndex` lists all photos newest first, then all videos newest first, whatever the dates. (Slice 11.)
10. A video with a higher generation → `toReindex`, after the photo reindexes. (Slice 11.)
11. Excluded folders exclude their videos too. (Slice 11.)

**U-ETA: `EtaEstimator`**
1. Fewer than 20 photos measured → `Unknown`, both before and after 10 min of active time.
2. Before 10 min elapsed → `Range` with max = 2 × min (± rounding).
3. After 10 min → `Single`, based only on samples from the last 5 min (older fast samples ignored).
4. Remaining 0 → `Single(0)`.
5. After 10 min with no sample in the last 5 min → `Single` from the two most recent samples, never `Unknown`.
6. After 10 min, zero progress across the chosen samples (Δphotos == 0) → `Single` from the overall rate.
7. ≥ 20 photos but latest `atMs` == 0 → `Unknown` (no rate). (Pause handling is not observable here; it is U-RUN 9.)
8. Onboarding/Settings estimate helper: 100 one-minute videos → 1,200 units → "about 18–36 min" (0.9 s/unit, range up to 2x). (Slice 13.)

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

### `:embedding-litert` and `:data` engine parts (slice 2)

**U-ENG: `ModelEngine`** (with `FakeEmbedder` and a fake factory)
1. First `use` loads the preferred backend; state goes `Unloaded → Loading → Ready`.
2. Two concurrent `use` calls both run (the engine is thread-safe); neither waits for the other.
3. `switchTo` waits for in-flight calls, then closes the old embedder and loads the new one.
4. While GPU is loaded and the indexer is a user, a UI `use` with preferred CPU runs on GPU.
5. `release(UI)` with the indexer still a user does not unload; releasing both unloads.
6. Load failure → `Failed` state, the exception propagates, the half-built embedder is closed.
7. `unload()` waits for in-flight calls, closes the embedder, keeps the set of users; the next `use` loads again.
8. Each load uses the `visionTokens` current at load time (change the fake settings between two loads; the factory sees both values).

**U-DESC: descriptor consistency** (`:embedding-litert`, no engine built)
1. `descriptorFor(t)` equals the descriptor of `create(GPU, t)` and of `create(CPU, t)` for t = 70 and 140.
2. `descriptorFor(70).quantization == "bundle-" + ModelArtifact.SHA256.take(12)` and `descriptorFor(70).modelId == ModelArtifact.MODEL_ID`. The literal `"bundle-92dcbea10889"` is asserted once, so an accidental SHA edit shows in review.
3. Two SHA-256 values that differ only after the first 12 characters give the same tag. Two that differ within the first 12 give different tags, and descriptors built from them have different `indexKey`s.
4. `artifactTag` rejects a short string, uppercase hex and non-hex characters.

**U-PRE: preprocessor sizing** (pure helper, no decoding)
1. Target size for 4000×3000 → 1024×768; for 3000×4000 → 768×1024; for 800×600 → unchanged (no upscaling).
2. The error-mapping helper turns a decoder exception (an `IOException` subtype) into `ImageDecodeException`, and leaves an open/read `IOException` unchanged.

### `:data` storage (slice 3)

**U-F16: float16 codec**
1. Round trip of 768 random floats in [-1, 1]: max error < 1e-3.
2. Encoded size is 1536 bytes, little-endian.

**U-DAO: Room** (in-memory, `BundledSQLiteDriver` JVM artifact, test-only)
1. `upsert` then read back (including `get`): all columns equal.
2. `upsert` of an existing ID replaces it.
3. `delete` removes only the given IDs.
4. `resetFor` empties `photo_vector` and `index_failure` and replaces the metadata row, in one transaction (verify by failing mid-way with a fake and checking nothing changed).
5. `indexedGenerations` and `indexedVolumes` return every row.
6. Failure log: three `recordFailure` calls → appears in `skipped()`; two do not; `clear` removes; a successful upsert clears the failure row.
7. History: max 20 kept, newest first, re-adding moves to top, no duplicates, `add` is a no-op when history is off.
8. `VectorIndex.changes` emits after `upsert`, `delete` and `resetFor` (Turbine on the Room invalidation flow).
9. `upsertVideo` then `getVideo`: all fields and frames equal. (Slices 11 for 9–13.)
10. `upsertVideo` for an existing video replaces its frames (no leftovers when the new set is smaller).
11. `delete` removes photos and videos with their frames; `indexedGenerations` and `indexedVolumes` include both kinds.
12. `resetFor` and `deleteAllVideos` empty the video tables; `deleteAllVideos` leaves photos and their failure rows.
13. `frame(id, t)`: exact match, nearest, tie → earlier, unknown video → null.
14. `deleteAllVideos` removes a video failure with no `video_item` row. (Patch 11.1.)
15. Photo failures survive `deleteAllVideos`. (Patch 11.1.)
16. A photo delete leaves video failures alone. (Patch 11.1.)
17. A failure-only ID (no vector row) is removed by `delete`, whatever its kind. (Slice 12.)
18. `recordSkipped` writes one `VIDEO` failure row at `MAX_ATTEMPTS` in one call, so it appears in `skipped()` immediately. (Patch 13.4 C.)

**U-SET: settings and run store**
1. Defaults equal `AppSettings()` from the contracts.
2. Each field round-trips through DataStore.
3. Every `IndexRunStore` value round-trips; `pendingMassRemoval` null ↔ count 0; `lastAccessLevel` null ↔ "".
4. `ModelDownloadPrefs.mobileDataAllowed` defaults to false and round-trips through DataStore. (Implemented in slice 8.)
5. `bulk_index_trigger` defaults to "" and round-trips. `setBulkIndexInProgress(false)` clears it together with the flag, in one write. (Patch 6.6.)

**U-CACHE: search cache** (pure part)
1. Top-K over 1000 random unit vectors equals a naive sort.
2. Date and folder filters exclude rows before ranking (a filtered-out row never appears, even if it scores highest).
3. A rebuild requested twice within 20 s during bulk mode runs once.
4. `exclude` ids never appear in `topK`; `nameMatches` applies filters and returns newest first, at most `cap`.
5. A video's score is its best frame's score, and `frameMs` is that frame's time. (Slice 12 for 5–8.)
6. `k` counts items: 100 results even when one video has 30 high-scoring frames; a video appears once.
7. `kinds = {PHOTO}` never returns a video, even its best frame; `{VIDEO}` never a photo; empty = both.
8. `exclude` of a video removes all its frames.

### `:domain` indexing (slices 4 and 5)

**U-GUARD: wipe guards** (`RunIndexing` with fakes)
1. Catalog throws → run ends `ABORTED(CATALOG_FAILED)`, no deletes.
2. Empty catalog with `FULL` access → `ABORTED(EMPTY_GALLERY)`, no deletes.
3. Empty catalog with `PARTIAL` access → all removals applied.
4. Rows on a volume not in `mountedVolumes()` are never removed.
5. Removing > 30% and > 500 → deferred, the pending value stored; a second run ≥ 10 min later with a similar count (±10%) applies it; a second run < 10 min later with a similar count keeps it pending; a second run with a count outside ±10% replaces the pending value and applies nothing.
6. With `PARTIAL` access, a mass removal is applied immediately.
7. MediaStore version changed for a volume → generations compared with `!=` for that volume (`rebuiltVolumes`).
8. Null index metadata → initialised from `descriptorFor(settings.visionTokens)` before indexing.
9. Stored index key ≠ expected key → `ABORTED(INDEX_MISMATCH)`, no writes.
10. MediaStore versions are stored only at DONE (a run cancelled mid-way leaves them unchanged).
11. Catalog with no images and no videos under FULL access → `ABORTED(EMPTY_GALLERY)`; with videos only → no abort. (Slice 11.)
12. The large-drop check counts photos and videos together. (Slice 11.)
13. `videoAccess()` false with `indexVideos` on → no video removals, no video embeds, photos indexed normally. (Slice 11.)

**U-RUN: `RunIndexing`** (fakes)
1. Upserts happen in batches of 16; killing the run mid-batch loses at most that batch.
2. Order: reindex list first, then new photos.
3. Decode failure three times → skipped; never embedded again until its generation changes.
4. Cancellation is honoured between photos, never mid-embed.
5. Pause condition true → phase `PAUSED`, no embeds; condition clears → continues with the next photo.
6. `IndexProgress.eta` follows `EtaEstimator`.
7. Model `MISSING` → `ABORTED(MODEL_MISSING)` without reading the catalog; access `NONE` → `ABORTED(NO_PERMISSION)`.
8. `EmbedderLoadException` → `ABORTED(ENGINE_FAILED)`; already upserted batches stay.
9. Active time: while paused, the ETA clock does not advance (`FakeClock` moves, the samples do not); after resuming, the ETA equals that of the same run without the pause.
10. Failure classification as in `code-contracts.md` §1.9: `readImage` throwing `ImageDecodeException` → DECODE, `IOException` → IO, other → UNKNOWN; `embedImage` throwing → EMBED; `CancellationException` from either step is never recorded and ends the run.
11. Mid-run permission loss: `readImage` starts throwing `IOException` and `accessLevel()` becomes `NONE` → `ABORTED(NO_PERMISSION)`, and no failure attempts are recorded for the photos after the loss.
12. The first progress emission already carries the current `FailureLog.skipped().size` (not 0), before any batch finishes.
13. With `RulePauseConditions`, a run paused for THERMAL at CRITICAL does not resume when the status drops to SEVERE, and resumes at MODERATE. (Patch 6.5.)
14. A plan with only removals applies them, reaches DONE and never calls `engine.use`. (Patch 6.6.)
15. A video's frames and its row are written in one `upsertVideo`, after its last frame. (Slices 11+ for 15–24.)
16. A frame within `DEDUPE_MAX_DISTANCE` of the last kept frame is not embedded and counts as done.
17. The first frame is always kept, even when every frame is identical.
18. A partial photo batch is upserted before the first video starts.
19. Cancellation in the middle of a video: no `upsertVideo` for it; earlier videos stay.
20. A pause in the middle of a video: no embeds while paused; after resuming the video completes with all its frames in one `upsertVideo`.
21. Failure classification per `code-contracts.md` §1.9 (video path), including: a later frame failing to decode leaves the video indexed without that frame and increments `framesFailed`; the first frame failing records DECODE.
22. `durationMs <= 0` → DECODE recorded, `open` never called.
23. Progress: `done`/`total` in work units; `kind` switches from PHOTO to VIDEO at the boundary; per-kind counts add up.
24. The reader is closed on success, failure and cancellation.
25. A video that yields zero decodable frames (a fake extractor that never returns a frame) gets one `MediaKind.VIDEO` DECODE failure row at the skip threshold, counts as skipped on the first run, and writes no `video_item` row. (Patch 13.4 C.)
26. A fake extractor that fails mid-way (the first frame decodes, a later one throws) keeps the frames it got, writes one `upsertVideo`, and records no failure. (Patch 13.4 C.)

**U-COORD: `IndexingCoordinator`** (`:data`; 1–11 slice 5, 12–13 slice 6, 14–19 patches 6.4–6.6)

The coordinator's coroutines run on the test scheduler through its `internal` dispatcher constructor. A test that asserts on the fake runner's calls waits for those calls (`CompletableDeferred`), never only for `active` (which is set before the run coroutine reaches the runner) or a real `delay` (patch 7.2).

1. A second trigger while a run is active is dropped.
2. `FIRST_INDEX` while a CPU update is running stops the update at the next batch and then starts.
3. An update plan > 500 photos (`pendingCount()`) requests the service instead of running on CPU.
4. `bulk_index_in_progress` true on app open with no active run → service restart requested.
5. `user_paused` survives a simulated restart.
6. `withIndexingStopped` stops the active run, drops triggers while its block runs, and allows runs again afterwards.
7. AUTO: `ABORTED(ENGINE_FAILED)` on GPU → the run is repeated on CPU and the "Using CPU" flag is set.
8. Cancellation mid-run (scope/service teardown, `cancelActive()`) leaves `bulk_index_in_progress` true.
9. `ABORTED` and `DONE` clear `bulk_index_in_progress`.
10. AUTO: the GPU `ABORTED(ENGINE_FAILED)` does not clear `bulk_index_in_progress` before the CPU retry starts; the flag is cleared only when the retry reaches DONE or ABORTED.
11. A preempted `APP_OPEN`, `PERIODIC` or `RETRY_SKIPPED` update run never sets or clears `bulk_index_in_progress`.
12. Engine at run start (slice 6):
    - A. A GPU run switches a CPU UI preload to GPU before the first embed.
    - B. The GPU switch waits while the CPU preload is still loading.
    - C. A forced-GPU update also switches from the CPU preload.
    - D. Progress reports the embedder's actual backend when it differs from the requested one.
13. Engine at run end (slice 6):
    - A. A GPU run that aborts in DIFFING with a UI user leaves CPU loaded.
    - B. A GPU run that aborts in DIFFING without a UI user unloads the engine.
    - C. Cancelling a GPU run with a UI user leaves CPU loaded.
    - D. Cancelling a GPU run without a UI user releases and unloads the engine.
14. An `APP_OPEN` run with no service, paused for `BATTERY_SAVER`, resumes when the reason clears and reaches DONE. A trigger arriving while it is paused is dropped and logged with its reason. Run start, the pause change and run end are each logged. (Patch 6.4.)
15. A worker-path `PERIODIC` run that reaches PAUSED stops at the next photo boundary. It does not continue, its upserted batches stay, and `bulk_index_in_progress` is unchanged. The boundary photo is never read and gets no `FailureLog` entry; this part is asserted in the `:domain` `RunIndexingTest`. (Patches 6.4, 6.5.)
16. After a worker-path stop for a pause, the coordinator reports no active run, and phase, trigger, backend and progress are all null. The CPU-fallback, escalation-postponed and Samsung-hint flags are kept. (Patch 6.5.)
17. A null-intent service restart with `bulk_index_in_progress` false → `RequestAppOpen`: no service run, and both bulk keys are untouched. (Patch 6.6.)
18. A null-intent restart with the flag true and a stored trigger of `FIRST_INDEX` → the service run resumes as `FIRST_INDEX`; at DONE both bulk keys are cleared. Whether the completion notification is posted is tested in U-NOTIF 1. (Patch 6.6.)
19. Cancellation leaves both `bulk_index_in_progress` and `bulk_index_trigger` set. (Patch 6.6.)
20. `pendingCount()` in work units: 400 photos + 20 one-minute videos (240 units) → escalates to the service; 400 photos alone does not. (Slice 11.)

**U-PAUSE: pause rules** (slice 5; 5–6 patches 6.4–6.5)
1. Thermal ≥ CRITICAL pauses; resumes only at ≤ MODERATE (SEVERE keeps it paused).
2. Battery < 15% and not charging pauses; charging or ≥ 20% resumes.
3. Battery Saver on pauses; off resumes.
4. Two conditions at once: resumes only when both clear; displayed reason follows the priority USER > LOW_BATTERY > BATTERY_SAVER > THERMAL.
5. With no service running and no `start()` call, `PauseSignalState` holds the seeded Battery Saver, battery and thermal values, and a Saver change updates `PauseConditionsImpl.active`. (Patch 6.4.)
6. Hysteresis holds across separate collectors and `first()` calls on the real `PauseConditionsImpl`. After CRITICAL, a new check at SEVERE is still paused and MODERATE clears it. After 14% while not charging, a new check at 17% is still paused, and 20% or charging clears it. (Patch 6.5.)
7. `SetUserPaused` is the one writer: setting true/false persists and a second instance reads the same value; the in-app control and the notification therefore observe the same flow. (Patch 13.5 F.)
8. `toggle()` flips the persisted state; two taps end in the state the observed value reports, never a split state. (Patch 13.5 F.)
9. Racing writes are serialised by the use case: concurrent set/toggle calls complete in one order and the final persisted value is the last write. (Patch 13.5 F.)

**U-UPD: `UpdateWorker` decision** (`:app`, `runUpdate()`, patch 6.6)
1. `pendingCount()` 0 → the run is still requested, so deletion-only plans are applied.
2. More than 500 pending → a `PERIODIC` escalation to the service is requested; no local run.
3. More than 50 pending → the worker goes foreground before the run.

**U-NOTIF: completion notification** (`:app`, `shouldNotifyCompletion()`, patch 6.6)
1. A `FIRST_INDEX` run that reaches DONE posts the notification, including when it was resumed after a process restart.
2. No notification for any other trigger, or for a run that ends ABORTED.
3. The completion copy follows `indexVideos`: off → "X photos…", on → "X photos and videos…" (a single item uses "photo or video"). (Patch 13.4 B.)

**U-DIAG: per-stage timing and pause logging** (patch 5.2, pure parts)
1. The stage accumulator (read + preprocess, embed, upsert) reports the median ms/photo per stage over the last minute from recorded durations; with no samples it reports "-" for every stage.
2. Upsert time is attributed per photo (batch time ÷ photos in the batch) and appears in the minute it was recorded.
3. A pause or resume transition produces exactly one log line with the `PauseReason` and the done/total counts, and no line when the set of reasons did not change.
4. Log lines contain no media IDs, names or paths (only counts, stage times, thermal values and reasons).

### Search (`:domain`, slice 6)

**U-SEARCH: `SearchPhotos`**
1. Name matches first, max 20, newest first; a photo in both lists appears only once (in name matches).
2. Filters apply to name matches as well as semantic results.
3. `dividerIndex` is computed on semantic scores only and never covers name matches.
4. `Similar` input uses the stored vector, makes no embedder call, and excludes the source photo from results.
5. Engine key ≠ index key → `IndexMismatchException`.
6. Year suggestion is returned but not applied.
7. `indexedFraction` = indexed / eligible (`lastEligibleCounts().total(indexVideos)`).
8. Null index metadata → empty result, `indexedFraction` 0.
9. No search-history write in any case.
10. Eligible count 0 → `indexedFraction` 1; with videos off, the total counts the photo part only (patch 13.2, B2).
11. `Similar(video, frameMs)` uses that frame's stored vector, makes no embedder call, and excludes the whole video. (Slice 12 for 11–14.)
12. `Similar(video, null)` uses the first stored frame.
13. Name matches include videos and honour `kinds`.
14. `indexedFraction` counts items.

### Viewer (`:app`, slice 7, pure helpers)

**U-VIEW: paging, details and logging**
1. `visible`: snapshot order kept, missing IDs removed; with nothing missing it equals the snapshot.
2. `visible` keeps `keep` even when it is missing; `keep` = null removes every missing ID.
3. `indexFor`: target present → its index; target missing → the next ID after it in snapshot order; none after → the previous one.
4. `indexFor`: every ID missing (empty visible list) → null; an empty snapshot → null.
5. A snapshot of one ID (the process-death fallback): present → index 0; missing → null.
6. Dimensions: 4000×3000 at orientation 0 or 180 → "4000 × 3000"; at 90 or 270 → "3000 × 4000".
7. Path: `relativePath` "DCIM/Camera/" + name "IMG_1.jpg" → "DCIM/Camera/IMG_1.jpg"; null `relativePath` → the name only; a non-primary volume puts the volume name first.
8. `viewerErrorLine` with a `FileNotFoundException("/storage/emulated/0/DCIM/Camera/IMG_1.jpg: open failed")` contains the class name and the media ID, and contains neither `/storage/`, the file name, nor the message; the same holds for a nested cause.
9. `visible` with a duplicate ID in the snapshot contains it once, at its first position (so pager keys stay unique). (Slice 7 fix.)
10. The snapshot carries kind and frame time per item; a duplicate ID still appears once. (Slice 13 for 10–12.)
11. Time formatting: 0 → "0:00", 83,000 → "1:23", 3,723,000 → "1:02:03". (Built in slice 12 for the grid badge.)
12. `viewerErrorLine` for a player error with a path in its message contains neither the path nor the message.
13. Find similar on a video page uses `ViewerItem.frameMs` when present; a name-match video (`frameMs` null) uses its earliest indexed frame when it has one and is disabled with none. `Similar(video, null)` is never built. (Slice 13; patch 13.2 B4.)
14. Video Info rows: opened without a frame (`openedAtMs` null) → no "Opened at" row, no backend row, "Frames indexed" only when frames exist; with a frame → "Opened at" and the backend row. A photo keeps the backend row and shows no video rows. (Patch 13.1.)
16. First-frame overlay: before `onRenderedFirstFrame` the thumbnail is shown; the indeterminate spinner appears at/after 500 ms; a rendered frame removes both; a page change or release resets it. (Patch 13.3, B7.)
17. Missing vs unplayable: a video player error marks the page unplayable (not missing), "This video can't be played" is shown, Info and Open with stay available, and the one `viewerErrorLine(PLAYER, …)` rule is unchanged; a missing item wins over a stale unplayable flag; a photo is never unplayable. (Patch 13.4 C.)

### Skipped items (`:app`, patch 13.4 C)

**U-SKIP: the shared row rule**
1. Rows carry both kinds; with video indexing off only photo rows are returned, and a video row carries its duration.
2. A failure row whose item is no longer in the catalog is not a row.
3. The Home skipped count (`skippedMediaCount`, fed to the banner) equals the number of rows the Skipped screen builds from the same failure log and catalog.

### Help (`:app`, slice 14.2)

**U-HELP: `helpInitialState`**
1. No deep link: only the first section (`What Hanin does`) is expanded; scroll target 0.
2. `searching-well`: the first section and `Searching well` are expanded; scroll target 1.
3. Deep link to the first section: same as the default.
4. Unknown ID: same as the default (first only, target 0).
5. Section IDs are stable and unique; a link to the last section expands it and targets its index.

**U-PENDING: pending clamp** (`:app`, slice 14.3)
1. Inactive, stored eligible < live indexed → pending 0 (never negative).

### Download (slice 8)

**U-DL: download decisions** (logic extracted to a pure function of part size, response code and headers)
1. No `.part` → request without `Range`.
2. `.part` exists → `Range: bytes=<size>-`; `206` → append; `200` → truncate and restart.
3. `416` or a total size ≠ `SIZE_BYTES` → delete and restart once, then fail.
4. Free space < size + 200 MB → fail before writing.
5. Hash mismatch → delete `.part`, one automatic retry, then fail. The retry sends no `Range`. The install path re-checks the pinned hash as well: a non-pinned part is deleted and the installed model is left untouched (slice 14.3).
6. A mobile-data approval re-enqueues only a download still waiting for its network (`ENQUEUED`); a running, paused, failed or never-started one keeps its state (patch 8.1).
7. A paused download with `.part` bytes offers Resume; a cancelled download with no bytes offers Download; running/waiting offer Pause; failed offers Retry (patch 8.2).
8. An `ENQUEUED` download is labelled "waiting for Wi-Fi" only when no unmetered connection exists and mobile data is not allowed; with the constraint met it says "Resuming…" (patch 8.2).

**U-MODEL: model state**
1. File present with the right size → `READY`; missing or wrong size → `MISSING`; the index is never touched.
2. An import writes its own `.import.part`, which the download path never installs or resumes; only the matching part installs (patch 8.1).
3. A stale import part is removed at app start and after a successful install, never while an import runs (patch 8.2).

**U-IMPORT: model-load state** (`:data` reducer, patch 13.5 E)
1. `IDLE → LOADING` starts a load; a second `start` while `LOADING` is a no-op (null), so a missed recomposition cannot start another import.
2. Progress updates the copied bytes; a successful import goes `LOADING → READY` and shows no progress.
3. A failed import goes `LOADING → FAILED` with its result (the importer only installs after verification, so the previous model is untouched); a retry can start again and reset returns to `IDLE`.

**U-ONB: onboarding state (patch 8.2)**
1. The step derives from persisted access/model plus the saved step: no permission → PHOTOS, model not READY → MODEL, otherwise the saved later step; a lost prerequisite moves back.
2. The five permission states from (access, API level, asked-before, rationale, selected count); API 33 never reports PARTIAL*.
3. A folder toggle persists and survives a reload.
4. The completion message uses the searchable total and the up-to-date wording when nothing new was indexed.

**U-REC: index reconcile (patch 8.2)**
1. Removed photos are pruned; vectors on an unmounted volume are kept.
2. Added or edited photos ask for a run.
3. No change prunes nothing and asks for no run.
4. A revoke purges every vector and failure row.
5. A failed catalog read deletes nothing.

**U-BE: backend choice (patch 8.2)**
1. AUTO: `FIRST_INDEX`/`REINDEX`/service runs → GPU; `APP_OPEN`/`PERIODIC`/`RETRY_SKIPPED` → CPU; forced modes win.
2. A GPU failure falls back to CPU with an explicit reason for that run only; a new run is recomputed from scratch.
3. A result row the catalog cannot open is not surfaced; a reload refreshes rows and drops vanished ones.
4. A result from an excluded folder is not surfaced while its vector remains (patch 8.3).

**U-SEARCH: searchable count (patch 8.3)**
1. `indexed ∩ eligible`: excluded folders and pending removals are not counted; `NONE` access is 0; a failed catalog read returns null.
2. The banner and the completion notification both read the same `SearchableCount`; `completionSummary` is fed from it.
3. The queued-run banner label is visible only while a run holds the slot and a trigger waits.
4. The limited-access banner count is the shared count: 15 selected with 2 excluded → 13; a selection change and an exclusion change recompute (patch 8.4).
15. Photos + videos indexed ∩ eligible; a video in an excluded folder is not counted. (Slice 11; the number continues the `SearchPhotos` list above.)

**U-SEARCH: result tap routing (slice 12.1; rewritten in slice 13, `:app`)**
16. A `ResultItem` tap on a video yields `SearchEffect.NavigateToViewer` like a photo; no external-open effect, and history is still recorded. (Slice 13.)
17. A `ResultItem` tap on a photo yields `SearchEffect.NavigateToViewer` for that id and still records history.
18. The Viewer paging snapshot holds every result item as a `ViewerItem` (kind, `frameMs`; null for name matches) and the tapped item's index is correct in a mixed list. A duplicate ID appears once. (Slice 13.)
19. Find similar is enabled for an indexed photo and for a video result with a `frameMs`; a video name match with at least one indexed frame is enabled using its earliest indexed frame, and disabled only with no frame. The shared rule never builds `Similar(video, null)`. (Slice 13; patch 13.2 B4 supersedes the name-match rule.)

**U-ONB additions (patch 8.3)**
5. The furthest-reached step is persisted: a cold start with a READY model resumes at the persisted step, never at MODEL; a revoked permission or a missing model clamps back; Back never lowers it; completion and reset write 0.
6. The "asked before" flag is written when the permission dialog returns, so a process death while it is open stays `DENIED_CAN_ASK`.
7. Step order `PHOTOS, MODEL, VIDEOS, FOLDERS, NOTIFICATIONS, START`; a persisted step at or below MODEL with a READY model restores to VIDEOS. (Slice 13 for 7–9.)
8. Zero videos in the catalog → VIDEOS is skipped forwards and backwards; `indexVideos` stays false.
9. The choice is persisted on tap; a process death before the tap restores to VIDEOS.
10. Onboarding persistence uses stable string keys, not ordinals or `Enum.name`: every step round-trips through its key; an unknown key restarts at PHOTOS; a legacy Int ordinal (DataStore or `SavedStateHandle`) restarts at PHOTOS. (Patch 13.1.)

**U-REC additions (patch 8.3)**
6. A rescan-like exposure (empty or below half the index) defers the prune on the first pass; a later pass after the confirmation window prunes; a normal pass clears the arm; an empty full-access catalog never prunes.
7. With `indexVideos` on and video access, a video removed from MediaStore is pruned and a new one sets `indexingNeeded`. (Slice 11 for 7–10.)
8. With `indexVideos` on and `videoAccess()` false, no video row is pruned and none requests a run.
9. With `indexVideos` off, leftover video rows are pruned.
10. `NONE` access purges photos and videos.
11. A failure-only ID (an `index_failure` row with no vector) missing from MediaStore is pruned by reconcile. (Slice 12.)
12. With `indexVideos` on and no video access, a video failure-only ID is kept. (Slice 12.)
13. A deleted indexed video: reconcile updates the stored eligible video count and prunes its row/frames; `EligibleCounts.pending` is 0 afterwards. (Patch 13.4 A.)
14. A revoked indexed video (video access lost): the eligible video count drops to 0, the rows are kept per the video rule, and pending is 0. (Patch 13.4 A.)
15. A deleted indexed photo: reconcile updates the eligible photo count and prunes the row; pending is 0. (Patch 13.4 A.)
16. One or more revoked videos leave no orphan rows for them, and the stored scope plus the searchable row count still give pending 0. (Patch 13.4 A.)
17. The shared prune helper deletes the rows (and failure rows) and writes the eligible scope in one call; pending is 0 afterwards. (Patch 13.6 A.)
18. A row dropped outside a run (the search/viewer-style case) leaves pending stale at 1 until `ReconcileIndex` runs; the reconcile writes the current scope and pending returns to 0 without a run. (Patch 13.6 A.)

**U-OBS: foreground MediaStore observer** (`:data` debouncer, patch 13.6 A)
1. A burst of changes schedules one reconcile after the debounce window, not one per notification.
2. `setForeground(false)` cancels a pending reconcile, and changes received while backgrounded are ignored.
3. The reconcile revision advances only after a successful reconcile (the Home screen refreshes from it).

**U-BE additions (patch 8.3)**
4. A `FIRST_INDEX`/`REINDEX` dropped while a run holds the slot is replayed after that run, and the bulk flag is re-armed before the replay so a process death still resumes it.

### Settings (`:domain`, slice 9)

**U-CHANGE: `ChangeModel`**
1. Order: verify model → `resetFor` → `REINDEX` trigger. If verification fails, nothing is reset and `ModelVerificationException` is thrown.
2. Changing tokens updates `visionTokens` only through this path.
3. `resetFor` runs inside `withIndexingStopped`; no upsert with the old token budget happens after it.
4. `engine.unload()` is called before `REINDEX` is requested.

**U-WORK: charging policy** (slice 9.2, pure `:domain` function)
1. Setting off → every trigger runs now.
2. Charging → every trigger runs now.
3. Every trigger, including `FIRST_INDEX`/`REINDEX`, runs at 5 and exactly 100 pending and waits at 101.
4. `FIRST_INDEX`/`REINDEX` pending is all eligible; update pending is new/changed.
5. `indexNow = true` overrides a wait for every trigger type.
6. 90 photos + one 60 s video (12 units) = 102 units → waits; 90 photos alone → runs. (Slice 11.)
7. Background-wait merge compares work units; the waiting label carries items (`waitingItems`, `waitingHasVideos`). (Slice 11.)

**U-WORK: charging wait hand-off** (slice 9.3, coordinator + `chargingWaitMode`)
1. Foreground → `IN_APP`: the coordinator holds the slot, does not schedule background work.
2. Background → `BACKGROUND`: no active run/slot; unique one-shot scheduled with the trigger and pending count; the worker/service path returns.
3. Foreground + pending background work + charging → the one-shot is cancelled and the run starts in the app.
4. **Index now** with pending background work → cancel the one-shot and run immediately; setting stays on.
5. Setting off → cancel pending background work; an in-app wait resumes under the unchanged policy.
6. `withIndexingStopped` → cancels the in-app wait and the background work; `ChangeModel`, Clear index and Delete model all route through it.
7. Bringing the app to the foreground with pending work → the waiting state/banner is exposed.
8. Sending the app to the background during an in-app wait → cancel the in-app wait and schedule the one-shot, releasing the slot.

**U-NOTIF: indexing notification model** (slice 9.5)
1. Running → Pause action (resume=false).
2. User-paused → Resume action (resume=true).
3. Waiting/inactive → no action.
4. Completed/aborted → no action.
5. Completion notification has no actions; progress notification is cancelled at finish.

**U-WORK: queued-run message** (slice 9.4, complete table)
1. Idle → never.
2. Waiting for charger (FULL or PARTIAL) → never; only the waiting line.
3. Running FULL + `FIRST_INDEX`, scope differs → Full library; same scope → hidden.
4. Running FULL + `REINDEX` → Full library.
5. Running PARTIAL + `FIRST_INDEX`, scope differs → neutral; same scope → hidden.
6. Running PARTIAL + `REINDEX` → neutral.
7. Running FULL + update (incl. reselection/exclusion change), scope differs → neutral; same scope → hidden.
8. Running PARTIAL + update, scope differs → neutral; same scope → hidden.
9. Running NONE → hidden.
10. Fresh limited-access first-index repro: active scope PARTIAL/5 + deferred update → hidden.
11. Reselection repro: active scope 5, current 8 → neutral, never "Full library".

**U-WORK: background-wait merge** (slice 9.5)
1. Update arriving while REINDEX waits → REINDEX and the larger pending count.
2. REINDEX arriving while update waits → REINDEX and the larger pending count.
3. Update arriving while FIRST_INDEX waits → FIRST_INDEX.
4. A trigger during a running continuation is deferred, not a cancellation.

**U-WORK: charging worker continuation** (slice 9.4)
1. A run cancelled at the worker budget checkpoints its last complete batch; a second run with the same trigger resumes from that checkpoint.
2. Two executions finish with the same rows and count as one uninterrupted run.
3. Continuation of `REINDEX` does not wipe the index again (only `ChangeModel` resets at the start).
4. `runInWorker` for `FIRST_INDEX`/`REINDEX` does not call `ServiceStarter` (no background FGS start).

**U-ACCESS: app-wide permission re-check** (slice 9.4/9.5)
1. A permission-result re-check with `Changed.indexingNeeded` requests `APP_OPEN` without Home in the composition.
2. `NoChange` / `Unavailable` request nothing (no second run).
3. One activity-resume entry point (`ResumeRecheck`) triggers the re-check; repeated resumes without changes start nothing.

**U-LOAD: model-loading phases** (slice 9.4)
1. `LOADING_MODEL` precedes the first `INDEXING` progress.
2. `PREPARING_GPU` is emitted only when the actual backend is GPU.
3. Loading progress carries done=0; the banner renders its label instead of `Indexing 0 of M`.

**U-FLOOR: minimum score** (slice 9.4/9.5)
1. Mixed text results: only scores ≥ 0.60 remain; 0.5999 is hidden and 0.60 is kept.
2. All below the floor → semantic list empty and no divider; the UI no-match state.
3. Find similar ignores the floor.
4. A video whose best frame scores 0.61 and other frames 0.55 is kept; one whose best frame is 0.59 is hidden. (Slice 12.)

**U-VSET: `SetVideoIndexing`** (`:domain`, slice 13)
1. Off: `deleteAllVideos` and the settings write happen inside `withIndexingStopped`; no trigger requested.
2. On: settings written, then `APP_OPEN` requested.
3. Off while a run is active: the run stops first; no video upsert happens after `deleteAllVideos`.
4. Off after complete indexing: the stored eligible counts are per kind; with photos = 10, videos = 2 and 10 indexed, pending is 2 with videos on and 0 after off, with no indexing run needed. (Patch 13.2, B2.)

**U-PA: limited-access presentation** (slice 9, `:domain`, pure function)
1. `PARTIAL`, N ≥ 1, not dismissed → intro card only (the top scope hint was removed in 9.4).
2. `PARTIAL`, N ≥ 1, dismissed → no top hint.
3. `PARTIAL` on Results: 0 results → empty variant; results → footer.
4. `NONE`, or `PARTIAL` with 0 selected → zero-access state; A–C hidden.
5. `FULL` → no limited-access surfaces.
6. Reset rule: `FULL` or `NONE` (and `PARTIAL` with 0 selected) clears the flag; the next `PARTIAL` shows the intro card again.

### Score overlay and results (`:app`, slice 9.1)

**U-DBG: match-score overlay** (all builds; persisted in `AppSettings.showMatchScores`)
1. `AppSettings.showMatchScores` defaults to `false` and round-trips through DataStore. The overlay is composed only when it is `true`.
2. The numeric label is a pure function: two decimals, locale-independent (a decimal point, never a comma), `null` (a file-name match) → no label. The UI prefixes the resource "Match".
3. Toggle on does not change row order, the divider or the tap target; toggle off composes no label. Benchmark/macrobenchmark setup must start with `showMatchScores = false`, or reset it before measuring, because the setting is persisted.

**Scroll-to-top** (slice 9.1, pure reducer)
1. `resultsRevision` increments on every `SearchStarted` (text, filter change, find similar).
2. `appliedResultsRevision` is set when `SearchSucceeded` applies the result set, and it does not change on a recomposition/re-emission of the same state or on `PhotosReloaded`.
3. The grid scrolls to item 0 only when the applied generation changes; a configuration change or a plain return from the Viewer keeps the position.

---

**U-DUR: duration and range formatting** (`:app`, patch 13.2, B8)
1. Equal bounds → a single value; rounded bounds that land on the same display text collapse too.
2. Both bounds under a minute → "less than a minute", never a range.
3. A real range → one unit on the upper bound ("5–10 minutes", "18–36 minutes"), en dash without spaces.
4. Plural boundaries: 1 vs 2 minutes ("1–2 minutes"), 1 vs 2 hours ("1–2 hours"); a single 1 minute/hour uses the singular resource.
5. Hours+minutes and mixed units keep both sides' own text ("1 hour 30 minutes–2 hours 10 minutes").
6. The seconds form used by the indexing notification rounds each bound to the nearest second and collapses equal rounded bounds to one value; a real range keeps both seconds. (Patch 13.4 D.)

## Eval (dev tools, benchmark build)

**E-1: quality gate** (slice 2). The 200-photo set and its queries (40 in this run, 38 in the spike), through the real preprocessor (1024 px JPEG), on GPU and on CPU. Reports recall@10, MRR, median ms/photo. Pass: recall@10 and MRR within ~1 point of the spike's figures **for the same device and backend**, ms/photo not clearly worse than the spike's (~0.4 s GPU cold).

Spike baselines on the S22 (38 queries): GPU 0.947 / 0.873, CPU 0.954 / 0.892 (recall@10 / MRR). (The S24+ figures, GPU 0.941 / 0.905 and CPU 0.961 / 0.910, are not the baseline for the S22.)

**Passed on LiteRT-LM 0.18.1 (2026-10-24):**

| Backend | Queries | Recall@10 | MRR | Median ms/photo | p95 ms/photo |
|---|---|---|---|---|---|
| S22 GPU | 40 | 0.969 | 0.8875 | 404 | 467 |
| S22 CPU | 40 | 0.952 | 0.903 | 1096 | 1196 |

Note: the query sets differ (40 vs 38), so the comparison is close but not exact. CPU is ~4.7x faster than in the spike (see `spec.md` §3.3).

**E-3: video quality** (before the first release, with E-2). 20 videos with labelled moments, mixed with the 200-photo set. Report recall@10 and MRR for video queries, and how often a video outranks a labelled-relevant photo for photo queries. Decides whether `ScoringConfig` needs a per-kind adjustment (`spec.md` §5.4).

**E-2: calibration** (before the first release, not a slice). Public eval set with labelled relevant results; sweep FLOOR and GAP; check generic, text-in-scene, file-name and query+year queries; CPU-query vs GPU-index ranking; 70 vs 140 tokens.

Eval set format (in `Android/data/io.github.aymanmh.hanin.benchmark/files/eval/` for the benchmark build; without `.benchmark` for debug): `images/` with the photos, and `queries.json`:
```json
[{ "id": 1, "query": "dog on a beach", "relevant": ["20220914_185200", "..."] }]
```
`relevant` holds image file names without extension.

---

## Device checks (human, Galaxy S22)

| ID | Slice | Check | Pass |
|---|---|---|---|
| D-0 | 0 | Debug, benchmark and release APKs install; benchmark installs next to debug | App opens on each |
| D-1 | 2 | Model installed via dev tools; hash verified | "Model OK" in dev tools |
| D-2 | 2 | E-1 quality gate | As in E-1 (**passed 2026-10-24**) |
| D-3 | 3 | Dev tools: write 10k fake vectors, rebuild cache, time a search | Cache rebuild < 2 s, search < 100 ms |
| D-4 | 4 | Dev tools: index the real gallery (a few hundred photos) in the app; edit one photo in the gallery app and re-run | Only the edited photo is re-embedded |
| D-5 | 4 | Revoke photo permission, run index | Aborted, index row count unchanged |
| D-5b | 5.1 | Revoke photo permission part-way through a first index, re-grant, reopen the app | `APP_OPEN` finds the remaining photos; above 500 it escalates to the GPU service and the index completes; no vectors lost |
| D-6 | 5 | **Bulk-index acceptance**: grant `POST_NOTIFICATIONS` manually first; battery setting Unrestricted; first index from the dev tools, screen off, 30+ min, real service; export the per-minute log | **No gap of more than 2 min between log lines** (a start-up line or one restart line may be longer, up to ~95 s); **throughput never stalls** (the done count keeps rising in every minute window, no multi-minute stall); **thermal status stays below CRITICAL**, or the run pauses and resumes at MODERATE; the notification stays up with the count rising. Per-photo time is **expected to wander** between about 650 and 1300 ms in a sawtooth (spike expectation of "one step near minute 6, then flat" no longer applies); this is recorded, not failed. Optional: repeat 10 min without the battery exemption. **Passed 2026-10-24** (47 min, 6091-photo gallery, see `spec.md` A.6) |
| D-6b | 5.2 | **Stage-timing run**: after patch 5.2, a 10-minute GPU first-index run from the dev tools, screen off; export the log | Per-minute lines show read+preprocess, embed and upsert medians; embed is within ~15% of E-1's 404 ms at the same thermal state, or the difference is explained by the other stages. Result decides open item §11.6 (preprocessing size). **Passed 2026-10-25**: cold embed 285–430 ms, plateau ~845 ms; read + preprocess 60–190 ms; upsert ~1 ms; 1024 px stays (`spec.md` A.7) |
| D-6c | 5.2 | **Sustained CPU run**: 10 minutes of CPU indexing (Advanced backend CPU) from the dev tools, screen off | Records median and p95 ms/photo over the 10 minutes; decides the 500-photo escalation threshold (§11.7). No pass/fail, only numbers. **Recorded 2026-10-25**: ~1.1 s/photo screen on, ~6.0 s/photo screen off (steady minute medians 5.95–6.16 s) at thermal 0; 500 stays (`spec.md` A.7) |
| D-7 | 5 | Kill the app process (`adb shell am kill`) mid-index | Resumes; at most one batch redone. **Passed 2026-10-24** (restart line `0/3051` = 6091 − 190 × 16, back within 16 s). **Re-run after patch 6.6 passed 2026-10-25**: start a first index, kill it partway; the run resumes as `FIRST_INDEX` and the completion notification appears at the end. **Re-run with videos in the plan passed 2026-11-04** (at most one batch or one video redone) |
| D-7b | 5.1 | Cancel an active run without DONE/ABORTED (teardown; e.g. stop the service or force-stop the app), then reopen the app | The app-open check restarts the service; `bulk_index_in_progress` was not cleared by the cancellation. **Passed 2026-10-24.** **Re-run after patch 6.6** (pending), because service teardown now cancels only the service's own run |
| D-8 | 5 | Battery Saver on/off; user pause/resume; unplug below 15% (or simulate with `adb shell dumpsys battery`) | Pauses and resumes as specified. **Passed 2026-10-24** (user pause, Battery Saver, 10% pause, 25% resume, service stays foreground while paused). Pauses are not visible in the diagnostics log until patch 5.2. This covered service runs only; D-8b covers app-open runs |
| D-8b | 6.4–6.6 | **Pause outside the service and hysteresis** (benchmark build; export the log after each step): (1) force-stop the app, Battery Saver on, add photos, open the app, then Saver off with the app open; (2) with the app open, Saver on, add photos, return to the app, then Saver off; (3) toggle Saver while the app is in the background, then return to it; (4) with a first index running, `adb shell dumpsys battery unplug`, then `set level` 14, 17 and 20, then `reset` | (1) The run shows `PAUSED(BATTERY_SAVER)`, then resumes and indexes the new photos without restarting the app. (2) The run pauses, then resumes. (3) On return, the pause state matches the current Saver setting. (4) Paused at 14%, still paused at 17%, resumes at 20%. The log shows every trigger, drop and pause change. **Passed 2026-10-25** (all four steps; step 4: paused at 14%, still paused at 17%, resumed at 20%). **Re-run with videos in the plan passed 2026-11-04** |
| D-8c | 6.4–6.6 | **Pause during the last photo or mid-batch** (benchmark build, backend AUTO or CPU, index complete, Saver off, on the charger): (A) take 1 new photo, open the app, screen off at once, within ~2 s `adb shell cmd thermalservice override-status 4`, after 30 s `override-status 2`, then `reset`; (B) same with 3 new photos, forcing status 4 about 7 s in (during the second photo) | (A) The run reaches DONE at `1/1` with the photo saved; no later run at `0/1`. (B) The run resumes and reaches DONE at `3/3`; no run restarts at `0/3` or `0/2`. **Passed 2026-10-25.** **Re-run with videos in the plan passed 2026-11-04.** (Checks a bug seen in an earlier build: a pause after the last photo left the partial batch unsaved and the photo was embedded again) |
| D-9 | 6 | Search the real gallery: specific, typical, generic queries; a file-name query; "query 2023"; find similar; filters | Results and divider look right. Queries during a bulk index wait ~0.65–1.3 s behind the current image on the GPU. **Passed 2026-10-25.** The Battery Saver bugs found during the first run are fixed by patches 6.4–6.6 (verified by D-8b and D-8c) |
| D-10 | 7 | **Viewer** (benchmark build, indexed gallery): (1) open a result from a 50+ result search, swipe through all of them, zoom on several; (2) open a HEIC photo and a very large one (50 MP shot or panorama) and zoom to 100%; (3) with the Viewer open, switch to the gallery app, delete the photo on screen and one a few positions ahead, come back; (4) tap a grid thumbnail whose photo was deleted; (5) open Info on an indexed and on a not-yet-indexed photo; (6) Share, Open with and Find similar from the Viewer; (7) rotate the phone in the Viewer; (8) with the Viewer open, background the app and `adb shell am kill` it, then reopen; (9) export the log and search it for `/storage/` and the deleted file's name; (10) with the Viewer open, (A) set photo access to Don't allow in system settings and return to the app; (B) with limited access, open a selected photo, remove it from the selection in system settings and return | (1) Smooth swiping and zoom, zoom resets per page. (2) Sharp detail at 100% (subsampled); report per format whether subsampling worked or fell back. (3) The current page shows the placeholder; swiping away skips both deleted photos. (4) The grid shows the placeholder thumbnail; tapping it opens on the next valid photo. (5) Date, size, dimensions (rotation-corrected), path, model with tag, token budget, backend, runtime in use; "Not indexed yet" for the other. (6) Chooser opens with the photo; Find similar lands on the search screen with the photo as source and filters reset; disabled on a not-yet-indexed photo. (7) Same photo after rotation. (8) No crash; the Viewer shows that single photo or the search screen. (9) No match. (10A) No crash; the app restarts (revoking kills the process) on the Viewer's "no longer available" screen or the search screen's permission prompt. (10B) The photo counts as missing: placeholder on the current page, not shown again. **Passed 2026-10-25**; subsampling worked for HEIC and the very large photo (no fallback). A first build crashed on opening the Viewer (non-Bundle pager key), fixed before this run |
| D-11 | 8 | Fresh install, no adb: onboarding → download on Wi-Fi → indexing starts | Works; airplane mode only breaks the download |
| D-12 | 8, 13.4 | **Selection narrowing and deletion after indexing** (Android 14+ partial access, videos on): select 10 photos and 2 videos, index to completion. Narrow the selection (revoke one photo and one video) and return; repeat with full access and delete one indexed photo and one video in the gallery app, then return. This is the check that should have caught the stuck pending in 13.4 A: a narrowed selection lowers the eligible set without starting a run. | Index follows the selection; after each narrowing/deletion, Home's `Pending` returns to 0 without a manual run, the searchable/skipped counts drop, and search no longer returns the removed item. Log has no paths |
| D-13 | 9 | Change tokens 70 → 140 → 70 | Index wiped and rebuilt each time; search works meanwhile |
| D-14 | 9 | **Release build check**: R8 build loads the model, embeds a photo and a query, every screen opens | No crash, no missing-class errors |
| D-15 | 9–9.5 | **Limited access** (Android 14+): with 5 photos selected, open the app. Then dismiss the intro card (×) and restart; run a query with no match; tap **Add photos** in the footer; deselect everything; allow all; downgrade to selected photos again; check the Settings row in each state; with full access permanently denied, tap **Allow all**. Queue repro (slice 9.1): with limited access and an indexing run active, grant full access, then exclude a folder; watch the banner. Sheet cases (9.2/9.4): (A) grant FULL, exclude a folder, open Settings → Photo access; (B) in PARTIAL open Settings → Photo access and tap each action, then return; (C) in Settings reselect photos while a run is active and watch Advanced → Index status; (D) Home intro → Allow all → explainer → Open settings → grant all → back to Home. | Intro card; × survives a restart; "No matches in your 5 selected photos" is now reachable via the minimum-score floor; no top "Searching N selected photos · Manage" line; **Add photos** updates the count and the index; zero-access state; no limited-access UI after allowing all; the intro card returns after a downgrade; the Settings subtitle updates immediately and is right in each state; **Allow all** in PARTIAL and NONE-permanent first shows the explainer sheet (Permissions → Photos and videos → Allow all, Open settings, Cancel); NONE-not-permanent shows the normal dialog; reselection in Settings starts indexing while Advanced/Index status is open, and Home already shows the running progress. Queue repro: no "Full library queued" once the run's count already covers the full library minus exclusions. **(A)** FULL shows "All photos" and only a system-settings link; no change-selection or allow-all action. **(B)** **Add or change selected photos** opens the system multi-select every time; **Allow access to all photos** first shows the explainer sheet, then Open settings goes to "Choose Photos and videos → Allow all" (never the selection screen); returning from settings updates the state; **(C)** indexing starts while still on Settings and Advanced shows it running; **(D)** the limited-access UI disappears and indexing starts without visiting Settings. **Passed 2026-11-04** (re-run after slice 10 with the photos-and-videos permission set) |
| D-16 | 9.1 | **Match-score toggle** (debug, benchmark and release): Settings → Advanced → acknowledge the warning → turn on **Show match scores**; run a search; `adb shell am kill`; reopen; turn it off again. Benchmark starts with the toggle off. | Every semantic thumbnail shows "Match N.NN" (two decimals, highest first within the strong group); file-name-only rows show none; the toggle and the labels exist in all three builds; the setting survives the kill; with it off nothing is composed and the layout is unchanged. **Passed 2026-10-27** |
| D-17 | 9.1 | **Results scroll-to-top**: scroll to the bottom of a result list; run a text search; run find similar; run find similar again from a different photo; change a filter; rotate the phone or otherwise recompose without a new result set. | Each new result set shows its first result at the top, whatever the previous scroll position; a configuration change/recomposition of the same result set keeps the position and does not scroll |
| D-18 | 9.2–9.5 | **Charging policy and Home flash** (benchmark build, unplugged unless stated): turn on **Index large batches only while charging**. (1) Add 100 pending photos and trigger an update → it runs immediately. (2) Add 101 → the banner shows "Waiting for charger · 101 photos"; tap **Index now** → it starts (setting stays on). (3) Repeat 101, then plug in → it starts by itself; unplug mid-run → it continues. (4) With 5 selected photos, start a FIRST_INDEX unplugged → runs immediately; with 101+ eligible, a FIRST_INDEX/REINDEX unplugged → waits, plug in → starts. (5) With indexing idle and no results, go Home → Settings → back, then with results, in light and dark mode. (6) 9.3/9.4: add 101+ new photos, trigger an update while unplugged, then close the app; wait for the periodic worker/one-shot to be scheduled; plug in without opening the app. (7) 9.4: with 101+ eligible, trigger a REINDEX unplugged, close the app, then plug in without opening it. (8) 9.5 and 13.5 F: start a service run. (A) From the progress notification tap Pause, then open the app (Home and Advanced → Index status): both must show paused and offer Resume. (B) Resume from the app, then inspect the notification: it must show Pause again. (C) Pause from the notification, background the app, `adb shell am kill`, reopen: the run is still paused and both surfaces agree. (D) Double-tap Pause and Resume quickly on the notification and in the app: progress never runs while the app shows paused and the final state is the same on both. (E) Let a first index finish and inspect the completion notification. | (1) runs at 100; (2) waits at 101 and **Index now** overrides only that run; (3) plug-in starts the waiting run and unplugging does not stop a started run; (4) a 5-photo first index runs immediately unplugged; a 101+ first index/reindex waits and starts on plug-in; (5) the banner/intro/history area below the search bar does not visibly change on the Home ↔ Settings round trip in either theme; (6) nothing indexes and no foreground/preparing notification stays up while unplugged; plugging in starts indexing without opening the app; (7) the reindex completes in the worker with no FGS start error in logcat, and a worker continuation does not wipe again; (8) Pause freezes progress and shows the paused state; Resume continues; completion has no Pause/Resume action and auto-dismisses; after 13.5 F the app and the notification always show the same paused/running state (A–D), including after process death, and a double tap leaves one consistent final state. **Re-run with videos in the plan passed 2026-11-04** (after slice 11; re-run again after slice 13) |
| D-19 | 9.2–9.6 | **Settings/Advanced layout and folder list**: open Settings, then Advanced (acknowledge the warning). Check the index-status section; download/import/delete the model from Advanced; check the Home model-missing banner; return to Settings. With 45+ folders on the device, open Settings → Excluded folders (a screen) in portrait, landscape and with a large system font; scroll to the last folder, toggle it, and press back. Then with the app open, use App info → Clear cache, return and run a query. | Main Settings has photo access, excluded folders, history, storage, retry skipped, Advanced and About, with no model actions; Advanced shows the read-only index status (access, library/indexed/database counts, skipped, pending, state) and the model actions; the Home model-missing banner still offers Download/Import; delete keeps the index and confirms first. The Excluded folders screen scrolls smoothly with no bounce, every one of the 45+ folders can be scrolled to and toggled (including the last), each row shows name and count, back returns to Settings and the subtitle still counts all excluded folders. Every Settings and Advanced row title starts at the same x in portrait, landscape and large font (toggle rows included). Clear cache in App info with the app open → search still works, first query slower, cache rebuilt |
| D-20 | 10 | **Frame extraction** (dev tools "Video frames" panel): 20 videos covering portrait and landscape phone recordings, a 4K HDR (10-bit) clip, a slow-motion clip, a screen recording, a downloaded `webm`/`mkv`, a 1-hour video. Dump the extracted frames and timings, on screen and screen off | Frames upright and not washed out; per-frame extract time recorded (median, p95, screen on and off); keyframe spacing noted; `DEDUPE_MAX_DISTANCE` chosen from the static and moving clips (record the drop rate). No pass/fail for times, only numbers. **Passed 2026-11-04**: `DEDUPE_MAX_DISTANCE = 6` (this is D-20, not D-15), drop rate 18.3% |
| D-21 | 10 | **Files query and permission**: full access, then Android 14+ partial access with 3 photos and 2 videos selected (via **Add or change selected photos**) | The system dialog says "photos and videos"; catalog counts match the gallery app; under partial access exactly the 5 selected items and `videoAccess()` true. If not, switch to the two-query fallback (`runtime-behaviour.md` §4.2) and re-run |
| D-22 | 11 | **First index with videos** (benchmark build, GPU, screen off). Before the run: Developer tools → enable **Index videos** (this also requests a normal update); for a genuine first index, clear the index after enabling and before starting, because onboarding's automatic first index runs with video indexing still off until slice 13. Then start the first index with videos, kill the app mid-video (`am kill`) and reopen. Then, unplugged with the charging setting on, add 90 photos and two 1-minute videos; resume the app several times | Photos finish first, then videos; banner shows both parts; the ETA range holds; after the kill the run resumes with at most the current video redone; the completion notification comes at the end of the video part. The charging banner waits ("N photos and videos"); no video vector is pruned on resume. Export the log and search it for paths and names: none. **Passed 2026-11-04**; average frame drop rate 31% (D-20 test set: 18.3%) |
| D-23 | 12 | **Video search**: specific, typical and generic queries that should hit a moment inside a video; type chip; find similar from a video; name match on `VID_…`; **Show match scores** on | Results and badges look right; the moment shown is within ~1–2 s of the visible content; video tiles show their best-frame score; videos do not crowd out equally relevant photos (else record for E-3). D-3 re-run with 10k photos + 12k frames: rebuild < 4 s, search < 150 ms. **Passed 2026-11-04**; the D-3 re-run figures were not recorded and are carried to slice 13. |
| D-24 | 13 | **Player**: open video results (portrait, landscape, HDR, long), play, swipe away and back, background and return, rotate, delete the video in the gallery app while open, Share/Open with/Find similar/Info; Find similar on a video opened from a name match | Opens paused on the matching frame; plays with sound; one player at a time; no crash; a missing video shows the kind-aware placeholder ("This video is no longer available"); the log has no paths. **Passed 2026-11-05**; the name-match find-similar rule changed in 13.2 (B4) and is re-checked |
| D-25 | 13 | **Onboarding and toggle**: fresh install with videos; choose Include; swipe the app away on the video step and reopen; later turn off (confirm), then on again; repeat with limited access | The estimate shows real counts; the app reopens on the video step; off deletes the video index (storage drops) and hides the type chip; on reindexes videos (charging gate and > 500 escalation as for photos); limited-access copy says "photos and videos". **Passed 2026-11-05**; the estimate was confirmed accurate on device |
| D-26 | 13 | **Player error logging**: open a video in the Viewer, then delete it in the gallery app (or replace the file with an unreadable/corrupt one) so the player fails | The log has exactly one `viewerErrorLine(PLAYER, …)` line (kind, media ID, exception class) and no file path, URI or exception message; a deleted video shows "This video is no longer available", a corrupt one that still exists shows "This video can't be played" (13.4 C); no crash |
| D-27 | 13 | **Long-video first frame**: open a 1 h+ MKV from a semantic result mid-file (not a name match), then repeat with a long MP4; swipe away and back, and background/return | The thumbnail covers the PlayerView and, if the first frame takes longer than ~500 ms, the spinner joins it; the matching frame replaces them without a black PlayerView. No stale thumbnail or frame appears on another page after swiping or release. Note in the report whether the long MP4 behaves the same |
| D-28 | 13.4, 13.6 | **Pending after a deletion or revocation** (13.4 A and 13.6 A; the same scenario as D-12, which is extended): with full access and a completed index, delete one video and one photo in the gallery app and return to the app. Then, with limited access and photos and videos selected, index to completion and revoke one photo and one video. **Split screen, 13.6:** with the app open on Home, delete a photo and then a video from another app while the app stays visible; do not search and do not background it. Repeat with a search result list open, and with the Viewer open on the deleted item. | Each time, Home shows `Pending 0` (no "waiting for the next run" line) without a manual run or backgrounding (split-screen cases: within a few seconds); search no longer returns the removed item; the indexed/excluded counts follow; no video frame rows remain for a deleted video. Export the log and confirm no paths |
| D-29 | 13.4 | **Completion notification copy with videos** (13.4 B): with video indexing on, run a first index to completion and inspect the completion notification; repeat with video indexing off. | On: "X photos and videos are searchable now" (or "1 photo or video…"). Off: "X photos are searchable now". No photo-only wording is left in the progress, paused, aborted or failure notifications |
| D-30 | 13.4 | **Corrupt video** (13.4 C): put a corrupt/truncated video in the gallery (MediaStore still lists it) and index; then open it from a result; finally open Home → skipped. | Indexing reports the video as skipped on the first run (not silently after three runs) and stores no video row; the Skipped screen lists it with a video badge/duration; opening it shows **This video can't be played** (not "no longer available"), with Info and Open with still working and exactly one `viewerErrorLine(PLAYER, …)` with no path/URI/message. A partially decodable video still indexes its good frames |
| D-31 | 13.4 | **Notification ETA under a minute** (13.4 D): add two very short videos (a few seconds each) or otherwise force an ETA range whose bounds round to the same second, and watch the progress notification. | It shows one "About N s left", never "About 1–1 s left"; a real range still shows both seconds |
| D-32 | 13.5 | **Model import loading state** (13.5 E): with the model missing, import a model from onboarding; repeat from the Home model banner and from Settings → Advanced. While it loads, tap the import/download/back/Next/backend controls. Also import a wrong file to force a failure. | The screen shows "Loading model…" in place (progress when bytes are known); every import/download/backend/leave-the-step action is disabled or consumes Back; a second tap does nothing. Success returns to the normal screen; a failure shows the error with a retry and the previous model still works |
| D-33 | 13.5 | **Pause source of truth** (13.5 F): repeat D-18 (8) A–D after the fix; also pause in the app while the notification is not visible, then open the notification shade; resume from the app and re-check the shade. | The app and the notification always show the same state; the notification action flips the observed state, not a private flag; after a double tap or racing actions the final state is consistent and progress follows it |
| D-34 | 14.1 | **Launcher icon and themed icon**: install the release build; view the launcher under circle, squircle and rounded masks (or the launcher's mask setting); enable themed icons and check the monochrome layer | The bowl, halo and dot are centred and inside the safe zone under every mask; the themed icon uses the one-colour bowl and dot, no gradient or halo; no legacy PNG or `roundIcon` |
| D-35 | 14.1 | **Notification icon**: start an indexing run and inspect the status bar and the notification shade | The Hanin small icon (bowl and dot, no halo) appears white/tinted in both; it is not clipped and not the old thumbnail icon |
| D-36 | 14.1 | **Splash**: cold-start the release build from a killed state | The mark appears on `#1F2133`, centred and inside the mask/safe area; no white flash |
| D-37 | 14.1 | **About and onboarding header**: open About from Settings and restart onboarding from the dev tools; repeat in light and dark mode and at the largest system font | Both show the mark, "Hanin" and the subtitle in the app's normal typeface; text wraps and nothing is clipped in either theme |
| D-38 | 14.2 | **Help**: open Help from Settings, from the Help link on About, and from "Not finding it? Search tips" in an empty search result. Check the deep link, collapsing/expanding every card, and the long text in dark mode at the largest system font. | The screen opens from all three entry points; only the first card starts expanded; the Search tips link opens Help with "Searching well" expanded and visible at the top; every card expands and collapses; text wraps without clipping in dark mode and at the largest font |
| D-39 | 14.3 | **1.0.0 release**: after the human runs `./scripts/release.sh 1.0.0`, do a fresh `adb install dist/hanin.apk` (there are no existing users and the applicationId changed); open About; check the launcher label/icon and that no dev tools exist. Pre-release builds for this check must be assembled with `-Psps.versionName=1.0.0 -Psps.versionCode=10000` so they install over the phone's build. | About shows Version 1.0.0 (10000); the launcher label is Hanin; the release APK has no Developer entry and no match-score overlay |
| D-40 | 14.4 | **Settings layout**: open Settings in light and dark mode at the largest system font. | Dividers appear between rows within each of the two groups only; none after the last row of either group or at the top or bottom of the screen; a visible group gap separates the preference rows from Advanced/Help/About; nothing is clipped and there is no doubled divider or extra bottom space |
| D-41 | 14.5.2 | **Palette**: open Search, Viewer, Settings, Advanced, Help, About and onboarding in light and dark mode at the largest system font. Dynamic color is on by default; the fallback scheme changed in code is contrast-checked against the table in the patch report. Assemble the build with `-Psps.versionName=1.0.0 -Psps.versionCode=10000` so it installs over the phone's build. | Text stays legible (≥ 4.5:1), icons and dividers stay visible (≥ 3:1), amber/rose stay accents rather than large surfaces, and nothing clips at the largest font |
| D-42 | 14.5.4 | **Package-move smoke test**: launch the installed build after the rename; let a small indexing run finish; run a search; export/share the log zip; observe the progress and completion notifications. Assemble the build with `-Psps.versionName=1.0.0 -Psps.versionCode=10000` so it installs over the phone's build. | App launches; indexing starts and completes; search returns results; the log zip shares; progress and completion notifications appear; no Hilt/WorkManager/old-class-name crash |
| D-43 | 14.5.5 | **1.0.0 in-place update**: `adb install -r` of the published/built 1.0.0 APK over the 1.0.0 build already on the phone; open About and its repo link; let a scheduled or triggered index run. | Data and index survive, no re-onboarding, search works; scheduled indexing still runs and the stored Worker specs resolve; About shows 1.0.0 (10000); the About repo link opens `https://github.com/aymanmh/hanin`. The version cannot distinguish old from new, so the link and the Worker behaviour are the signal. |

Re-runs with videos on (rev. 4.0): D-7, D-8b, D-8c and D-18 after slice 11 (**all passed 2026-11-04**). Slice 13's device set — D-3 re-run (10k photos plus 12k frames), D-10, D-11, D-14, D-15, D-18, D-24 and D-25 — **all passed 2026-11-05**. The fixes in patches 13.1–13.3 need the short re-check list in the slice report (B1–B7, D-26, D-27); patches 13.4–13.5 add D-28–D-33 and extend D-12/D-18. Patch 13.6 extends D-28 for split-screen deletions while Home, a search or the Viewer is visible.

**Release resource check (aapt2, slice 9.1–9.4):** `aapt2 dump resources app-release.apk` must contain `string/search_match_score`, `string/index_status_title`, `string/settings_model`, `string/banner_more_queued`, `string/allow_all_sheet_title`, `string/banner_loading_model`, `string/banner_preparing_gpu`, `string/app_subtitle` and `string/help_title`; it must not contain any `string/devtools_*`, `string/developer_options_*`, `string/storage_*`, `string/partial_scope_results`, `string/partial_scope_separator`, `string/partial_manage` or `string/partial_sheet_allow_all_hint`.
