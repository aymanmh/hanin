# Semantic Photo Search: specification

Single source of truth for **what** the app does and **why**. Merges `decisions-summary.md` (planning and benchmark spike) and `requirements-summary.md` (design interview, reviews, sustained benchmarks) as of 2026-10-22. Those two documents are now history and should not be given to a coding LLM.

> **Rev. 2 (2026-10-22, after slice 1):** use cases live in `domain` against port interfaces (§5.1); a token-budget change unloads the engine (§5.2) and runs with indexing stopped (§10 rule 2). Details in `code-contracts.md` rev. 2.
>
> **Rev. 2.1 (2026-10-24, after patch 5.1):** the bulk-index flag is cleared only at DONE or ABORTED, never by cancellation (§6.5, §10 rule 14); the 0.18.1 quick check passed (§11, §12, Appendix A.5).

## Document set

| Document | Role |
|---|---|
| `spec.md` (this) | Product, UI, architecture, rules, open items |
| `toolchain-versions.md` | Exact versions, the full `libs.versions.toml`, build-file rules |
| `code-contracts.md` | Kotlin signatures, Room schema, DataStore keys. Normative |
| `runtime-behaviour.md` | Indexing triggers and state machine, pause/resume, MediaStore, model download, manifest |
| `test-plan.md` | Every unit test, eval and device check by ID |
| `AGENTS.md` | Rules for the coding agent (goes in the repository root) |
| `slices/00…09-*.md` | One build slice each, in order: skeleton, domain core, (1a) release signing, embedder, storage, indexing core, background indexing, search UI, viewer, onboarding and model download, settings and release |

The companion documents are more detailed than this one. If one disagrees with `spec.md` in its own area, the companion wins and the disagreement is a bug to report.

---

## 1. Product

- Local-first Android app to search the photos on the phone with natural language, using EmbeddingGemma 2 embeddings computed on the device. **No accounts, no cloud.** The only network use is the one-time model download from Hugging Face.
- Open source, **GPL-3.0**. Distributed as an APK on GitHub releases, installed and updated through Obtainium. Not on Google Play or F-Droid. **Name: Semantic Photo Search.** Application ID: **`io.github.aymanmh.semanticphotosearch`** (permanent).
- Read-only: search and a viewer (swipe, zoom, share, "open with", "find similar"). The app **never edits, moves or deletes** the user's files.

### Phases

| Phase | Scope |
|---|---|
| **1 (this spec)** | Photos |
| 2 | Videos: frames at a fixed interval, near-duplicate frames dropped, timestamps kept so the viewer opens at the matching moment, a cap per video |
| 3 | Documents |

### Not in phase 1
- Videos, documents.
- Photo from the gallery or the live camera as the query.
- LAN indexing (a remote `Embedder` on a desktop running `litert-lm serve`). Only the `Embedder` interface keeps the door open; nothing is built or shown.
- Index export/import.
- Tablet and foldable layouts, translations, dedicated accessibility testing.

---

## 2. Platform

- Kotlin + Jetpack Compose. **minSdk 33, targetSdk 36, compileSdk 37.**
- **Phones only**, arm64-v8a only.
- Test devices: **Galaxy S22** (Snapdragon 8 Gen 1, 8 GB, Android 16; the primary device) and **Galaxy S24+** (Exynos 2400, 12 GB). The Xperia XZ1 Compact was dropped (no GPU support, ~49 h first index).
- Versions and build rules: `toolchain-versions.md` (AGP 9.4.0 with built-in Kotlin, Kotlin 2.4.21, KSP 2.3.12, Gradle 9.8.2, LiteRT-LM 0.18.1).

---

## 3. Model and embedding

### 3.1 Model artifact
- `litert-community/embeddinggemma-2-text-vision-440m-litert-lm`, file `embeddinggemma-2-text-vision-440m.litertlm`. Public, **not gated**.
- Pinned commit `e301f74d5551b0c2641bd5cb4652a76239d5c5f8`; download URL uses `/resolve/<commit>/…`, never `main`.
- **387,710,976 bytes**, SHA-256 `92dcbea108899e5d6e30d919b0744f90d9967e80c67a4ab5503ac16d54f62eb0`.
- Not bundled in the APK. Downloaded on first run (resumable, verified) or imported from a local file. Details: `runtime-behaviour.md` §5.
- The repo has chip-specific variants (Qualcomm, MediaTek, Intel, Tensor); none for the S22's SM8450. The generic file is used everywhere.

