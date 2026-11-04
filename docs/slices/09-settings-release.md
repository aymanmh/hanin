# Slice 9: Settings, About and release

**Prerequisites:** slices 0–8 (including 1a). Slice 8 closed 2026-10-27; read its closing notes for what was deferred to this slice. **Next:** none (phase 1 complete, pending the open items in `spec.md` §11).

## Read first
- `spec.md` §4.1 (partial-access banner), §4.7, §4.8, §5.3 (model change), §8.3, §12
- `code-contracts.md` §1.5a (`IndexingControl`, `ModelFiles`), §1.6, §1.9 (`ChangeModel`)
- `runtime-behaviour.md` §6.4
- `slices/08-onboarding-model.md` (partial-access banner, on-resume re-check, closing notes)
- `test-plan.md` U-CHANGE, U-WORK, D-13, D-14

## Goal
Every user-facing setting works, About is complete with log export, and a signed release APK can be produced and published by one script.

## Build

**`:domain`**
- `ChangeModel` body (the class already exists from slice 1), exactly as `code-contracts.md` §1.9:
  1. `ModelFiles.verify()`; on failure throw `ModelVerificationException` and change nothing.
  2. Inside `IndexingControl.withIndexingStopped`: `resetFor(IndexMetadata.from(descriptorFor(new), now))`, then the settings update, then `ModelEngine.unload()`.
  3. `request(REINDEX)`.
- Add `FakeIndexingControl` to the domain fakes.

**Settings (`:app`)**
- Excluded folders (same list as onboarding). A change requests an `APP_OPEN` run, which removes or adds photos through the normal guarded diff.
- Search history: toggle, Clear.
- Storage used: model file size, database size.
- Clear index (with confirmation) = `ChangeModel(current visionTokens)`.
- Delete model / Replace model (download or import again); never wipes the index.
- Retry skipped photos (`FailureLog.clearAll` + `RETRY_SKIPPED`).
- **Advanced**, behind a warning screen:
  - updates only while charging;
  - backend Auto/GPU/CPU, written through `SettingsRepository` (the same path as the dev-tools selector from patch 6.1; the mode also sets the UI preload backend);
  - Quality 70/140, with the warning text from `spec.md` §4.7. Changing it calls `ChangeModel(newTokens)`. The 140-token index uses the default scoring thresholds until E-2 calibrates it.
- When "updates only while charging" changes, re-enqueue the periodic `UpdateWorker` with `ExistingPeriodicWorkPolicy.UPDATE` (slice 5 enqueues with `KEEP`). Extract the constraint decision into a pure helper and add a unit test for it (U-WORK).
- Replace the slice-6 "Rebuild index" stub with `ChangeModel(current visionTokens)`.

**Limited photo access (`:domain`, `:app`; replaces the slice-8 banner)**

The persistent "Only N photos are searchable" banner reads like an error, but limited access is a deliberate choice. Replace it with lighter surfaces. The slice-8 behaviour underneath stays unchanged: access and the selected-ID set are re-checked on every resume, and a change requests `APP_OPEN`.

Wording: the app knows only how many photos were selected, never the device total. Copy always says "selected photos", never "searchable" (the indexed count lags the selection) and never "N of M". All strings in resources.

Surfaces by `PhotoAccess`:
- `FULL`: none of the surfaces below.
- `PARTIAL` with N ≥ 1 selected:
  - **A. Intro card** (Home only, below the search bar), shown while `partialAccessIntroDismissed` is false. Neutral card, not a warning. Title "You've shared N photos", body "Search looks only through photos you choose. You can add more anytime.", buttons **Add photos** / **Allow all**, close ×. × sets the flag; so does either button once access actually changes.
  - **B. Scope hint**, always shown. Home: the search-bar placeholder becomes "Search your N selected photos". Results: one line of small text in the header, "Searching N selected photos · **Manage**"; Manage opens sheet F.
  - **C. End-of-results nudge** (Results), not dismissible. With results: a footer after the last item, "Not finding it? You're searching N selected photos." with **Add photos**. With no results: the empty state "No matches in your N selected photos." with **Add photos** / **Allow all**.
- `NONE`, or `PARTIAL` with 0 selected:
  - **E. Zero-access state** on Home, not dismissible: "No photos to search yet" / "Choose which photos to search, or allow access to all of them." with **Choose photos** / **Allow all**. A–C hidden.
