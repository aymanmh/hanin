# Hanin: specification

Single source of truth for **what** the app does and **why**. Merges `decisions-summary.md` (planning and benchmark spike) and `requirements-summary.md` (design interview, reviews, sustained benchmarks) as of 2026-10-22. Those two documents are now history and should not be given to a coding LLM.

> **Rev. 5.0 (2026-11-07, slice 14):** the app was renamed from "Semantic Photo Search" to **Hanin**, subtitle "Find photos and videos by describing them". The user-facing name, launcher label, icon, About/onboarding header and documentation change; the Kotlin package and namespace stay `io.github.aymanmh.semanticphotosearch`, while `applicationId` becomes `io.github.aymanmh.hanin`. A development phone that had the old app must uninstall it and index once again (no public installs). New decision-log entries for the rename and the new ID. Help screen and 1.0.0 release are part of the same slice.
>

> **Rev. 5.2 (2026-11-07, slice 14.5.4):** the Kotlin package and namespace move to `io.github.aymanmh.hanin` to match the application ID; the application ID, keystore/alias and benchmark ID are unchanged. The three WorkManager workers keep their pre-move fully-qualified class names so a stored work spec still resolves after an in-place update. See the decision log.
>
> **Rev. 2 (2026-10-22, after slice 1):** use cases live in `domain` against port interfaces (§5.1); a token-budget change unloads the engine (§5.2) and runs with indexing stopped (§10 rule 2). Details in `code-contracts.md` rev. 2.
>
> **Rev. 2.1 (2026-10-24, after patch 5.1):** the bulk-index flag is cleared only at DONE or ABORTED, never by cancellation (§6.5, §10 rule 14); the 0.18.1 quick check passed (§11, §12, Appendix A.5).
>
> **Rev. 2.5 (2026-10-24, after the slice 5 device checks):** D-6, D-7, D-7b, D-8 verified. Measured figures replace estimates: the first index on the S22 runs at about 650 ms/photo at the start and about 0.9 s on average, so ~2.5 h per 10k photos (§4.2, §6.5); a UI query on the GPU waits ~0.65–1.3 s behind an image (§5.2); the 0.18.1 CPU is ~4.7x faster than in the spike, so the "CPU ~13x slower" rationale is superseded (§3.3). Appendix A.1 gains the S22 quality baselines, A.5 is filled in, A.6 records the D-6 run. Open: where the extra ~250 ms/photo goes (patch 5.2, `slices/05-2-diagnostics-patch.md`) and sustained CPU speed (§11).
>
> **Rev. 2.6 (2026-10-24, slice 6 and patches 6.1–6.3):** Home and Results are one screen (§4.3); Open with is single-photo and a year-only query shows no year chip (§4.4); banner counts defined (§4.3); the UI engine preload, the switch to GPU at the start of a GPU run and the engine cleanup at every run end (§5.2); only the 70-token index key is calibrated (§5.4). D-6c runs through a dev-tools backend selector until slice 9 (§11).
>
> **Rev. 2.7 (2026-10-25, patches 6.4–6.6, after D-9):**
> - Pause signals and the pause state belong to the whole process (§6.7). App-open runs pause in place; worker runs stop and resume on the next trigger.
> - An interrupted bulk run resumes with its original trigger (§6.5).
> - Periodic runs also apply removals (§6.8).
> - Triggers and pause changes are logged (§7).
> - New rules 15–16 (§10). D-8b is open and D-7/D-7b are to be re-run (§11, §12).
>
> **Rev. 3.0 (2026-10-25, slices 5–6 closed):** D-7 re-run, D-8b and D-9 passed (§11 item 9, §12). Only the D-7b re-run remains from slices 5–6. Next: slice 7.
>
> **Rev. 2.9 (2026-10-25, D-6b and D-6c):** Appendix A.7 records both runs. Open items 6, 7 and 8 closed: decode is 15–20% of the per-photo time (1024 px stays), the GPU slowdown is in the embed call, and CPU speed depends on the screen (~1.1 s on, ~5–6 s off), so the 500-photo escalation stays and §3.3 is corrected. Thermal pause and resume were exercised with a forced thermal status. D-8b step 4 and the new D-8c passed.
>
> **Rev. 2.8 (2026-10-25, slice 7 planning):** Viewer details (§4.5): snapshot of the results, runtime version in use (not stored), missing-file checks on open and resume, error logging without messages. Two decision-log entries.
>
> **Rev. 3.1 (2026-10-25, slice 7 closed):** D-10 passed. The Viewer's top bar has no title (§4.5, patch 7.1). Patch 7.2 fixed a race in the coordinator tests (test-only). Three decision-log entries: Viewer title, Compose keys, deterministic coroutine tests. Next: slice 8.
>
> **Rev. 3.3 (2026-10-27, slice 9.5):** notification Pause/Resume follows the real run state; completion has no actions and auto-dismisses; Excluded folders is a screen; minimum score 0.60; activity-resume re-check; background-wait merge rules.
>
> **Rev. 3.2 (2026-10-27, slice 9.4):** one size-based charging rule (all triggers wait only above 100 pending, §4.7); minimum score 0.58 and the reachable no-match state (§5.4); the top "Searching N selected photos · Manage" line is removed; the allow-all explainer sheet; model-loading phases; the queued-line table; app-wide access re-check; worker continuation for `index_when_charging`.
>
> **Rev. 4.0 (2026-11-04, phase 2: videos):** videos are in v1, optional and chosen in onboarding (§1, §4.2). Frames every 5 s, at most 30 per video, near-duplicates dropped by dHash before embedding (§3.5, §6.1). One run and one plan: photos first, then videos (§6.2). One tile per video at its best moment, a type filter, an in-app Media3 player paused at the moment (§4.4, §4.5). Work units drive the gates and the ETA (§6.6, §6.8). New rules 17–21 (§10), open items 10–14 (§11). Source: `phase2-video.md` (now history).
>
> **Rev. 4.1 (2026-11-04, slice 11 closed):** D-22 (first index with videos) passed; D-7, D-8b, D-8c and D-18 re-run with videos in the plan and passed (§12). Two decisions confirmed (Appendix B): no per-video checkpoint; turning videos off still deletes the video index. Next: slice 12.
>
> **Rev. 4.2 (2026-11-04, slice 12.1):** video result tiles open externally through Open with until slice 13; the Viewer paging snapshot is photo-only; the type filter is three segmented chips; `VideoThumbnail` carries its volume. Four decision-log entries and one known limitation (Appendix B).
>
> **Rev. 4.3 (2026-11-04, slice 12 closed):** D-23 passed. Find similar is disabled for a video name match, which has no matching moment (§4.4, §4.5, rule 9; built in slice 13). The D-3 re-run with videos moves to slice 13. One decision-log entry.
>
> **Rev. 4.5 (2026-11-05, slice 13 patches 13.1–13.3; slice closed):** onboarding steps are persisted as explicit stable string keys, and a legacy ordinal or unknown key restarts at `PHOTOS` (patch 13.1). Video Info hides "Opened at" and the backend row when no frame was opened. Storage-used wording now matches the implementation ("Video index: N videos · M frames", no separate MB). Open item 14 is closed: D-25 confirmed the 0.9 s/work-unit estimate, so no per-video extraction term is added. The bug-fix patch makes the unavailable placeholder kind-aware, stores eligible counts per kind (pending follows `indexVideos` without a run), selects the media-library copy, enables find similar for a name-match video with frames using its earliest frame, requests video access when enabling the toggle, and routes every duration/range through one collapsing plural formatter. Patch 13.3 keeps the thumbnail (then a spinner) over the PlayerView until the first rendered frame. D-3 (re-run), D-10, D-11, D-14, D-15, D-18, D-24 and D-25 passed on 2026-11-05. New decision-log entries: the video estimate term and the find-similar name-match rule (the latter supersedes the slice-13 rule).
>
> **Rev. 4.7 (2026-11-06, slice 13 patch 13.6):** while the process is STARTED, one debounced MediaStore observer reconciles the index for catalog changes even when no activity resumes (split screen); it prunes removed items and refreshes the eligible scope but does not start an indexing run (§4.3, §6.2). Every path that drops rows/frames/failure rows for missing items uses one prune helper that writes the eligible scope with the delete. A video failure row is retried only when `GENERATION_MODIFIED` changes or through "Retry skipped"; `SIZE`/`DATE_MODIFIED` alone do not reset it (§6.4). One decision-log entry each for the observer, the single prune path and the failure reset.
>
> **Rev. 4.6 (2026-11-05, slice 13 patches 13.4–13.5):** reconcile records the eligible scope after every successful catalog read, so a deletion or revocation leaves pending at 0 without a run (§4.3, §6.2). A video that yields zero decodable frames is a final skip on its first attempt, not three silent retries (§6.4). The Viewer separates missing from unplayable: a video that exists but whose player fails says "This video can't be played" and keeps Info and Open with (§4.5). The Skipped screen lists videos too, with the same row rule as the Home count. The completion notification follows `indexVideos`; the notification ETA uses the same collapse rule as every duration range. Model import is one observed idle/loading/ready/failed state shared by onboarding, Home and Settings, and a second import tap is a no-op. User pause is written only through `SetUserPaused`; the notification action flips that state and is rebuilt from it. Two decision-log entries.
>
> **Rev. 4.4 (2026-11-04, slice 13 implemented):** Media3 1.11.1 added to `:app` (latest stable re-checked; no SDK, AGP or Kotlin change). A video tile opens the Viewer; the paging snapshot holds every result item as a `ViewerItem` with kind and frame time. One shared `ExoPlayer` is prepared and paused at the matching frame (`CLOSEST_SYNC`), released on `ON_STOP` and re-prepared at the remembered position; it has no event logger and its errors go through `viewerErrorLine` only. Find similar is disabled for a video without a frame time. Onboarding has the `VIDEOS` step with real counts and the 0.9 s/unit estimate; Settings has the **Search videos** toggle through `SetVideoIndexing`, the video index in Storage used, video counts in excluded-folder rows, the "photos and videos" limited-access strings and the video-aware Quality warning. Five decision-log entries.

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
| `slices/10…13-*.md` | Phase 2 (videos): catalog and frame extraction, storage and indexing, search and results, player with onboarding and settings |
| `phase2-video.md` | History: the phase-2 design delta merged into rev. 4.0. Not a working document |
| `slices/05-2-diagnostics-patch.md` | Patch 5.2: per-stage timing and pause logging, between slices 5 and 6 |
| Patches 6.1–6.3 | Slice 6 follow-ups (search screen rules, banner counts, engine at run start and end). No separate file; recorded in `slices/06-search-ui.md` |
| `slices/06-4-6-6-battery-saver-patches.md` | Patches 6.4–6.6: pause signals for the whole process, pause hysteresis, restart after process death, deletion-only worker runs (found during D-9) |
| Patches 7.1–7.2 | Slice 7 follow-ups (Viewer top bar without a title; deterministic coordinator tests) and the Viewer crash fix. No separate file; recorded in `slices/07-viewer.md` |