### 3.2 Runtime
- **LiteRT-LM only.** llama.cpp worked in the spike (recall@10 0.93) but was ~5x slower on CPU; OpenCL/Vulkan via other runtimes rejected.
- 768-dim output, normalised. Text queries get the prefix `task: search result | query: `; images get none.
- `computeEmbedding()` is thread-safe; calls still run one at a time on the accelerator. Engine initialisation never runs on the main thread.
- One image per call. LiteRT-LM's input list is the parts of a single input, not a batch.

### 3.3 Backends
- **GPU for the bulk index, CPU for text queries and small updates.** CPU image embedding is ~13x slower than GPU on the S22 (~5.1 s vs ~0.4–0.7 s), so a CPU-only design was rejected.
- Text query embedding on the S22: GPU 61 ms, CPU 98 ms median. Search-as-you-type is fine on CPU.
- GPU and CPU vectors of the same image agree closely (cosine mean 0.989, min 0.96). One index may mix both; every vector records its backend.
- Load time: GPU 8–21 s (the compiled-shader cache in `cacheDir` helps), CPU 0.4–7 s.

### 3.4 Vision tokens
- **Default 70**; 140 available under Advanced. 70 vs 140: ~2 points lower recall at about half the time. 70 misses some queries about small text in a scene (e.g. "photo that has a poster for xxx").

### 3.5 Image preprocessing
Every photo goes through one preprocessor before any embedder: `ImageDecoder` (HEIC/HEIF, EXIF rotation), downsampled to a **1024 px long side**, re-encoded as **JPEG q90**. Every embedder, local or a future remote one, receives these bytes. The spike used 512 px PNGs; the 0.18.1 quick check (§12) confirms 1024 px JPEG keeps recall and speed.

---

## 4. UI

### 4.1 Global
- Material 3 with dynamic color, fallback palette.
- Search-centric shell, no navigation bar; Settings via a top-bar icon. Navigation 3.
- Both orientations, adaptive grid columns.
- English only, all strings in resources (translation-ready). Material accessibility defaults.
- Search works on a partial index (including during the first bulk index) with an "X% indexed" notice. Indexing runs newest first, so recent photos become searchable first.
- Android 14+ "selected photos only": persistent banner "Only N photos are searchable" with **Select more** / **Grant full access**.

### 4.2 Onboarding
1. Photo permission.
2. Model download. States plainly that this download from Hugging Face is the app's only network use.
   - Wi-Fi by default; asks before using mobile data, showing the size.
   - Resumable, with SHA-256 check. Import from a local file as an alternative.
3. Optional excluded-folders step: folders with photo counts, nothing excluded by default, Skip allowed.
4. Notification permission and battery-optimization exemption. If the exemption is declined, ask again in context later when updates are being delayed.
5. Start indexing. **No live benchmark.** The ETA is a range until the rate has stabilised, then a single rolling estimate (§6.6). On the S22 the first display is "about 1–2 h" for 10k photos, not "1.1 h".

### 4.3 Home
- Search bar with search-as-you-type.
- Hint text ("Describe a photo…") plus recent text searches (newest first, max 20). Delete one, or clear all. "Find similar" searches are not stored. History on by default, toggle in Settings.
- **No photo grid on Home.** (The original plan had a "recent grid"; dropped for the search-centric shell. The system gallery already does that.)
- Collapsible indexing banner: progress, ETA or pause reason. Expanded, it shows the status details (there is no separate Status screen):
  - indexed / pending / skipped / excluded counts
  - backend and speed
  - current thermal state (a warm phone starts slower)
  - pause/resume
  - "N photos skipped": tap for a plain list

### 4.4 Results
- Grid of the top 100, **relevance order only** (no date sort).
- Filters as chips under the search bar:
  - Date: presets (last 7 days, last 30 days, this year, last year) plus a custom range.
  - Folders: multi-select bottom sheet with counts.
