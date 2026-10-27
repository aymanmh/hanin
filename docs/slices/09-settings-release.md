# Slice 9: Settings, About and release

**Prerequisites:** slices 0–8 (including 1a). **Next:** none (phase 1 complete, pending the open items in `spec.md` §11).

## Read first
- `spec.md` §4.1 (partial-access banner), §4.7, §4.8, §5.3 (model change), §8.3, §12
- `code-contracts.md` §1.5a (`IndexingControl`, `ModelFiles`), §1.6, §1.9 (`ChangeModel`)
- `runtime-behaviour.md` §6.4
- `slices/08-onboarding-model.md` (partial-access banner and on-resume re-check)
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

## Not in this slice
- Public eval set and calibration, Play/F-Droid packaging.

## Tests
U-CHANGE (1–4), in `:domain`. U-WORK (1–2), the pure constraint helper. U-PA (1–6), the pure limited-access presentation function, in `:domain`:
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
- [ ] D-15 (human, Android 14+): limited access with 5 photos → intro card; × survives a restart and the placeholder shows the count. A query with no match shows "No matches in your 5 selected photos". **Add photos** from the footer updates the count and the index. Deselect everything → zero-access state. Allow all → no limited-access UI; downgrade to selected photos in system settings → intro card again. The Settings row subtitle is right in each state. With full access permanently denied, **Allow all** opens the app's system settings.
- [ ] `scripts/release.sh` run once against a test tag on a fork or a draft release.