The companion documents are more detailed than this one. If one disagrees with `spec.md` in its own area, the companion wins and the disagreement is a bug to report.

---

## 1. Product

- Local-first Android app to search the photos and videos on the phone with natural language, using EmbeddingGemma 2 embeddings computed on the device. **No accounts, no cloud.** The only network use is the one-time model download from Hugging Face.
- Open source, **GPL-3.0**. Distributed as an APK on GitHub releases, installed and updated through Obtainium. Not on Google Play or F-Droid. **Name: Hanin.** Application ID: **`io.github.aymanmh.hanin`** (renamed from `io.github.aymanmh.semanticphotosearch` in slice 14; the Kotlin package and namespace moved to `io.github.aymanmh.hanin` in 14.5.4).
- Read-only: search and a viewer (swipe, zoom, share, "open with", "find similar"; videos play in-app from the matching moment). The app **never edits, moves or deletes** the user's files.
- Videos are optional: the user chooses in onboarding (with a time estimate) and can change it in Settings. They are searched by frames, not by sound.

### Phases

| Phase | Scope |
|---|---|
| 1 | Photos. Built (slices 0–9) |
| **2 (in v1)** | Videos: a frame every 5 s, near-duplicate frames dropped, at most 30 frames per video, timestamps kept so the viewer opens at the matching moment (slices 10–13) |
| 3 | Documents |

### Not in v1
- Documents.
- Video audio or speech, video as the query, editing or trimming.
- Timeline markers for a video's other matching moments, and matching-frame grid thumbnails (both candidates after release).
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
- **GPU for the bulk index, CPU for text queries and small updates.**
- Image embedding speed on the S22, short runs: spike (older LiteRT-LM, 512 px PNG) GPU ~0.4–0.7 s vs CPU ~5.1 s, about 13x; **LiteRT-LM 0.18.1 with the real preprocessor (E-1): GPU 404 ms vs CPU 1096 ms median, about 2.7x.** That 2.7x holds only while the app is on screen (see the next point).
- **CPU speed depends on whether the app is on screen** (D-6c, Appendix A.7): ~1.1 s/photo with the screen on and the app visible, **~5–6 s/photo with the screen off or the app in the background**, at thermal status 0. Read + preprocess slows the same way (~50 → ~150 ms). Cause: the system schedules a non-visible app's threads on slower cores; it is not thermal. So background CPU indexing runs at about the spike's 5.1 s/photo (10k photos ≈ 15–17 h), and GPU stays the bulk backend for that reason. CPU is fine for text queries (always foreground) and for small updates.
- Text query embedding on the S22 (spike): GPU 61 ms, CPU 98 ms median. Search-as-you-type is fine on CPU.
- GPU and CPU vectors of the same image agree closely (cosine mean 0.989, min 0.96). One index may mix both; every vector records its backend.
- Load time: GPU 8–21 s (the compiled-shader cache in `cacheDir` helps; a warm restart in D-6 was back within ~16 s), CPU 0.4–7 s.

### 3.4 Vision tokens
- **Default 70**; 140 available under Advanced. 70 vs 140: ~2 points lower recall at about half the time. 70 misses some queries about small text in a scene (e.g. "photo that has a poster for xxx").

### 3.5 Image preprocessing
Every photo goes through one preprocessor before any embedder: `ImageDecoder` (HEIC/HEIF, EXIF rotation), downsampled to a **1024 px long side**, re-encoded as **JPEG q90**. Every embedder, local or a future remote one, receives these bytes. The spike used 512 px PNGs; the 0.18.1 quick check (§12) confirmed 1024 px JPEG keeps recall and MRR (Appendix A.5). Decoding real photos costs ~60 ms (app visible) to ~180 ms (screen off) per photo, 15–20% of the per-photo time on the GPU plateau; the embed call is the rest (D-6b, Appendix A.7). The 1024 px size stays.

### 3.6 Video frames
Frames come from `MediaMetadataRetriever.getScaledFrameAtTime(t, OPTION_CLOSEST_SYNC, 1024, 1024)`: the nearest keyframe to the sampled time, long side ≤ 1024 px, upright, then the same JPEG q90 encoder as photos. The **requested** time is stored. Sampling: `n = clamp(ceil(duration / 5 s), 1, 30)` frames at `(i + 0.5) × duration / n`, so videos up to 2.5 min get a frame about every 5 s and longer ones 30 frames spread evenly. No length or size limit. Frames are never stored as images; only their vectors are. D-20 (S22, 2026-11-04) confirmed that the retriever returns upright frames (portrait 576×1024; the screen recording upright) and that the 60 fps UHD HDR clip is not washed out, so there is no rotation or HDR handling. Frame extraction costs ~87.5 ms median (p95 303 ms) on screen and ~177 ms median (p95 615 ms) screen off; the p95 outliers are the 60 fps UHD HDR and 8K clips. Keyframe spacing varies from ≤5 s to ~5–10 s, so a 5 s sample can snap to the same keyframe; the dHash is deterministic. The dHash threshold is valid only for the luma definition of `code-contracts.md` §3.3b.

---

## 4. UI

### 4.1 Global
- Material 3 with dynamic color, fallback palette.
- Search-centric shell, no navigation bar; Settings via a top-bar icon. Navigation 3.
- Both orientations, adaptive grid columns.
- English only, all strings in resources (translation-ready). Material accessibility defaults.
- Search works on a partial index (including during the first bulk index) with an "X% indexed" notice. Indexing runs newest first, so recent photos become searchable first; photos are indexed before videos.
- Android 14+ "selected photos only": lighter surfaces instead of a warning banner. Copy always says "selected photos" and never "N of M": a neutral intro card on Home (dismissible), an end-of-results nudge, and a zero-access state. The Settings row always shows the current state. See §4.3, §4.4 and §4.7. The system picker shares photos and videos together; with video indexing on, the same surfaces say "photos and videos" (counts from `SearchableCount`, in items).
- Model missing: search and indexing are disabled with a **Download model** / **Import from file** action; the index is kept (`runtime-behaviour.md` §5.4). A search returns the model-missing state, never an empty result that looks like "no matches".
- Screen changes are instantaneous: no navigation animation, and the window background follows light/dark so no flash leaks between screens. Home's banner/intro/history area renders nothing until its state has really loaded, and the Home ViewModel survives navigation to Settings/Advanced/About and back.

### 4.2 Onboarding
1. Photo permission. The one request asks for photos and videos (`READ_MEDIA_VIDEO` with the image permissions), whatever is chosen in step 3.
2. Model download. States plainly that this download from Hugging Face is the app's only network use.
   - Wi-Fi by default; asks before using mobile data, showing the size.
   - Resumable, with SHA-256 check. Import from a local file as an alternative.
3. **Videos (optional):** "Search your videos too? You have N videos (H hours in total). Indexing them adds about X–2X to the first index. You can change this later in Settings." **[Include videos] [Photos only]**. X = the videos' work units × 0.9 s (the S22 GPU average, §6.5); the range is up to 2x and the shared duration formatter renders it (equal formatted bounds collapse to one value, patch 13.2). Skipped when there are no videos (video indexing stays off). The choice is written on tap.
4. Optional excluded-folders step: folders with photo counts (and video counts when videos are included), nothing excluded by default, Skip allowed.
5. Notification permission and battery-optimization exemption. If the exemption is declined, ask again in context later when updates are being delayed.
6. Start indexing. **No live benchmark.** The ETA is a range until the rate has stabilised, then a single rolling estimate (§6.6). On the S22 the first display is roughly "about 2–4 h" for 10k photos (a 650 ms start, up to 2x slower), not "1.1 h"; the measured outcome was ~2.5 h (Appendix A.6).