- **Year chip**: if the query contains a standalone 4-digit year (1900–2099), suggest "Filter to 2023?". Tapping removes the year from the query and applies the date filter. Years only, no month names.
- **File-name matches** above the semantic results, with a small "file name" label. Max 20, newest first. Rules in §5.5.
- **Weak-match divider**: a "Less relevant" line, with dimmed items below it. Rule in §5.4. One tier only; never hides anything. The top semantic result and file-name matches are always above it. No "no strong matches" message (accepted trade-off).
- Long-press enters multi-select: Share, Open with.
- "Find similar" in each photo's menu reuses this screen, with the source photo as a thumbnail chip in the search bar; filters apply. Disabled for photos not yet indexed.
- **Filter persistence**: filters stay while the user edits or retypes the query. They reset on: back to Home, clearing with ×, tapping a recent search, or starting "find similar".

### 4.5 Viewer
- Swipe through the current result list. Zoom (subsampled), Share, Open with, Find similar.
- Info panel: date, size, dimensions, path, and index details (model, backend, token budget, runtime version).
- Missing or deleted files: placeholder, skipped when swiping.

### 4.6 Notifications
- Bulk-index progress with ETA and pause reason. Completion notification when the first index finishes. Auto-pauses shown in the notification and the banner. Channels: `runtime-behaviour.md` §6.3.

### 4.7 Settings
- Excluded folders.
- Search history: toggle, clear.
- Storage used (model, index).
- Clear index. Delete or replace the model. Retry skipped photos.
- **Advanced**, behind a clear warning:
  - Updates only while charging (default on).
  - Backend: Auto / GPU / CPU. Auto = GPU for the bulk index, CPU otherwise.
  - Quality: 70 / 140 vision tokens (default 70). Changing it wipes and rebuilds the index; 140 roughly doubles the time (~4 h per 10k photos on the S22, estimated) and helps with small text in scenes. The warning says so.
- No LAN settings. No in-app update check (Obtainium handles updates).