- **D. Settings row "Photo access"**, in every state. Subtitle "All photos" / "N selected photos" / "No photos"; tap opens sheet F.
- **F. Photo access sheet** (from B and D): the current state in one sentence; **Add or change selected photos** (re-request, shows the system picker); **Allow access to all photos** (the onboarding permission request; if permanently denied, open the app's system settings); the line "Photos never leave your device."

Data and domain:
- New key `partial_access_intro_dismissed` (Boolean, default false) → `AppSettings.partialAccessIntroDismissed`, read and written only through `SettingsRepository`.
- Reset rule: when the resume re-check sees `FULL` or `NONE` (including 0 selected), set the flag to false, so the next time access becomes `PARTIAL` (for example a later downgrade from full access) the intro card shows once more.
- A pure function in `:domain` decides the surfaces. Input: access, selected count, the dismissed flag, and the result count (null on Home). Output: intro card, scope hint, results footer or results empty variant, zero-access state. Home, Results and Settings all use it.
- Remove the slice-8 banner composable and its always-on condition.

Docs to update with this change: `spec.md` §4.1 (replace the "persistent banner" line), §4.3 and §4.4 (the hint and nudge), §4.7 (Photo access row); `code-contracts.md` §4 key table and `AppSettings`; `test-plan.md` U-PA and D-15.

**Debug: similarity score overlay (`:app`, debug and benchmark builds only)**

A quick way to check search quality on the phone: a toggle that draws each result's similarity score on its thumbnail.
- Reuse the overlay already implemented in the benchmark app instead of writing a new one. First locate it and report where it lives (the separate spike app or the `benchmark` build type) and whether it can be shared without copying.
- Present only in debug and benchmark builds. The release build contains no toggle, no overlay code path that can be switched on, and no new strings.
- Toggle: a switch in the dev tools, plus a quick toggle on the results screen (for example a menu item or a long-press), also debug/benchmark only. The state persists across restarts in a debug-only store; if it needs a key in `AppSettings`, flag that as a contract addition.
- The score is the one `topK` already returned. Check whether the result row model carries it; if not, add it as an app-internal field (no `:domain` signature change without flagging it first).
- The overlay shows the score with two decimals on the thumbnail corner. It must not change layout, ranking, the divider or tap behaviour. Rows found only by file name have no similarity score and show nothing. Open question: show the score in the Viewer too.
- With the toggle off nothing is composed and no extra work is done.

**About (`:app`)**
- Version name/code.
- GPL-3.0 notice with a link to the license, and the GitHub link.
- Model license notice: "EmbeddingGemma 2 by Google, licensed under the Apache License 2.0" plus the full Apache-2.0 text, per `spec.md` §4.8.
- Third-party licenses as a static list in resources (library name, license, URL) for every runtime dependency in the catalog.
- **Export logs:** zip `filesDir/logs/` and share via `ACTION_SEND` (FileProvider). Nothing needs scrubbing before zipping, because the logging rules already keep names and paths out. The report must confirm that a grep of a real log for `/storage/` and common photo extensions finds nothing.

**Release**
- `versionName` from the latest git tag `vX.Y.Z` (`git describe --tags --abbrev=0`), `versionCode = X*10000 + Y*100 + Z`. Builds without a tag fall back to `0.0.0-dev` / 1.
- Release signing already exists (slice 1a). The release script fails early if the `SPS_RELEASE_*` properties are missing, instead of publishing an unsigned APK.
- `scripts/release.sh`, in this order:
  1. `./gradlew check`
  2. `assembleRelease`
  3. `apksigner verify`
  4. copy to `dist/semantic-photo-search.apk` (stable asset name, never changes) and write its `sha256sum`
  5. `git tag vX.Y.Z && git push --tags`
  6. `gh release create vX.Y.Z dist/semantic-photo-search.apk dist/semantic-photo-search.apk.sha256`

  The script stops at the first failure; the tag is created only after the build succeeded.
- Review `proguard-rules.pro`; add rules only for problems found in D-14.

## Carried over from slice 8

The slice-8 limited-access banner (`PartialAccessBanner`) is replaced by the surfaces above. Notes from the slice-8 patches:
- Patch 8.4 fed the banner from `SearchableCount` (indexed ∩ eligible), so it read 0 until indexing started. The new copy deliberately says "selected photos", so none of that carries over. Remove the composable; check whether `SearchUiState.searchableCount` is still used by the indexing banner before removing it. `SearchableCount` itself stays.
- The "Select more" flow must keep working without an app restart: the resume re-check requests `APP_OPEN` (verified in slice 8, `manual-qa.md` case 5).
- The first-time "Photo access" sheet reuses the permission states from slice 8 (`PhotoPermissionState`: full, partial, partial-empty, denied-can-ask, denied-permanent), including the "Open Settings" path.

Optional, only if wanted (none is required for this slice):
1. **Top-K exclusion filtering** (contract change): see the slice-8 closing notes. Worth doing if users see short result lists after excluding a large folder.
2. **Auto-resume after a kill** instead of Retry. Confirm the cause with the `ModelDownloadPhases` log first.
3. **On-device checks** for the JVM-only slice-8 items, once there is a way to trigger them.
4. **Update-run backend threshold:** reconsider the CPU rule for update runs below 500 pending photos.

## Not in this slice
- Public eval set and calibration, Play/F-Droid packaging.

## Tests
U-CHANGE (1–4), in `:domain`. U-WORK (1–2), the pure constraint helper. U-DBG (1–2), the debug score overlay, in `:app`. U-PA (1–6), the pure limited-access presentation function, in `:domain`:
1. `PARTIAL`, N ≥ 1, not dismissed → intro card and scope hint.
2. `PARTIAL`, N ≥ 1, dismissed → scope hint only.
3. `PARTIAL` on Results: 0 results → empty variant; results → footer.
4. `NONE`, or `PARTIAL` with 0 selected → zero-access state; A–C hidden.
5. `FULL` → no limited-access surfaces.
6. Reset rule: `FULL` or `NONE` clears the flag; the next `PARTIAL` shows the intro card again.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-13 (human): 70 → 140 → 70 rebuilds the index each time; search works on the partial index meanwhile.
- [ ] D-14 (human): release APK installs, loads the model, embeds a photo and a query, every screen opens.
- [x] D-16 (human, debug or benchmark build; **passed 2026-10-27**): the score overlay toggle works from the dev tools and the results screen, survives `am kill`, and is absent from the release build.
- [x] D-15 (human, Android 14+; **passed 2026-11-04**): limited access with 5 photos → intro card; × survives a restart and the placeholder shows the count. A query with no match shows "No matches in your 5 selected photos". **Add photos** from the footer updates the count and the index. Deselect everything → zero-access state. Allow all → no limited-access UI; downgrade to selected photos in system settings → intro card again. The Settings row subtitle is right in each state. With full access permanently denied, **Allow all** opens the app's system settings.
- [ ] `scripts/release.sh` run once against a test tag on a fork or a draft release.