### 4.3 Home
- Home and Results are **one screen**. With no query, no find-similar source and no filter it shows the Home state (hint, recent searches, banner); otherwise it shows results. System back from results clears the search (query, filters, find-similar source) and returns to the Home state; a second back leaves the app.
- Search bar with search-as-you-type.
- Hint text ("Describe a photo…", or "Describe a photo or video…" when video indexing is on) plus recent text searches (newest first, max 20). Delete one, or clear all. "Find similar" searches are not stored. History on by default, toggle in Settings.
- **Partial access:** with at least one selected photo, a neutral intro card below the search bar ("You've shared N photos", **Add photos** / **Allow all**, ×) appears until dismissed or acted on. With no access or no selected photos, a zero-access state replaces the Home content: "No photos to search yet" / "Choose which photos to search, or allow access to all of them." with **Choose photos** / **Allow all**. The intro flag is cleared when access becomes full or none, so a later downgrade shows the card once more.
- The search-bar placeholder is always the normal hint ("Describe a photo…", or the video-aware variant when video indexing is on); it is a single line with an ellipsis and never says "Search your N selected photos". Limited-scope messaging stays in the intro card and the Results footer.
- **No photo grid on Home.** (The original plan had a "recent grid"; dropped for the search-centric shell. The system gallery already does that.)
- Excluded folders are a Settings concern: Home and Results do not show exclusion hints.
- Collapsible indexing banner: progress, ETA or pause reason. Before indexing it shows "Loading model…" and, for GPU, "Preparing GPU…"; both are indeterminate, so it never sits at a determinate 0. Expanded, it shows the status details (there is no separate Status screen):
  - indexed / pending / skipped / excluded counts. *Excluded* is the number of photos in excluded folders at the last diff. *Pending* is total − done while a run is active, otherwise eligible − indexed − skipped, never below 0. The eligible scope is refreshed by reconcile on every app start/resume and, while the app stays in the foreground, by a debounced MediaStore observer (13.6 A), so split-screen deletions do not leave a non-zero pending
  - backend and speed
  - current thermal state (a warm phone starts slower)
  - pause/resume
  - "N items skipped" (or "N photos skipped" with videos off): tap for a plain list that includes videos with a badge and duration (13.4 C)
  - with video indexing on, the same counts for videos
- While a run is active the banner names its part: "Indexing photos · 1,230 / 6,091", then "Photos done · indexing videos · 40 / 512". Progress and ETA use work units (§6.6); the counts shown are items.
- Charging wait: "Waiting for charger · N photos" becomes "Waiting for charger · N photos and videos" when the pending plan contains videos.
- The banner shows a pause reason only while a run is active (a stopped worker run leaves no pause on screen).

### 4.4 Results
- Grid of the top 100, **relevance order only** (no date sort).
- Filters as chips under the search bar:
  - Date: presets (last 7 days, last 30 days, this year, last year) plus a custom range.
  - Folders: multi-select bottom sheet with counts.
- **Year chip**: if the query contains a standalone 4-digit year (1900–2099), suggest "Filter to 2023?". Tapping removes the year from the query and applies the date filter. Years only, no month names. A query that is only a year ("2023") gets no chip, since nothing would be left to search for; name matches and semantic results serve it.
- **File-name matches** above the semantic results, with a small "file name" label. Max 20, newest first. Rules in §5.5.
- **Weak-match divider**: a "Less relevant" line, with dimmed items below it. Rule in §5.4. One tier only; never hides anything. The top semantic result and file-name matches are always above it. No "no strong matches" message (accepted trade-off).
- Long-press enters multi-select: Share (any number of photos), Open with (one photo only; `ACTION_VIEW` takes a single item).
- "Find similar" in each photo's menu reuses this screen, with the source photo as a thumbnail chip in the search bar; filters apply. Disabled for photos not yet indexed.
- **Filter persistence**: filters stay while the user edits or retypes the query. They reset on: back to Home, clearing with ×, tapping a recent search, or starting "find similar".
- **Partial access:** no top scope line (removed in 9.4). With results, a footnote after the last item: "Not finding it? You're searching N selected photos." with **Add photos**. With no results: "No matches in your N selected photos." with **Add photos** / **Allow all**. Never dismissible.
- **Scroll:** a new result set — text search, filter change or find similar — starts the grid at the top, whatever the previous scroll position. A configuration change or a recomposition of the same result set does not move it.
- **Match scores:** Advanced can draw a "Match N.NN" label on each result thumbnail (`showMatchScores`, off by default). File-name matches show none. This works in every build.
- **Videos:** one tile per video, scored by its best frame. The tile is the system thumbnail with a play icon, the duration (bottom right) and the matching moment ("at 1:23", bottom left; none for a name match). `minScore`, the divider and the match-score label use the best-frame score.
- **Type chip:** All / Photos / Videos next to Date and Folders, applied before ranking, same reset rules. Shown only while video indexing is on.
- Name matches cover video file names; a trailing video extension (`mp4`, `mov`, `3gp`, `mkv`, `webm`, `m4v`) is stripped from the query like an image one.
- Multi-select Share works across photos and videos (`*/*` when mixed). Find similar from a video uses its opened frame and returns photos and videos; a name-match video with at least one indexed frame uses its earliest indexed frame, and the action is disabled only when the item has no embedding or frames (patch 13.2, B4).