### 4.8 About
- Version, GPL-3.0 notice, third-party licenses, model license notice, GitHub link.
  - Model license: **Apache License 2.0** (confirmed 2026-10-22 on both `google/embeddinggemma-2` and the LiteRT-LM bundle repo; Google's text: https://gemma.ai/resources/apache-2/). About shows "EmbeddingGemma 2 by Google, licensed under the Apache License 2.0" with the full license text. The app does not modify or redistribute the model (it downloads it from Hugging Face), so no NOTICE or change marking applies; the notice is shown as a courtesy and for clarity.
- **Export logs.**

---

## 5. Architecture

### 5.1 Modules
| Module | Contents |
|---|---|
| `domain` | Pure Kotlin. `Embedder` and repository interfaces, the port interfaces the use cases need (`code-contracts.md` §1.5a), the use cases themselves (implemented here against those interfaces), the pure search and indexing logic. Its own image type (`EncodedImage`); no `Bitmap` |
| `embedding-litert` | The LiteRT-LM `Embedder` and the model artifact config |
| `data` | MediaStore, preprocessor, Room, vector store and search cache, indexing coordinator, model download; implementations of the domain interfaces |
| `app` | All screens (as packages), Hilt wiring, the foreground service, workers |

No convention plugins at 4 modules. Presentation is MVVM: one immutable `UiState` StateFlow per ViewModel, one-off effects through a channel. Signatures: `code-contracts.md`.

### 5.2 Model engine
- **One engine loaded at a time**, owned by a single class (`ModelEngine`) that tracks who uses it (UI, indexer).
- Embed calls may run concurrently. Loading, switching and closing are exclusive and wait for calls in flight.
- During the bulk index the **GPU engine also serves search queries**; a query waits behind at most the current image (~0.4 s cold, ~0.8 s throttled). At the end: switch to CPU if the UI is in use, else unload. Unloading GPU frees ~700 MB of graphics memory.
- The CPU engine loads on app open and is released when the app goes to the background, unless indexing is running.
- Each load reads the current token budget. A token-budget change unloads the engine, so the next load uses the new budget.
- Service and workers run in the app's own process, so one engine is shared.

### 5.3 Vector store
- Room, one row per photo: media ID, volume, 768-dim **float16** vector (~1.5 KB), **backend**, `generation_modified`, date taken, folder (bucket), display name. Schema: `code-contracts.md` §3.
- One index metadata row: model, runtime, quantization, token budget, dims. Its key must match the loaded embedder's descriptor at query time; otherwise search is refused. The first indexing run creates the row; an indexing run whose key differs aborts.
- In-memory cache: vector matrix plus tokenized file names, date and folder (~31 MB per 10k photos). Brute-force cosine (fine below ~100k photos).
  - Index changes mark it stale; the next search rebuilds it. During the bulk index, at most once every **~20 s**. The old copy serves searches during the rebuild.
- **Model change** (token budget): verify the new model → in one transaction wipe the vectors and update the metadata row → reindex. Search works on the partial index meanwhile.
- Not backed up (the app has backup off entirely).

### 5.4 Scoring and the weak-match divider
Scores are cosine similarities. Observed with 70 tokens on the private eval set:

| Query type | Best score | Shape |
|---|---|---|
| Very specific | 0.8x to late 0.7x | Cliff after the first result (0.8 → 0.65, 0.728 → 0.66) |
| Typical (most) | ~0.70 | Smooth slide (0.7x, 0.6x, 0.5x) |
| Generic ("traffic") | 0.66–0.69 | Relevant results below 0.70 |

Below ~0.69 relevance falls steadily (except the top hit); below 0.64 it is much lower; below 0.60 it is irrelevant.

- **Rule:** `divider = max(FLOOR, best − GAP)`. Starting values **FLOOR 0.64, GAP 0.09** (calibrate in 0.08–0.10).
  - Specific, best 0.82 → line near 0.73 (catches the cliff). Typical, best 0.70 → 0.64. Generic, best 0.69 → 0.64, so 0.66–0.69 stay above.
  - Known gap: in the 0.728 → 0.66 cliff case the 0.66 result stays undimmed. Accepted.
- **Per-model config, not constants**, keyed by the index key (model, runtime, quantization, tokens, dims).
- Mixed GPU/CPU vectors move scores by ±0.01–0.02; no threshold should sit on a knife edge.

### 5.5 Search pipeline
1. Query arrives, debounced ~200 ms.
2. Year-chip detection (suggestion only).
3. Filters (date, folders) become an ID mask over the cache. **Filters apply before ranking.**
4. Brute-force cosine over the masked set; top 100.
5. File-name matches: query and names split on `_ - .` and whitespace, lowercased, extension dropped (for the query, only a trailing image extension such as `.jpg`). **Every** query word must equal a file-name word (so "2023" doesn't match `20230712`). Filters apply. Newest first, max 20.
6. Merge: name matches first, then semantic results, de-duplicated. Name matches are exempt from the divider.
7. Divider from the config for the loaded index; the top semantic result is exempt.

"Find similar" uses the stored vector of the source photo (no embedder call) and leaves the source photo out of the results.

---

## 6. Indexing

Mechanics (triggers, state machine, pause rules, MediaStore query, wipe guards): **`runtime-behaviour.md`**. The rules below are the ones that matter for correctness.

### 6.1 What gets indexed
- Every photo MediaStore returns (JPEG, PNG, WebP, HEIC/HEIF, AVIF, GIF first frame), minus user-excluded folders. RAW/DNG excluded in phase 1. Android 14+ partial access is supported.

### 6.2 Diff each run (no queue table)
- eligible = MediaStore − excluded folders; to index = eligible − indexed − skipped; to remove = indexed − eligible; edited = higher `generation_modified`.
- Computed once per run, newest first; writes are idempotent; checkpoint every 16 photos.
- **Change signal is `GENERATION_MODIFIED` only**, never `DATE_MODIFIED`. No content observer.

### 6.3 Never wipe the index by accident
- Missing permission or a failed MediaStore query → abort the run; nothing is deleted.
- An empty result with full access → treated as a failure. With partial access, empty is legitimate and removals go ahead.
- Vectors on unmounted volumes (SD card out) are kept.
- A diff that would remove > 30% and > 500 photos is confirmed by a second run before applying (not under partial access, where the selection defines what is eligible).

### 6.4 Failures
- A failure table counts attempts; after **3** a photo is skipped. It is retried when its `generation_modified` changes, on a reindex, or via "Retry skipped".

### 6.5 First bulk index
- `specialUse` foreground service (the `dataSync`/`mediaProcessing` types have a 6-hour cap on Android 15+), partial wake lock, battery-optimization exemption. `START_STICKY`; an interrupted run resumes on the next app open. The persisted "bulk index in progress" flag is cleared only when a run reaches DONE or ABORTED, never by cancellation (service teardown, force-stop, process death), so an interrupted run is always restarted.
- **Expected duration (S22, GPU, 70 tokens, 10k photos): ~1.1 h cold, ~2 h sustained.** The phone drops to about half speed after ~6 minutes and then holds steady; the app adds no throttling of its own.

### 6.6 ETA
- After ~20 photos, show a range from the measured rate up to 2x slower ("about 1–2 h").
- After ~10 minutes, switch to a single estimate from the rate over the last ~5 minutes; keep recomputing.
- Times are active indexing time: paused time counts toward neither the elapsed time nor the rate.

### 6.7 Auto-pause
- Thermal status **CRITICAL** (resume at MODERATE or lower), battery < 15% while not charging, Battery Saver on, or the user. The service stays alive while paused.
- The S22 never went above status 2 in 30 minutes, so the thermal pause is a safety net. Thermal status does not predict speed.

### 6.8 Updates
- On app open, plus a periodic WorkManager job (every 6 h; charging + idle by default), on CPU.
- More than 50 photos → the worker goes foreground. **More than 500 → hand over to the GPU foreground service.**
- One run at a time; extra triggers are dropped.
- Photos deleted between runs may briefly appear in results; the UI tolerates missing files.
- **Samsung:** detect delayed updates and point the user to battery "Unrestricted" and the Sleeping-apps lists (dontkillmyapp.com).

---

## 7. Diagnostics and privacy

- Timber with a rotating file log, exportable from About.
- **Never log** photo content, queries, file paths or file names.
- During bulk indexing, log per-minute median ms/photo, thermal status and thermal headroom (`PowerManager.getThermalHeadroom()`). Battery temperature is too coarse to rely on.
- No analytics, no crash reporting service, no network besides the model download.

---

## 8. Toolchain and release

### 8.1 Environment and build
- Built locally on the Ubuntu 26 host with Android Studio. **No container, no CI.** Reproducibility comes from the Gradle wrapper and the pinned catalog.
- Gradle Kotlin DSL + `libs.versions.toml`.
- Variants:
  - **debug**.
  - **release**: R8 code and resource shrinking; keep rules for LiteRT-LM.
  - **benchmark**: release-like, debug-signed, `.benchmark` application ID suffix so it installs next to release.
- Libraries: Hilt, Navigation 3, Room (platform SQLite), DataStore, WorkManager, Coil 3, Telephoto, OkHttp, Coroutines/Flow, LiteRT-LM, Timber. Nothing else without a spec change.

### 8.2 Quality
- Spotless with ktlint, GPL license headers on every source file.
- Android Lint runs but does not fail the build. No detekt.
- **JVM unit tests only.** Room DAO tests use the bundled SQLite driver as a test-only dependency. One aggregate `check` task; run before merging anything big, and by the release script.

### 8.3 Release
- Local script, in order: `check` → `assembleRelease` → sign with the local keystore → `apksigner verify` → tag `vX.Y.Z` and push → `gh release create` with a **stable APK asset name** plus its SHA-256. The tag comes last.
- `versionName` from the tag; `versionCode` computed and always increasing.
- Same signing key forever. **The keystore is backed up offline**; losing it means Obtainium users can never update.
- Dependencies updated manually.

---

## 9. Quality evaluation

- Metrics: **recall@10** and **MRR**.
- Private set: 200 photos, 38 queries (done; spike results in Appendix A).
- Public, openly licensed set: **needed before the first release**. Must include generic queries ("traffic"), text-in-scene, file-name and "query + year" queries, with relevant results labelled per query.
- Used for: divider calibration (FLOOR, GAP), the name-match cap, the cache reload interval, CPU-query vs GPU-index ranking, and 70 vs 140 tokens.

---

## 10. Rules that must hold

1. Never bulk-delete vectors from a failed, empty (full access) or partial MediaStore read; never delete vectors of unmounted volumes (§6.3).
2. Model change order: verify the model, then wipe and update metadata in one transaction, then reindex. Indexing is stopped for the duration; a crash midway is recovered through the index-mismatch "Rebuild index" path.
3. The loaded embedder's index key must match the index metadata, or search is refused.
4. The model URL is pinned to a commit; the file is checked against size and SHA-256.
5. Every vector records its backend (lets mixed-backend issues be measured or purged).
6. Divider thresholds belong to one index key; another model, runtime or token budget needs recalibration.
7. `domain` has no Android dependencies and no `Bitmap`.
8. One change signal: `generation_modified`.
9. "Find similar" is disabled for photos not yet indexed; missing files are handled in grid and Viewer.
10. One owner for the engine lifecycle; services and workers in the app's own process.
11. Merge rules: de-duplicate, filters apply to name matches, divider uses semantic scores only.
12. No paths, names or queries in logs.
13. No network use except the model download.
14. `bulk_index_in_progress` is cleared only at DONE or ABORTED, never by cancellation (`runtime-behaviour.md` §2).

### Accepted risks
- Battery drain of a ~2 h GPU index on battery is unmeasured; the 15% auto-pause is the guard.
- Checks run manually and rarely.
- The cliff case of the divider (§5.4).

---

## 11. Open items

1. ~~App name and application ID~~ Resolved: Semantic Photo Search, `io.github.aymanmh.semanticphotosearch`.
2. **Public evaluation set** and the calibration it enables (§9). The starting values ship as config defaults.
3. ~~Base-model license~~ Resolved: Apache-2.0 (§4.8).
4. ~~0.18.1 quick check~~ Resolved: passed on the S22 (E-1, 2026-10-24); numbers in Appendix A.5.
5. **Device acceptance test** (§12): D-6, D-7, D-7b and D-8, now that the indexing service exists (slice 5).

---

## 12. Acceptance checks on the device

- **LiteRT-LM 0.18.1 quick check (before building on it):** on the S22, load GPU and CPU, embed the 200-photo eval set through the real preprocessor (1024 px JPEG) and the 38 queries. Recall@10 and MRR within ~1 point of the spike, ms/photo not clearly worse. Also confirm the downloaded model file matches the pinned SHA-256.
- **Bulk-index acceptance:** the first index run from the app on the S22, screen off, 30+ minutes, with the real foreground service and wake lock. Passes if per-photo time is steady (allowing the ~6-minute thermal step), pauses behave, and there are no multi-minute gaps.
- **Interrupted-run checks:** a process kill (D-7) and a force-stop or service stop (D-7b) mid-index both lead to the run being restarted on the next app open, with at most one batch redone.
- **Release build check:** the R8 build loads the model, embeds one photo and one query, and every screen opens.

---

## Appendix A. Benchmark data

### A.1 Spike (70 tokens, release build, 200 photos, 38 queries)
| Device | Backend | Per image | 10k photos | Recall@10 | MRR |
|---|---|---|---|---|---|
| S22 | LiteRT GPU | 0.38 s (cold) | ~1.1 h cold, **~2 h sustained** | — | — |
| S22 | LiteRT CPU | ~5.1 s | ~14 h | 0.961 | 0.910 |
| S24+ | LiteRT GPU | 0.34 s (10 min) | ~1 h | 0.941 | 0.905 |
| S24+ | LiteRT CPU | 0.85 s | ~2.4 h | 0.961 | 0.910 |
| S22 | llama.cpp CPU Q4 (reference) | 4.7 s | ~13 h | 0.932 | 0.932 |
| XZ1 | LiteRT CPU (140 tokens, debug) | 17.5 s | ~49 h | — | — |

- LiteRT CPU results are identical on Snapdragon and Exynos.
- The S24+ GPU reached thermal status 3 (~45 °C) after ~7 min without slowing down (10-minute run only).

### A.2 Sustained S22 runs (screen off)
Conditions: USB-connected for adb (slow charge), thin case, desk, battery-optimization exemption only (no foreground service or wake lock). Not covered: fast charging, warm room, on battery, runs over 30 minutes.

| Run | Images | Median | p95 | Notes |
|---|---|---|---|---|
| GPU, 10 min | 1364 | 392 ms | 647 ms | Slowdown begins near the end |
| GPU, 30 min | 2898 | 706 ms | 763 ms | Step down at ~6 min |
| CPU, 10 min | 114 | 5107 ms | 5763 ms | +1.3 °C |

GPU 30-minute run by 3-minute window: 0–3 min 382 ms (2.6/s), 3–6 min 405 ms (2.35/s), 6–9 min 715 ms (1.5/s), 9–30 min 711–734 ms flat (1.37/s).

- The step happens when thermal status first reaches 2 and persists after it falls back to 1.
- Battery temperature peaked at 38 °C; status never exceeded 2.
- File reading 2–5 ms per image.
- Memory: GPU ~1.1 GB PSS (~690 MB graphics), CPU ~740 MB. Load: GPU ~12 s, CPU ~6.9 s.

### A.3 Query-to-image top-1 scores by backend
| Query | CPU → GPU | GPU → GPU | CPU → CPU |
|---|---|---|---|
| 1 | 0.728485 | 0.739193 | 0.720064 |
| 2 | 0.755388 | 0.761383 | 0.762418 |
| 4 | 0.746426 | 0.750677 | 0.745693 |
| 37 | 0.700233 | 0.70594 | 0.704947 |

### A.4 Harness notes
- In the benchmark's `result.json`, `summary` is actually the post-run measurement and `post_sustained` repeats it; per-minute analysis needs `timings.csv`. `vectors` was null (speed only).
- The pre-flight thermal line was unreliable on one run.

---

### A.5 LiteRT-LM 0.18.1 quality gate (E-1, S22, 1024 px JPEG)
Passed on 2026-10-24: recall@10 and MRR within ~1 point of the spike, ms/photo not clearly worse (gate in `test-plan.md` E-1). The per-backend figures (recall@10, MRR, median and p95 ms/photo) are in the `results-<backend>-<timestamp>.json` files the eval panel wrote; copy them into this table.

| Backend | Recall@10 | MRR | Median ms/photo | p95 ms/photo |
|---|---|---|---|---|
| S22 GPU | _fill in_ | _fill in_ | _fill in_ | _fill in_ |
| S22 CPU | _fill in_ | _fill in_ | _fill in_ | _fill in_ |

---

## Appendix B. Decision log

| Topic | Considered | Decided | Why |
|---|---|---|---|
| Runtime | LiteRT-LM, llama.cpp, OpenCL/Vulkan runtimes | LiteRT-LM only | Fastest; llama.cpp ~5x slower on CPU |
| Backends | CPU-only | GPU bulk, CPU queries/updates | CPU ~13x slower per image |
| Keyword search | FTS5 on names and dates | In-memory whole-word name matching + year chip | Simpler; dates handled by filters |
| Model change | Background rebuild + atomic swap | Verify → wipe → reindex | Simpler; partial index is searchable |
| Vector tags | All descriptor fields per vector | Metadata row + per-vector backend | Only backend varies per vector |
| Update triggers | MediaStore content observer | App open + periodic | Diff is cheap; observer adds complexity |
| CI | GitHub Actions | None | One developer, local builds |
| Home | Recent photo grid | Search bar, recent searches, banner | Search-centric; the gallery app shows recent photos |
| Status screen | Separate screen | Expandable banner | Fewer screens |
| ETA | Live benchmark, rate after ~20 photos | Range, then rolling (active time) | Cold rate is ~1.8x too optimistic |
| Thermal | Cooldown gaps, pause at SEVERE | Pause at CRITICAL only | The phone throttles itself |
| Divider | Fixed gap / absolute cut-off / two tiers | `max(floor, best − gap)`, one tier | Works for specific, typical and generic queries |
| Image input | Pixels, batched calls | JPEG bytes, one per call | How LiteRT-LM actually works |
| Emulator | x86_64 debug ABI | arm64 only | Real phones only |
| Devices | S22, S24+, XZ1 | S22, S24+ | XZ1 too slow |
| Backup | Exclude index only | Backup off | Nothing worth restoring |
| Bulk flag | Cleared on any run end | Cleared only at DONE or ABORTED | Cancellation (teardown, force-stop) must leave the run restartable (patch 5.1) |
| Use-case location | Bodies in `data` | `domain`, against port interfaces | Pure, testable with fakes; no use case reaches into Android code (decided after slice 1) |
