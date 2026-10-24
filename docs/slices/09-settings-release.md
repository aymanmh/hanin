# Slice 9: Settings, About and release

**Prerequisites:** slices 0–8 (including 1a). **Next:** none (phase 1 complete, pending the open items in `spec.md` §11).

## Read first
- `spec.md` §4.7, §4.8, §5.3 (model change), §8.3, §12
- `code-contracts.md` §1.5a (`IndexingControl`, `ModelFiles`), §1.6, §1.9 (`ChangeModel`)
- `runtime-behaviour.md` §6.4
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
U-CHANGE (1–4), in `:domain`. U-WORK (1–2), the pure constraint helper.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-13 (human): 70 → 140 → 70 rebuilds the index each time; search works on the partial index meanwhile.
- [ ] D-14 (human): release APK installs, loads the model, embeds a photo and a query, every screen opens.
- [ ] `scripts/release.sh` run once against a test tag on a fork or a draft release.