### 4.5 Viewer
- Swipe through the current result list. Zoom (subsampled), Share, Open with, Find similar.
- Swipes through a snapshot of the result list taken when the Viewer opens; after process death it shows only the photo that was open.
- The top bar has no title: the back arrow and the actions only (patch 7.1). A tap toggles it together with the system bars.
- Info panel: date, size, dimensions (rotation-corrected), path, and index details (model with its file tag, backend of this photo's vector, token budget, the runtime version in use). The runtime version is not stored per index.
- Missing or deleted files: "This video is no longer available" / "This photo is no longer available", skipped when swiping. Checked when the Viewer opens and every time the app returns to the foreground. A video that still exists but whose player fails is **unplayable**, not missing: "This video can't be played", with Info and Open with still available and the same one-line safe log (13.4 C). The results grid is not refreshed by a deletion; its thumbnail shows the placeholder and opens on the next valid photo.
- Viewer errors are logged by exception class and media ID only; a file-not-found message would contain the path (§7).
- **Video pages:** the system thumbnail until the page settles, then one shared Media3 `ExoPlayer` with `PlayerView`'s standard controls, prepared and **paused** at the matching moment (nearest keyframe; 0:00 for a name match). The thumbnail stays over the PlayerView until `onRenderedFirstFrame`, with an indeterminate spinner after ~500 ms, so a slow MKV seek never shows black (patch 13.3, B7). Normal sound when played. No zoom. Leaving the page pauses and detaches the player; the app going to the background releases it, and returning re-prepares it at the last position.
- Video actions: Share, Open with (another app usually starts at 0:00), Find similar from the opened frame (a name match uses its earliest indexed frame; disabled only when nothing is indexed), Info (date, size, resolution, duration, path, frames indexed, and — only when opened at a frame — "Opened at" and that frame's backend; model, token budget, runtime in use).

### 4.6 Notifications
- Bulk-index progress with ETA and pause reason. The progress notification has exactly one action derived from the real state: **Pause** while running, **Resume** while user-paused, none while waiting/inactive/completed. It uses the same pause path as the in-app control and updates when paused/resumed elsewhere. Completion notification (first index, including resumed) has **no actions**, opens the app, is not ongoing and auto-dismisses after 6 seconds. Channels: `runtime-behaviour.md` §6.3.

### 4.7 Settings
- Media access: current state (All photos / N selected photos / No photos). The access level comes only from the system permission, never from exclusions or index counts. The permission result and every app resume re-check access app-wide (not only on Home), so a reselection made from Settings starts indexing while Settings is still visible and the row updates immediately. Tap opens the photo-access sheet:
  - **FULL:** "All photos are available to search." and at most a link to the app's system permission settings. No change-selection or allow-all action.
  - **PARTIAL:** the current selection, **Add or change selected photos** (requests `READ_MEDIA_VISUAL_USER_SELECTED` plus `READ_MEDIA_IMAGES`, showing the system multi-select), and **Allow access to all photos**, which first shows the explainer sheet and then opens the app's permission settings with "Choose Photos and videos → Allow all". Re-requesting the permission cannot show an allow-all dialog in this state.
  - **NONE:** the normal permission request; when permanently denied, the small allow-all explainer sheet instead.
  - In PARTIAL and NONE with permanent denial, **Allow all** first opens a small sheet with "Permissions → Photos and videos → Allow all", **Open settings** (`ACTION_APPLICATION_DETAILS_SETTINGS`) and Cancel. In NONE, not permanently denied, the normal system permission dialog is used with no sheet. The same rule applies from the Home intro card, zero-access state, the no-match state and the Settings sheet.
- Excluded folders: the row subtitle is "None" when nothing is excluded, "N folders" otherwise, or "N folders · M photos" when the folder counts are already loaded (no extra scan). The row opens a dedicated **Excluded folders** screen (top app bar with back; no bottom sheet), a single LazyColumn with folder name, photo count, checkbox and whole-row toggle; 45+ folders scroll to the last row. With video indexing on, each row shows "N photos · M videos".
- Search history: toggle, clear.
- **Search videos** toggle. On: shows the onboarding estimate, then indexes videos through the normal start path (charging gate and escalation apply). Enabling requests `READ_MEDIA_VIDEO` (or the API 34+ selection grant) first when video access is missing. Off: "Delete the video index? N videos. Turning videos back on indexes them again, about X–2X." Confirm deletes the video index with indexing stopped; the pending badge immediately counts photos only (patch 13.2, B2).
- Storage used: model MB, index-database MB and, with video indexing on, "Video index: N videos · M frames" (there is no separate video byte size; the database figure already covers Room).
- Retry skipped items.
- **Advanced**, behind a clear warning:
  - **Index status** (read-only, all builds): media access, photos in library, photos indexed, database rows, skipped, pending, current state, progress, backend and pause reason; with video indexing on, videos in library, videos indexed and frames stored.
  - **Index large batches only while charging** (default on): "Small batches still run right away". Every trigger, including FIRST_INDEX and REINDEX, waits only above 100 pending photos; at or below 100 it runs immediately. Pending for FIRST_INDEX/REINDEX is all eligible photos; for an update it is new/changed photos. In the foreground the in-app banner shows "Waiting for charger · N photos" with **Index now**; plugging in starts it. With no visible UI the wait becomes a charging-constrained one-shot, so no service, worker or notification stays up; the banner reappears when the app is foreground. **Index now**, an in-app plug-in run, turning the setting off, `ChangeModel`, Clear index and Delete model cancel the pending wait. Unplugging after the run starts does not stop it.
  - Backend: Auto / GPU / CPU. Auto = GPU for the bulk index, CPU otherwise.
  - Quality: 70 / 140 vision tokens (default 70). Changing it wipes and rebuilds the index; 140 roughly doubles the time (~5 h per 10k photos on the S22, estimated from the measured ~2.5 h at 70) and helps with small text in scenes. The warning says so. The rebuild covers videos too, and the estimate includes them.
  - **Clear index** (photos and videos), with a confirmation. It is destructive, so it sits behind the same warning gate.
  - **Show match scores** (default off): "Shows how closely each result matches the search". It is available in every build. Every Advanced row uses the same `ListItem` padding as main Settings, so text starts at the same x in portrait, landscape and large font.
  - **Model management**: download/replace the model, import from a file, delete the model (with confirmation). The model-missing banner on Home is unchanged.
- **Help**: a row that opens the static Help screen (§4.9).
- No LAN settings. No in-app update check (Obtainium handles updates).

### 4.8 About
- Version, GPL-3.0 notice, third-party licenses, model license notice, GitHub link.
  - Model license: **Apache License 2.0** (confirmed 2026-10-22 on both `google/embeddinggemma-2` and the LiteRT-LM bundle repo; Google's text: https://gemma.ai/resources/apache-2/). About shows "EmbeddingGemma 2 by Google, licensed under the Apache License 2.0" with the full license text. The app does not modify or redistribute the model (it downloads it from Hugging Face), so no NOTICE or change marking applies; the notice is shown as a courtesy and for clarity.
- Third-party licenses include Media3 (Apache 2.0).
- **Help** link (opens §4.9).
- **Export logs.**

### 4.9 Help
- A standalone, static, offline screen (no WebView) reached from **Settings → Help**, a **Help** link on About, and the search-results empty state's **"Not finding it? Search tips"**.
- Nine expandable cards in the prompt's order; all start collapsed except **What Hanin does**. A deep link expands its target as well and scrolls to it. The search empty state deep-links **Searching well**.
- Copy lives verbatim in `app/src/main/res/values/strings.xml` (`help_*`). The settings labels it references are the actual UI labels: Media access, Search videos, Advanced, Clear index, **Retry skipped items** and **Skipped items**.
- There is no distinct "weak results" state in this version (only the "Less relevant" divider), so the contextual link appears only in the empty state.

---

## 5. Architecture

### 5.1 Modules
| Module | Contents |
|---|---|
| `domain` | Pure Kotlin. `Embedder` and repository interfaces, the port interfaces the use cases need (`code-contracts.md` §1.5a), the use cases themselves (implemented here against those interfaces), the pure search and indexing logic (including the frame sampler and the frame hash). Its own image type (`EncodedImage`); no `Bitmap` |
| `embedding-litert` | The LiteRT-LM `Embedder` and the model artifact config |
| `data` | MediaStore, preprocessor, video frame source (`MediaMetadataRetriever`), Room, vector store and search cache, indexing coordinator, model download; implementations of the domain interfaces. No Media3 |
| `app` | All screens (as packages), Hilt wiring, the foreground service, workers, the video player (Media3) and the video thumbnail fetcher |

No convention plugins at 4 modules. Presentation is MVVM: one immutable `UiState` StateFlow per ViewModel, one-off effects through a channel. Signatures: `code-contracts.md`.

### 5.2 Model engine
- **One engine loaded at a time**, owned by a single class (`ModelEngine`) that tracks who uses it (UI, indexer).
- Embed calls may run concurrently. Loading, switching and closing are exclusive and wait for calls in flight.
- During the bulk index the **GPU engine also serves search queries**; a query waits behind at most the current image. Measured per-image time in the service is ~0.65 s at the start and ~1.0–1.3 s during the slow phases (Appendix A.6), so a query waits **~0.65 s cold, up to ~1.3 s when slowed** (the spike-based "0.4 s / 0.8 s" was too optimistic). At the end: switch to CPU if the UI is in use, else unload. Unloading GPU frees ~700 MB of graphics memory.
- The UI engine is preloaded when the app comes to the foreground: CPU, or GPU when Advanced forces GPU; skipped when the model is missing. It is released when the app goes to the background and unloads unless indexing is running.
- A GPU indexing run switches the engine to GPU before its first image, even when the UI preload already holds CPU (without the switch the run would embed on CPU; fixed in patch 6.2). When a GPU run ends for any reason (done, aborted or cancelled), the engine goes back to CPU if the UI is in use, else unloads (patch 6.3). The banner and the diagnostics show the backend that actually embeds.
- Each load reads the current token budget. A token-budget change unloads the engine, so the next load uses the new budget.
- Service and workers run in the app's own process, so one engine is shared.

### 5.3 Vector store
- Room, one row per photo: media ID, volume, 768-dim **float16** vector (~1.5 KB), **backend**, `generation_modified`, date taken, folder (bucket), display name. Schema: `code-contracts.md` §3.
- One index metadata row: model, runtime, quantization, token budget, dims. Its key must match the loaded embedder's descriptor at query time; otherwise search is refused. The key includes a tag from the model file's SHA-256, so replacing the file invalidates the index. The first indexing run creates the row; an indexing run whose key differs aborts.
- In-memory cache: vector matrix plus tokenized file names, date and folder (~31 MB per 10k photos). Brute-force cosine (fine below ~100k photos).
  - Index changes mark it stale; the next search rebuilds it. During the bulk index, at most once every **~20 s**. The old copy serves searches during the rebuild.
- **Model change** (token budget): verify the new model → in one transaction wipe the vectors and update the metadata row → reindex. Search works on the partial index meanwhile.
- **Videos:** `video_item` (one row per indexed video) and `video_frame` (one row per kept frame: media ID, frame time, float16 vector, backend). `photo_vector` is unchanged. A video is written in one transaction with all its frames. The cache holds photo rows and frame rows in one matrix with a parent ID and kind per row (~3 KB per row in memory: 1,000 one-minute videos, ~12k frames, add ~37 MB); scoring collapses frames to their video (best frame, whose time travels with the result). Brute force stays fine below ~100k rows. Model change and Clear index clear the video tables too.
- Not backed up (the app has backup off entirely).

### 5.4 Scoring and the weak-match divider
Scores are cosine similarities. Observed with 70 tokens on the private eval set:

| Query type | Best score | Shape |
|---|---|---|
| Very specific | 0.8x to late 0.7x | Cliff after the first result (0.8 → 0.65, 0.728 → 0.66) |
| Typical (most) | ~0.70 | Smooth slide (0.7x, 0.6x, 0.5x) |
| Generic ("traffic") | 0.66–0.69 | Relevant results below 0.70 |

Below ~0.69 relevance falls steadily (except the top hit); below 0.64 it is much lower; below 0.60 it is irrelevant. Text search hides semantic results below **0.60** (`ScoringConfig.minScore`); if none remain, the no-match state is shown. The floor is part of the per-index-key config next to the model/quantization key and is not user-editable. Find similar does not apply it.

- **Rule:** `divider = max(FLOOR, best − GAP)`. Starting values **FLOOR 0.64, GAP 0.09** (calibrate in 0.08–0.10).
  - Specific, best 0.82 → line near 0.73 (catches the cliff). Typical, best 0.70 → 0.64. Generic, best 0.69 → 0.64, so 0.66–0.69 stay above.
  - Known gap: in the 0.728 → 0.66 cliff case the 0.66 result stays undimmed. Accepted.
- **Per-model config, not constants**, keyed by the index key (model, runtime, quantization, tokens, dims).
- **Calibrated keys:** only the 70-token index key has its own config (the starting values above). Any other key, including 140 tokens, uses the same defaults with a logged warning until E-2 calibrates it.
- Mixed GPU/CPU vectors move scores by ±0.01–0.02; no threshold should sit on a knife edge.
- **Videos:** the divider and `minScore` apply to item scores, a video's being its best frame. **Known risk:** a video gets up to 30 chances to score high, so it may rank above an equally relevant photo. E-3 measures it; the fix, if needed, is a per-kind adjustment in `ScoringConfig`, not a code-path change.

### 5.5 Search pipeline
1. Query arrives, debounced ~200 ms.
2. Year-chip detection (suggestion only).
3. Filters (date, folders, type) become a row mask over the cache. **Filters apply before ranking.**
4. Brute-force cosine over the masked rows; frames collapse to their video (best frame); top 100 items.
5. File-name matches: query and names split on `_ - .` and whitespace, lowercased, extension dropped (for the query, only a trailing image or video extension such as `.jpg` or `.mp4`). **Every** query word must equal a file-name word (so "2023" doesn't match `20230712`). Filters apply. Newest first, max 20.
6. Merge: name matches first, then semantic results, de-duplicated. Name matches are exempt from the divider.
7. Divider from the config for the loaded index; the top semantic result is exempt.

"Find similar" uses the stored vector of the source photo, or of the video frame the Viewer opened at (no embedder call), and leaves the whole source item out of the results.

---

## 6. Indexing

Mechanics (triggers, state machine, pause rules, MediaStore query, wipe guards): **`runtime-behaviour.md`**. The rules below are the ones that matter for correctness.

### 6.1 What gets indexed
- Every photo MediaStore returns (JPEG, PNG, WebP, HEIC/HEIF, AVIF, GIF first frame), minus user-excluded folders. RAW/DNG excluded. Android 14+ partial access is supported.
- With video indexing on, every `video/*` item MediaStore returns, from the same Files query, minus excluded folders. A file the retriever cannot decode is a failure, not an exclusion.
- Near-duplicate frames: a 64-bit dHash of a 9×8 grayscale copy, compared with the last kept frame of the same video; within `DEDUPE_MAX_DISTANCE` (start 6, set by D-20) the frame is dropped before embedding. The first frame is always kept.

### 6.2 Diff each run (no queue table)
- eligible = MediaStore − excluded folders; to index = eligible − indexed − skipped; to remove = indexed − eligible; edited = higher `generation_modified`.
- Computed once per run over photos and videos: reindexed photos, new photos, reindexed videos, new videos, each newest first. One run, one plan; videos have no trigger of their own. Writes are idempotent; checkpoint every 16 photos and after each whole video (a partial photo batch is saved before the first video).
- **Change signal is `GENERATION_MODIFIED` only**, never `DATE_MODIFIED`. No content observer.

### 6.3 Never wipe the index by accident
- Missing permission or a failed MediaStore query → abort the run; nothing is deleted.
- An empty result with full access (no photos and no videos) → treated as a failure. With partial access, empty is legitimate and removals go ahead.
- Vectors on unmounted volumes (SD card out) are kept. Video vectors are kept while video access is missing.
- Turning video indexing off deletes the video index as an explicit action with indexing stopped, never through the diff or this guard.
- A diff that would remove > 30% and > 500 photos is confirmed by a second run before applying (not under partial access, where the selection defines what is eligible).

### 6.4 Failures
- A failure table counts attempts; after **3** a photo or video is skipped (per video, not per frame; a later frame that fails to decode is just left out). Below 3 attempts the item is not in the skipped map, so the next run's diff retries it automatically. Once skipped, it is retried only when its `GENERATION_MODIFIED` changes, on a reindex (which resets the table), or via "Retry skipped". A change to the file's size or `DATE_MODIFIED` alone is not a retry signal: the change detector is `GENERATION_MODIFIED` only. "Retry skipped" clears every failure row and requests the existing `RETRY_SKIPPED` trigger.
- A failure row is removed by a successful `upsert`/`upsertVideo` (same-kind row), by `delete`, by `resetFor`/`deleteAllVideos`, or by "Retry skipped" (`clearAll`).
- A video that yields **zero decodable frames** (no frame at all, no video track, or a duration ≤ 0) is final on its first attempt: one failure row at the skip threshold, counted as skipped immediately, and no `video_item` row (13.4 C). A partially decodable video keeps the frames it got.

### 6.5 First bulk index
- `specialUse` foreground service (the `dataSync`/`mediaProcessing` types have a 6-hour cap on Android 15+), partial wake lock, battery-optimization exemption. `START_STICKY`; an interrupted run resumes on the next app open. The persisted "bulk index in progress" flag is cleared only when a run reaches DONE or ABORTED, never by cancellation (service teardown, force-stop, process death), so an interrupted run is always restarted. The run's trigger is persisted with the flag, so a restarted first index is still a first index and posts its completion notification (patch 6.6).
- **Expected duration (S22, GPU, 70 tokens): about 0.65 s/photo at the start and about 0.9 s on average over the first 47 minutes of the D-6 run, so ~2.5 h for 10k photos** (6091 photos ≈ 1.5 h). The spike's "~1.1 h cold, ~2 h sustained" was optimistic. Throughput is not a clean "one step at ~6 minutes": it follows a sawtooth with a ~10-minute period (about 650 → 1040 ms, then back to ~650 ms), and later plateaus sit higher (1200–1300 ms). Not purely thermal: one window reached ~2 s/photo at thermal status 0. The app adds no throttling of its own. Details: Appendix A.6.
- Per-stage split (D-6b, Appendix A.7): cold, embed 285–430 ms plus read + preprocess 60–150 ms; on the plateau after ~7 minutes, embed ~845 ms plus read ~180 ms; upsert ~1 ms. The slowdown is entirely in the embed call; our own stages stay flat.

### 6.6 ETA
- All counts are **work units**: 1 per photo, `n` (§3.6) per video, a dropped near-duplicate counting as done.
- After ~20 units, show a range from the measured rate up to 2x slower ("about 1–2 h" per the spike; with the measured 650 ms start expect "about 2–4 h" for 10k photos).
- After ~10 minutes, switch to a single estimate from the rate over the last ~5 minutes; keep recomputing.
- Times are active indexing time: paused time counts toward neither the elapsed time nor the rate.
- The D-6 run showed the range design holds: the real ~2.5 h falls inside the range computed from the 650 ms start (about 1.8–3.6 h).

### 6.7 Auto-pause
- Thermal status **CRITICAL** (resume at MODERATE or lower), battery < 15% while not charging, Battery Saver on, or the user. The service stays alive while paused.
- The S22 never went above status 2 in the spike's 30 minutes and never above status 1 in the 47-minute D-6 run, so the thermal pause is a safety net. Thermal status does not predict speed.
- Pause signals (Battery Saver, battery, thermal, user) are tracked for the whole life of the app process, not only while the service runs, and are read from the system when the process starts. One pause state is shared by every run, so hysteresis holds across checks (patches 6.4–6.5).
- Service runs and app-open runs pause in place and resume by themselves. Background worker runs stop instead; the next app open or periodic run continues the work.

### 6.8 Updates
- On app open, plus a periodic WorkManager job (every 6 h; no WorkManager charging constraint — the size-based charging gate decides), on CPU.
- More than 50 work units → the worker goes foreground. **More than 500 → hand over to the GPU foreground service.** The charging gate (> 100) and the background-wait merge also compare work units. (The threshold was set for ~5 s/photo CPU. D-6c confirmed that a CPU run in the background still takes ~5–6 s/photo on 0.18.1, so 500 photos ≈ 45–50 min; 500 stays.) An `APP_OPEN` run starts at ~1.1 s/photo while the app is visible and slows ~5x once the user leaves it.
- A periodic run with nothing to embed still runs its diff, so deletions and folder exclusions are applied without opening the app (patch 6.6).
- One run at a time; extra triggers are dropped, and each drop is logged with its reason.
- Photos deleted between runs may briefly appear in results; the UI tolerates missing files.
- **Samsung:** detect delayed updates and point the user to battery "Unrestricted" and the Sleeping-apps lists (dontkillmyapp.com).

---

## 7. Diagnostics and privacy

- Timber with a rotating file log, exportable from About.
- **Never log** photo or video content, queries, file paths or file names.
- During bulk indexing, log per-minute median ms/photo, thermal status and thermal headroom (`PowerManager.getThermalHeadroom()`). Battery temperature is too coarse to rely on. Patch 5.2 adds the per-stage split (read + preprocess, embed, upsert) and pause/resume transitions with their reason.
- The per-minute line adds frames embedded, frames dropped as near-duplicates and the extract stage median. Media IDs and frame times may be logged; `MediaMetadataRetriever` and ExoPlayer messages never (they can contain paths). ExoPlayer runs without its event logger.
- Every trigger received, dropped or skipped (with the reason), every run start and end, and every change of the pause reasons is logged, with enums and counts only (patch 6.4). No path from a trigger to a run is silent.
- No analytics, no crash reporting service, no network besides the model download.

---

## 8. Toolchain and release

### 8.1 Environment and build
- Built locally on the Ubuntu 26 host with Android Studio. **No container, no CI.** Reproducibility comes from the Gradle wrapper and the pinned catalog.
- Gradle Kotlin DSL + `libs.versions.toml`.
- Variants:
  - **debug**.
  - **release**: R8 code and resource shrinking; keep rules for LiteRT-LM.
  - **benchmark**: release-like, debug-signed, `.benchmark` application ID suffix so it installs next to release; includes the dev tools. The match-score overlay, index-status section, model-management, queued-line, allow-all explainer and loading-phase strings are in release too; other dev-tools strings stay in debug/benchmark.
- Libraries: Hilt, Navigation 3, Room (platform SQLite), DataStore, WorkManager, Coil 3, Telephoto, OkHttp, Coroutines/Flow, LiteRT-LM, Timber, Media3 (`media3-exoplayer`, `media3-ui`; `:app` only, from slice 13). Nothing else without a spec change.

### 8.2 Quality
- Spotless with ktlint, GPL license headers on every source file.
- Android Lint runs with errors fatal; the Security category is promoted to error in `app/lint.xml` (slice 14.3). Other warnings are reported, not fatal. No detekt.
- **JVM unit tests only.** Room DAO tests use the bundled SQLite driver as a test-only dependency. One aggregate `check` task; run before merging anything big, and by the release script.

### 8.3 Release
- Local script, in order: `check` → `assembleRelease` → sign with the local keystore → `apksigner verify` → tag `vX.Y.Z` and push → `gh release create` with the **stable APK asset name `hanin.apk`** plus `hanin.apk.sha256`. The tag comes last. Steps and the manual equivalent: `docs/release.md`.
- `versionName` from the tag; `versionCode` computed and always increasing. 1.0.0 was built locally (tag `v1.0.0`, `versionCode` 10000); the first published release is **1.0.1** (tag `v1.0.1`, `versionCode` 10001), higher than `v0.0.22` (`versionCode` 22).
- The release script takes `X.Y.Z` and passes it to Gradle, because the tag is created only after a successful build; ordinary builds read the latest tag. Builds without a tag — including a shallow clone whose tags were not fetched and a source tarball with no `.git` — fall back to `0.0.0-dev` / `versionCode 1`. Those development builds cannot install over a release build, which is intentional.
- Same signing key forever. **The keystore is backed up offline**; losing it means Obtainium users can never update.
- The signing properties are trimmed when read, so stray whitespace in `~/.gradle/gradle.properties` does not break the build (patch 6.5).
- Dependencies updated manually.

---

## 9. Quality evaluation

- Metrics: **recall@10** and **MRR**.
- Private set: 200 photos, 38 queries in the spike, 40 queries in E-1 (done; results in Appendix A).
- Public, openly licensed set: **needed before the first release**. Must include generic queries ("traffic"), text-in-scene, file-name and "query + year" queries, with relevant results labelled per query.
- Used for: divider calibration (FLOOR, GAP), the name-match cap, the cache reload interval, CPU-query vs GPU-index ranking, and 70 vs 140 tokens.
- Videos (E-3): 20 videos with labelled moments mixed into the photo set; recall@10 and MRR for video queries, and how often a video outranks a relevant photo.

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
9. "Find similar" is disabled for items not yet indexed and for a video with no indexed frame; a name-match video with at least one frame uses its earliest indexed frame (patch 13.2, B4). Missing files are handled in grid and Viewer.
10. One owner for the engine lifecycle; services and workers in the app's own process.
11. Merge rules: de-duplicate, filters apply to name matches, divider uses semantic scores only.
12. No paths, names or queries in logs.
13. No network use except the model download.
14. `bulk_index_in_progress` is cleared only at DONE or ABORTED, never by cancellation (`runtime-behaviour.md` §2).
15. Pause state is process-wide and seeded at process start. It is never tied to the service's lifetime, and hysteresis holds across checks (`runtime-behaviour.md` §3).
16. No trigger is dropped or skipped silently; each drop is logged with its reason (`runtime-behaviour.md` §1).
17. A video is indexed only when all its kept frames and its `video_item` row are written in one transaction.
18. Turning video indexing off deletes the video index through `SetVideoIndexing`, with indexing stopped, never through the diff.
19. Videos never use a separate trigger or run: one plan, photos before videos.
20. Missing video permission never removes video vectors; `ReconcileIndex` sees videos exactly as the run does.
21. Frames are extracted only by the indexing run and the dev tools; only vectors are stored, never frame images.

### Accepted risks
- Battery drain of a ~2.5 h GPU index on battery is unmeasured; the 15% auto-pause is the guard.
- Checks run manually and rarely.
- The cliff case of the divider (§5.4).

---

## 11. Open items

1. ~~App name and application ID~~ Resolved: **Hanin**, `io.github.aymanmh.hanin` (renamed in slice 14; dev phones uninstall the old app and re-index once).
2. **Public evaluation set** and the calibration it enables (§9). The starting values ship as config defaults.
3. ~~Base-model license~~ Resolved: Apache-2.0 (§4.8).
4. ~~0.18.1 quick check~~ Resolved: passed on the S22 (E-1, 2026-10-24); numbers in Appendix A.5.
5. ~~Device acceptance test D-6, D-7, D-7b, D-8~~ Resolved 2026-10-24 (slice 5 closed); the D-6 pass clause was reworded (`test-plan.md`), observed numbers in Appendix A.6.
6. ~~Per-photo overhead in the service~~ Resolved by D-6b (2026-10-25): read + preprocess is 15–20% of the per-photo time, the embed call the rest; the stages add up to the measured time. The 1024 px size stays (Appendix A.7).
7. ~~Sustained CPU speed~~ Resolved by D-6c (2026-10-25): ~1.1 s/photo with the screen on, ~5–6 s/photo with the screen off, at thermal 0. The 500-photo escalation stays (§6.8); §3.3 corrected (Appendix A.7).
8. ~~GPU sawtooth~~ Closed by D-6b (2026-10-25): the slowdowns are in the embed call (GPU and runtime); read, preprocess and upsert stay flat. Not ours to fix (Appendix A.7).
9. **Device checks after patches 6.4–6.6:** passed 2026-10-25: D-7 re-run (a resumed first index posts its completion notification), D-8b (all steps), D-8c and D-9. **Still open: the D-7b re-run** (force-stop or service stop mid-index; service teardown now cancels only its own run). Does not block slice 7.
10. ~~Video near-duplicate threshold~~ Resolved by D-20 (S22, 2026-11-04): `DEDUPE_MAX_DISTANCE` stays 6. Drop rate 18.3% (26/142), 24 of them distance-0 keyframe repeats; distinct-frame distances were 5–12 (static clip), 9–26 (screen recording) and ≥13 (all other clips), so 9 would start dropping distinct screens. Valid only for luma 0.299/0.587/0.114 (`code-contracts.md` §3.3b).
11. ~~Frame orientation and HDR~~ Resolved by D-20 (2026-11-04): retriever frames are upright (portrait 576×1024; screen recording upright); no rotation patch. No washed-out frames on the 60 fps UHD HDR clip (1000054688).
12. ~~Files query under partial access~~ Resolved by D-21 (2026-11-04): the Files query returned exactly the 3 selected photos and 2 selected videos under partial access, with `videoAccess()` true; the two-query fallback is not needed.
13. **Video score inflation** from max-over-frames (E-3).
14. ~~Per-frame extract cost with the screen off~~ Resolved by D-20 (2026-11-04): screen on median 87.5 / p95 303 ms; screen off median ~177 / p95 ~615 ms (two runs). p95 is set by the 60 fps UHD HDR clip (~630–670 ms/frame) and the 8K clip (~610–620 ms/frame; first frame ~1.25 s). Hashes are deterministic across runs. Against the 0.9 s/unit embedding estimate this is roughly 10% on screen and 20% off. **Closed in slice 13:** D-25 confirmed the estimate accurate on device (2026-11-05), so no per-video extraction term is added; extraction stays inside the range's margin (§4.2).

---

## 12. Acceptance checks on the device

- **LiteRT-LM 0.18.1 quick check (before building on it):** on the S22, load GPU and CPU, embed the 200-photo eval set through the real preprocessor (1024 px JPEG) and the queries. Recall@10 and MRR within ~1 point of the spike's figures for the same device and backend, ms/photo not clearly worse. Also confirm the downloaded model file matches the pinned SHA-256. **Passed 2026-10-24.**
- **Bulk-index acceptance:** the first index run from the app on the S22, screen off, 30+ minutes, with the real foreground service and wake lock. Passes if there is no gap of more than 2 minutes between per-minute log lines, throughput never stalls (done count keeps rising, no multi-minute stall), thermal status stays below CRITICAL or the run pauses and resumes at MODERATE, the notification stays up, and pauses behave. Per-photo time is expected to wander between ~650 and ~1300 ms (Appendix A.6); that is not a failure. **Passed 2026-10-24.**
- **Interrupted-run checks:** a process kill (D-7) and a force-stop or service stop (D-7b) mid-index both lead to the run being restarted on the next app open, with at most one batch redone. **Passed 2026-10-24.** After patch 6.6: D-7 re-run **passed 2026-10-25** (a resumed first index posts its completion notification); the D-7b re-run is pending. With videos in the plan (slice 11): D-7 re-run **passed 2026-11-04**, with at most one batch or one video redone.
- **Pausing outside the service (D-8b):** with Battery Saver toggled before and during app-open runs, the run pauses and resumes without an app restart, and low-battery hysteresis holds (paused at 14%, still paused at 17%, resumes at 20%). **Passed 2026-10-25.** A pause that arrives during the last photo or in the middle of a batch saves the embedded photos and the run still reaches DONE (D-8c, **passed 2026-10-25**). Both re-run with videos in the plan **passed 2026-11-04**.
- **Viewer (D-10):** swiping, zoom with subsampling (HEIC and a very large photo), missing files on resume, info panel, actions, rotation, process death, revoked access and the log check. **Passed 2026-10-25.**
- **Release build check:** the R8 build loads the model, embeds one photo and one query, every screen opens, and (from slice 13) a video plays.
- **Videos (D-20–D-25):** frame extraction and the dedupe threshold, the Files query and permission, a first index with videos including a kill mid-video, video search, the player, onboarding and the toggle (`test-plan.md`). **D-20, D-21 and D-22 passed 2026-11-04** (D-20/D-21 numbers in §3.6 and §11; D-22 average frame drop rate 31%); D-23–D-25 remain.
- **Charging policy (D-18):** re-run with videos in the plan after slice 11, **passed 2026-11-04**; re-run again after slice 13.
- **Limited access (D-15):** re-run after slice 10 with the photos-and-videos permission set; **passed 2026-11-04** (unchanged behaviour).
- **Match-score toggle (D-16):** the Advanced toggle, its labels in all three builds, persistence across `am kill`, and the off state composing nothing; **passed 2026-10-27**.

---

## Appendix A. Benchmark data

### A.1 Spike (70 tokens, release build, 200 photos, 38 queries)
| Device | Backend | Per image | 10k photos | Recall@10 | MRR |
|---|---|---|---|---|---|
| S22 | LiteRT GPU | 0.38 s (cold) | ~1.1 h cold, ~2 h sustained (spike); **~2.5 h measured in the app, A.6** | 0.947 | 0.873 |
| S22 | LiteRT CPU | ~5.1 s | ~14 h | 0.954 | 0.892 |
| S24+ | LiteRT GPU | 0.34 s (10 min) | ~1 h | 0.941 | 0.905 |
| S24+ | LiteRT CPU | 0.85 s | ~2.4 h | 0.961 | 0.910 |
| S22 | llama.cpp CPU Q4 (reference) | 4.7 s | ~13 h | 0.932 | 0.932 |
| XZ1 | LiteRT CPU (140 tokens, debug) | 17.5 s | ~49 h | — | — |

- The S22 quality figures (rows 1 and 2) are from the spike's own `quality` blocks (38 queries); an earlier version of this table carried the S24+ figures on the S22 CPU row only.
- S22 CPU and S24+ CPU performed differently in speed, not quality: LiteRT CPU quality figures are close across both phones.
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
- File reading 2–5 ms per image (pre-scaled spike images; real photos are decoded in the app, see A.6 and §11 item 6).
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
Passed on 2026-10-24. Gate: recall@10 and MRR within ~1 point of the spike's figures for the **same device and backend** (A.1), ms/photo not clearly worse. E-1 ran 40 queries, the spike 38, so the query sets differ slightly.

| Backend | Queries | Recall@10 | MRR | Median ms/photo | p95 ms/photo | vs spike (recall / MRR) |
|---|---|---|---|---|---|---|
| S22 GPU | 40 | 0.969 | 0.8875 | 404 | 467 | +2.1 pts / +1.4 pts |
| S22 CPU | 40 | 0.952 | 0.903 | 1096 | 1196 | −0.2 pts / +1.1 pts |

- 1024 px JPEG with 0.18.1 costs no quality compared with the spike's 512 px PNG; the preprocessing size stays.
- GPU 404 ms matches the spike's cold GPU figure (~380 ms).
- **CPU is ~4.7x faster than in the spike** (1096 ms vs ~5100 ms), so GPU is ~2.7x faster than CPU here, not ~13x (§3.3). E-1 is a short run; sustained CPU speed is unmeasured.

### A.6 First-index run in the app (D-6, S22, GPU, 70 tokens, benchmark build, 2026-10-24)
Source: the per-minute diagnostics log. 6091 photos to index; the run covered ~47 minutes up to the restart (3040 photos done), then D-7 resumed it.

| Observation | Value |
|---|---|
| Duration before the D-7 kill | ~47 min (first log line at 0/6091, 3033/6091 at the end) |
| Line spacing | 60–61 s throughout; 93 s at start-up; 16 s across the restart |
| Median ms/photo at the start | 647–657 ms (thermal 0) |
| Pattern | Sawtooth, ~10-minute period: ~650 ms rising to ~1040 ms over 8–9 min, then back to ~650 ms |
| Later plateaus | 1200–1300 ms (minutes ~30–40) |
| Worst window | ~2.0 s/photo at thermal status 0 (not purely thermal) |
| Average over the run | ~910 ms/photo (≈ 3040 photos in ~47 min incl. 93 s start) |
| Thermal status | 0–1 throughout, never above 1 |
| Thermal headroom | 0.79–0.93 |
| Skipped | 0 |
| Resume (D-7) | Restart line `0/3051`: 6091 − 3051 = 3040 = 190 × 16, i.e. exactly from a batch checkpoint; back within 16 s (warm shader cache) vs ~90 s GPU load at first start |

- Extrapolation: 10k photos ≈ 2.5 h; 6091 photos ≈ 1.5 h.
- Compared with the spike (A.2: ~380 ms start, ~710 ms sustained), the start is ~270 ms slower while E-1 embeds at 404 ms; see §11 item 6 and patch 5.2.
- Human-verified, not visible in the log: screen off, notification stayed up (confirmed), D-7b, D-8 (user pause and resume, Battery Saver, 10% pause, 25% resume, service stays foreground while paused).
- The log has no PAUSED lines: pauses leave no trace in the diagnostics (fixed by patch 5.2).

### A.7 Per-stage timing (D-6b) and sustained CPU (D-6c) (S22, 70 tokens, benchmark build, 2026-10-25)
Source: the per-minute diagnostics log with patch 5.2's stage medians (read + preprocess, embed, upsert). The index was cleared from the dev tools before each fresh run.

**GPU (D-6b)**

| Phase | Read + preprocess | Embed | Upsert | Total per photo |
|---|---|---|---|---|
| Cold, thermal 0, first minutes | 60–150 ms | 285–430 ms | ~1 ms | 425–580 ms |
| Plateau after ~7 min, thermal 1 (13 flat minutes in one run) | 165–190 ms | 840–855 ms | ~1 ms | 1000–1060 ms |

- The stage medians add up to the measured per-photo time within a few percent: there is no hidden overhead.
- Cold embed (285–430 ms) is at or below E-1's 404 ms. D-6b passes.
- Within a run, embed climbs from ~430 to ~850 ms over ~7 minutes while read + preprocess stays flat: the slowdown and the sawtooth of A.6 come from the embed call.
- Read + preprocess is ~60 ms with the app visible and ~180 ms with the screen off (same photos); see the CPU result below for the cause.
- Restarts during these runs lost fewer than 16 photos each (at most one batch).
- Thermal pause and resume were exercised by forcing the status with `adb shell cmd thermalservice override-status`; the runs paused and resumed as specified.

**CPU (D-6c)**

| Condition | Read + preprocess | Embed | Total per photo |
|---|---|---|---|
| Screen on, app visible (first minute, and after interacting) | ~50 ms | ~1.0–1.1 s | ~1.1–1.3 s |
| Screen off (10 steady minutes) | ~130–170 ms | ~5.9–6.1 s | ~6.0–6.2 s |

- Thermal status 0 throughout: not thermal. The system runs a non-visible app's threads on slower cores. Observed by the human as "~1 s screen on, ~5 s screen off".
- p95 cannot be derived from per-minute medians; the steady-phase minute medians were 5.95–6.16 s.
- Consequences: background CPU ≈ the spike's 5.1 s/photo, so the 500-photo escalation stays (§6.8); §3.3 corrected; CPU text queries are unaffected (foreground).

---

## Appendix B. Decision log

| Topic | Considered | Decided | Why |
|---|---|---|---|
| Runtime | LiteRT-LM, llama.cpp, OpenCL/Vulkan runtimes | LiteRT-LM only | Fastest; llama.cpp ~5x slower on CPU |
| Backends | CPU-only | GPU bulk, CPU queries/updates | GPU still ~2.7x faster per image on 0.18.1 (was ~13x in the spike); leaves the CPU free (rev. 2.5) |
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
| D-6 pass clause | "Steps down once near minute 6, then flat" | No gap > 2 min, throughput never stalls, thermal below CRITICAL or pause/resume | The real run is a sawtooth, not one step (rev. 2.5) |
| 500-photo escalation | Raise to ~2000 given faster CPU | Keep 500 | Background CPU is still ~5–6 s/photo; the fast E-1 figure holds only with the app on screen (D-6c, rev. 2.9) |
| Preprocessing size | Reduce to 768/512 px | Keep 1024 px | E-1 shows no quality cost; D-6b shows decode is only 15–20% of the per-photo time, so a smaller size would save under 10% (rev. 2.9) |
| Home vs Results | Two destinations | One screen; back clears the search | Same reset rules with less navigation state (slice 6) |
| Open with in multi-select | Any number | One photo | `ACTION_VIEW` takes a single item (slice 6) |
| Year-only query | Chip applies the year and empties the query | No chip | Nothing would be left to search for (patch 6.1) |
| Banner counts | Derived from eligible, indexed and skipped | Excluded count stored at diff; pending from progress while running, clamped at 0 | Excluded cannot be derived; pending could go negative (patch 6.1) |
| Scoring keys | 70 and 140 tokens both known | Only 70 known; others use defaults with a warning | 140 is uncalibrated until E-2 (patch 6.1) |
| Engine at GPU run start | Rely on `use(INDEXER, GPU)` | Coordinator `switchTo(GPU)` first; end rule at every run end | `use` serves whatever is loaded, so the CPU preload made GPU runs embed on CPU, and aborts left GPU loaded (patches 6.2–6.3) |
| Pause signals | Registered by `IndexingService` | Registered for the whole process, seeded at start | App-open runs outside the service read a stale Battery Saver value and could stay paused until the process died (D-9 finding, patch 6.4) |
| Worker run on a pause | Sit paused inside the worker | Stop at the next photo boundary | A paused worker wastes its execution window; the next trigger resumes (patch 6.4) |
| Pause hysteresis | A new rule per check | One hot state for the process | Hysteresis was lost between per-photo checks (patch 6.5) |
| Restart after process death | Restart as an `APP_OPEN` service run | Same app-open decision, persisted bulk trigger | Keeps the first-index notification and avoids needless GPU runs (patch 6.6) |
| Periodic run with nothing to embed | Skip | Run the diff | Removals and the large-drop confirmation were never applied by the worker (patch 6.6) |
| Index key | Constant quantization string | Tag from the model file's SHA-256 | A new file under the same model ID must not mix vectors with the old one (patch 5.4) |
| Viewer runtime version | Store it in `index_metadata` | Show the runtime in use | No schema change; the version is informational and not part of the index key (slice 7 planning) |
| Viewer photo details | Add a per-ID lookup to `PhotoCatalog` | `:data`-only `MediaDetailsSource` | Only the Viewer needs it; no contract change, `:domain` untouched (slice 7 planning) |
| Viewer title | "Photo"; date taken; position counter | No title | The generic word looked odd; a date needs a lookup per page and a counter shifts as missing photos drop out (patch 7.1) |
| Compose list keys | Domain types such as `MediaId` | Bundle-storable values only (`id.value`) | A `MediaId` pager key compiled and passed every JVM test, then crashed the Viewer on open (slice 7; rule in `AGENTS.md`) |
| Coroutine tests | Real `delay` and waiting on state flags | Test scheduler, wait on the asserted event | A flag set before the run started made a coordinator test fail 2 runs in 3 (patch 7.2; rule in `AGENTS.md`) |
| Phase 2 timing | After v1 | Before v1, after slice 9 | Ship photos and videos together; no migration for public users (rev. 4.0) |
| Schema change | v1 → v2 migration | Edit Room version 1 in place | No public database exists yet |
| Video run | Separate chained run with a VIDEO trigger | One plan: photos, then videos | Same user-visible order with no new trigger, chaining or resume rules |
| Turning videos off | Ask: delete or keep hidden | Always delete, after a confirmation | No hidden state or stale vectors; avoids the large-drop guard. Re-confirmed 2026-11-04 after slice 11 |
| Video checkpoint | Save frames as they are embedded and resume mid-video | One `upsertVideo` after the last frame (2026-11-04, after slice 11) | An interrupted video costs at most ~25–35 s to redo on GPU (~2 min on CPU screen off), bounded by the 30-frame cap; partial videos would add a new state for search, reconcile, dedupe resume and the ETA |
| Video permission | Requested only if the user opts in | Always requested with images | One dialog, one `PhotoAccess` value |
| Onboarding video step | Before the permission; after the folders step | Between MODEL and FOLDERS | Real counts need the permission; the folder counts depend on the choice |
| Grid thumbnail | Matching frame via `coil-video` | System thumbnail | No new library, no per-tile decode; revisit after release |
| Timeline markers | Above-divider frames on the seek bar | Best moment only | Optional; revisit after release |
| Catalog | Two queries (Images, Video) | One Files query | One list for the diff, guards and volume versions; fallback if D-21 fails |
| Near-duplicates | Embedding cosine after embedding | dHash before embedding | Saves the expensive step |
| Timestamp | Exact frame | Nearest keyframe | Exact decoding can cost as much as the embed |
| Sampling | 2 s / cap 60; 10 s / cap 20; hard stop | 5 s, cap 30, interval stretches | Bounded cost, long videos covered end to end |
| Grouping | One tile per moment | One tile per video, best frame | A video cannot fill the grid |
| Frame extraction | Media3 `FrameExtractor` | `MediaMetadataRetriever` | No dependency in `:data`; Media3 stays in `:app` |
| Gate units | Gates count items | Gates count work units; labels count items | A long video costs 30 embeds, a photo one; the gates are about time |
| Video tile tap | Open the Viewer with a video ID | Open the video externally via Open with until slice 13 (interim) | The Viewer resolves IDs through MediaStore.Images, so a video landed on the missing-photo placeholder; proper video pages arrive in slice 13 (U-VIEW 10) |
| `FailureLog.failureKinds()` | Add a read-only failure API and the `ReconcileIndex` parameter | Approved | Failure-only rows have no vector row to classify or find; reconcile and the run's removal step need them to prune (slice 12 Task 0) |
| `VideoThumbnail` | `VideoThumbnail(id)` | `VideoThumbnail(id, volume)` — approved | Non-primary volumes need their own content URI (slice 12.1) |
| Failure rows on an unmounted volume | Add a volume column to `index_failure` | Known limitation: failure-only rows are pruned as not exposed; attempts restart on remount, no vectors are lost. Add the volume column at the next schema migration that is already happening for other reasons | `index_failure` has no volume column and no standalone migration is planned (slice 12.1) |
| Folders sheet video counts | Show "N photos · M videos" in the results folder sheet | Deferred to the type-chip/folders follow-up | Video counts are not needed for the type filter itself; the excluded-folders screen already shows both (slice 12.1) |
| Find similar on a video name match | Use the first stored frame (the contract fallback) | A name match with at least one indexed frame is enabled using its **earliest indexed frame**; disabled only when it has no frames (patch 13.2, B4). The `:domain` fallback stays but is never sent | The earlier slice-13 rule disabled it even for an indexed video, which read as "Not indexed yet"; the earliest frame is deterministic and is not the arbitrary first *stored* frame |
| Media3 version | 1.11.1 (the rev. 4.0 pick), 1.12.0-alpha02 | 1.11.1, latest stable | Re-checked on 2026-11-04; it needs no compileSdk, AGP or Kotlin change (minSdk 24, app 33) |
| Video estimate helper | In `:data` with the catalog reads | `:domain` `VideoIndexEstimate`, next to `EtaEstimator` | It is pure over `MediaItem` work units, and U-ETA 8 belongs with the ETA tests; `:data` and `:app` call it |
| Settings "Storage used" and the video index | A separate byte size | Model MB, index-database MB, then "Video index: N videos · M frames" when videos are on | Room is one database, so a separate video byte size does not exist; the item and frame counts are the honest split |
| Limited-access copy with videos | A separate surface set | The same surfaces get a "photos and videos" string variant selected by `indexVideos`; counts stay items | One presentation rule, two wordings; the counts already include videos |
| Player error UI | A dedicated player-error page | One `viewerErrorLine(PLAYER, …)` and the existing missing-item placeholder (superseded in 13.4 C) | The page is unusable either way; a second error surface adds strings for no benefit |
| Viewer playback placeholders | Reuse "no longer available" for every player failure | **Missing** (not in MediaStore/no access) and **unplayable** (player error on an existing item) are separate; unplayable says "This video can't be played" and keeps Info and Open with | A deleted file and a corrupt file have different remedies; the missing wording was wrong for a file that still exists (13.4 C) |
| Zero-frame video | Retry it three times like any failure | Final failure on the first attempt; counts as skipped and stores no video row | A video with no decodable frame can never index; three silent retries made a corrupt file look healthy (13.4 C) |
| Foreground catalog changes | Wait for the next activity resume/app open | A process-STARTED MediaStore ContentObserver for images (and videos while `indexVideos` is on) debounces ~1.5 s and runs `ReconcileIndex`; it never requests a run itself | In split screen the app can stay visible without an activity resume; pending stayed stale after another app deleted an item (13.6 A) |
| Prune paths | Each delete path writes the scope separately | One `pruneAndWriteEligibility` helper deletes the rows/frames/failure rows and writes the eligible scope in the same suspend call; reconcile and the run's removals use it | The invariant "no indexed count changes without the scope" is enforced in one place instead of being remembered at every call site (13.6 A) |
| Failure-row retry signal | Size or `DATE_MODIFIED` also retries | Below 3 attempts the next run retries anyway; a skipped item retries only on a `GENERATION_MODIFIED` change, a reindex, or manual "Retry skipped". Size/date alone keep the row and do not retry a skipped item | MediaStore's generation is the documented change detector; a copy that leaves the generation unchanged is still the same item (13.6 B, current behaviour confirmed) |
| Video estimate per-video term | Add a per-video extraction term (open item 14) | Keep 0.9 s/work unit with no per-video term | D-25 confirmed the estimate accurate on device (2026-11-05); the range already covers extraction |
| Video info rows | Only the photo rows | Date, size, resolution, duration, path, "Opened at", "Frames indexed", then the index rows; the backend is the opened frame's | The frame that was opened is what find similar uses, so its backend is the informative one |
| App name | Keep "Semantic Photo Search" | Rename to **Hanin**, subtitle "Find photos and videos by describing them", in thumbnails, launcher, About/onboarding and docs | Branding decision (2026-11-07); no public installs and the old name is not reserved |
| Application ID | Keep `io.github.aymanmh.semanticphotosearch` | `io.github.aymanmh.hanin`; Kotlin package and namespace unchanged at 14.1; keystore/alias unchanged; dev phone uninstalls the old app and indexes once | The new name owns the ID; no public installs, so the uninstall/re-index is accepted. Everything built from `${applicationId}` follows automatically; the hard-coded notification action, scripts and docs change by hand |
| Help | Online docs or a WebView | Static, offline expandable cards from string resources; Settings → Help, an About link, and one deep link from the empty results state | The app has no network except the model download and no WebView; the copy ships with the APK |
| Pending terms | Live indexed count minus the stored eligible count (two sources) | Keep the two terms and clamp pending at 0; no contract change | Making both terms come from one live source would need the catalog in the banner/fraction derivation (a new dependency and contract change, plus a possible MediaStore read on every progress tick); it fails the "tiny" test, so it is accepted |
| Lint severity | All lint output non-fatal | Errors fail `check`, and `app/lint.xml` promotes the whole Security category to error; other warnings stay reported | Security regressions should block a release; the old non-fatal setting let the two existing Security warnings pass (slice 14.3) |
| Theme palette | Keep the cool-blue fallback schemes, or replace them | Fallback schemes only, derived from the icon masters: navy `#1F2133` primary/surfaces, amber and rose accents; dynamic color stays on for API 31+ | The fallback should match the icon, not the old blue; the device already follows the system palette. Text roles are ≥ 4.5:1 and dividers/icons ≥ 3:1 in both modes (14.5.2) |
| Kotlin package | Keep `io.github.aymanmh.semanticphotosearch` | Move source/test packages and the namespace to `io.github.aymanmh.hanin`; the three WorkManager Worker classes keep their old packages | WorkManager persists worker FQNs. All three unique works use `REPLACE`/`UPDATE`/`APPEND_OR_REPLACE` (no `KEEP`), and keeping the three class names stable lets any stored spec resolve after update without a migration or cancellation (14.5.4) |
| Gradle deprecations | Upgrade AGP/KSP/Gradle to remove the warning, or accept it | Our git version lookup now uses `providers.exec`; the remaining `Configuration.setVisible` warning is left because AGP 9.4.0 and KSP 2.3.12 emit it, and the tested stable patches (AGP 9.4.1, KSP 2.3.13) still emit it | No stable plugin release fixes it yet; a Gradle/AGP major jump is out of scope (14.5.3) |
