# Slice 8: Onboarding and model download

**Prerequisites:** slices 0–7, patches 7.1–7.2 (slice 7 closed 2026-10-25). **Next:** slice 9.

**Status: closed 2026-10-27** after review patches 8.1–8.4 and device QA on the S22 and S24 (`manual-qa.md`). Closing notes are at the end of this file.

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

## Closing notes (patches 8.1–8.4, closed 2026-10-27)

**Patches.** 8.1: review follow-ups (mobile-data re-enqueue, separate `.import.part`, one failure-notification path, first index no longer lost between onboarding and the download finishing). 8.2: device-QA findings (onboarding state restore, five permission states, clickable Excluded Folders, reconcile and purge on revoke, backend decision and run-start logging, replay of a dropped update trigger, Resume label, completion count). 8.3: persisted onboarding step, 10 s download backoff and `ModelDownloadPhases` timing logs, shared `SearchableCount`, reconcile over-purge guard, deferred service triggers, queued-run banner text. 8.4: the limited-access banner reads `SearchableCount`.

**Verified on device (S22 and S24).**
- Onboarding: resume after exit at every stage, permission states (deny once, deny twice then Open Settings, grant, partial, partial with zero photos then Select more), Excluded Folders toggle and persistence.
- Revoke and reconcile: "Don't Allow" purge, re-grant recovery, revoke from the shade, and limited → full with a paused run. The paused run was resumed by the owner; the queued full-library job then started promptly on the GPU.
- Model download: network loss (waits, then resumes by itself), kill and reopen, Resume label, re-tap Download. The Android 15+ `dataSync` timeout was confirmed by the owner (device, API level and trigger method still to be recorded in `manual-qa.md` case 15).
- Counts: completion notification, indexing banner, progress details and the limited-access banner all show N−M after excluding M of N (`manual-qa.md` cases 25a, 25b).

**Accepted behaviour (not bugs).**
- Kill mid-download: the download page shows **Retry** (the work ends `FAILED`) and continues from `.part` at once. The suspected cause, `setForeground` failing on a background restart before the battery exemption exists, is inferred from code and not measured; the `ModelDownloadPhases` log (`worker_start` without `foreground_set_done`) would confirm it.
- A paused run keeps its slot. A queued full-library job starts when it ends, and the banner says so. Preemption is not implemented.
- Backend rule as documented: bulk runs (`FIRST_INDEX`, `REINDEX`, service) use the GPU; update runs (`APP_OPEN`, `PERIODIC`, `RETRY_SKIPPED`) use the CPU and escalate to the service above 500 pending. Adding 100 photos therefore takes about 100 s (~1 s/photo). A threshold change belongs in a separate patch.
- The limited-access banner reads 0 until indexing starts (indexed ∩ eligible, not the selection size). Slice 9 replaces the banner.
- Dev tools "Photos in library" is the count the OS exposes before exclusions (for example 15 with 13 eligible). Left as is by decision.

**Deferred or proposed.**
- Limited-access banner and notification rework: slice 9.
- Top-K exclusion filtering: `excludedBucketIds` in `SearchFilters`, applied in `CacheSnapshot.matchesFilters`. A contract change that needs approval. Today excluded rows are dropped at display time only, so a query can return up to min(k, e) fewer results until a run removes the vectors (the next run under limited access; under full access after the 10-minute confirmation when the removal is above 30% of the index and above 500 photos).
- Auto-resume after a kill instead of Retry (optional).

**JVM-tested only (no on-device check).** The reconcile over-purge guard (defer when exposed is empty or below 50% of the index, 2-minute window); a deferred `FIRST_INDEX`/`REINDEX` with the bulk flag re-armed; `photoPermissionAsked` written on the dialog result.

**Contract changes.** `AppSettings.photoPermissionAsked` / `photo_permission_asked` (8.2) and `AppSettings.onboardingStep` / `onboarding_step` (8.3), both additive. New use cases `ReconcileIndex` and `SearchableCount` (additive). See `code-contracts.md` Rev. 2.7 and 2.8.

**To fill in by hand.** Device, Android version and trigger method for `manual-qa.md` case 15; the Android version of each test device.
