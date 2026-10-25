# Slice 8: Onboarding and model download

**Prerequisites:** slices 0–7, patches 7.1–7.2 (slice 7 closed 2026-10-25). **Next:** slice 9.

## Read first
- `AGENTS.md` (hard rules, including Bundle-storable Compose keys and deterministic coroutine tests, both added after slice 7)
- `spec.md` §3.1, §4.1 (partial-access banner), §4.2
- `runtime-behaviour.md` §2 (ABORTED), §4.1, §5 (all), §6.1, §6.3
- `code-contracts.md` §1.5a (`ModelDownloadPrefs`), §2.1, §4 (`onboarding_done`, `battery_exemption_asked`, `mobile_data_allowed_for_download`)
- `test-plan.md` U-DL, U-MODEL, U-SET 4, D-5b, D-11, D-12

## Goal
A fresh install gets from zero to indexing without adb: permission, model download or import, optional folder exclusions, notifications and battery exemption, start.

## Build

**`:data`**
- `ModelDownloadPrefsImpl : ModelDownloadPrefs` over the `mobile_data_allowed_for_download` key, Hilt-bound. The onboarding screen and `ModelDownloadWorker` use this interface; no other code touches the key.
- `ModelDownloadWorker` per `runtime-behaviour.md` §5.2: space check, `UNMETERED` by default (`CONNECTED` once mobile data is approved), `setForeground` type `dataSync`, OkHttp with redirects and `Range` resume, progress as `WorkInfo` progress, size + SHA-256 verify, atomic rename, one automatic full retry on hash mismatch, `Result.retry()` on network errors. The decision logic (U-DL) is a pure function so it can be unit-tested without a server.
- Model import from a SAF `Uri` into `.part` with the same verification (§5.3).
- Model state on start (§5.4): `READY`/`MISSING`; `MISSING` disables search and indexing with a "Download model" action. Never touches the index.
- Permissions added: `INTERNET`, `ACCESS_NETWORK_STATE`. (`FOREGROUND_SERVICE_DATA_SYNC` is already in the manifest since slice 5.)

**`:app` onboarding flow** (shown until `onboarding_done`)
1. Photo permission (both permissions together). Explains why; handles "Select photos".
2. Model: "Download (388 MB) from Hugging Face. This is the only time the app uses the internet." Wi-Fi by default; on mobile data, ask with the size. Progress, pause/resume via WorkManager, errors with retry. "Import from file" alternative.
3. Excluded folders (optional): folders with counts, nothing excluded by default, Skip. List keys are the bucket ID (`Long`), as in the search screen's folder sheet.
4. Notifications permission (`POST_NOTIFICATIONS` at runtime), then the battery-optimization exemption with a one-paragraph reason. Declining is allowed; `battery_exemption_asked` is stored.
5. Start: starts `FIRST_INDEX`, lands on Home with the banner. The ETA follows the range-then-single rule.

**Elsewhere in `:app`**
- Failure notifications on `indexing_done` for model missing and photo permission lost (`runtime-behaviour.md` §6.3).
- Android 14+ partial access: persistent banner on Home and Results "Only N photos are searchable" with **Select more** (re-request) and **Grant full access** (app settings). Access is re-checked on every resume; a change triggers an `APP_OPEN` run.
- Re-ask for the battery exemption in context: when the Samsung delay flag (slice 5) is set and the exemption is missing.
- Model-missing state anywhere: a clear screen/banner with Download and Import.

**Dev tools:** keep the external-files model install from slice 2 (useful for testing); add "reset onboarding".

## Not in this slice
- Settings and About screens (slice 9).

## Tests
U-DL, U-MODEL, U-SET 4.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-11 (human): fresh install of the benchmark build without adb → onboarding → Wi-Fi download → indexing starts; airplane mode only blocks the download step.
- [ ] D-12 (human): partial access with 10 photos, then select more, then narrow; the index follows.
- [ ] D-5b (human): revoke photo permission part-way through a first index, re-grant, reopen; the remaining photos are indexed (an `ABORTED` run clears the bulk flag, so this relies on `APP_OPEN` and the > 500 escalation to the service).
- [ ] Corrupting a `.part` file (human, via adb on the debug build) leads to the mismatch path and one automatic retry.
