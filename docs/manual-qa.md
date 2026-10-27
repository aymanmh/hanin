# Manual QA — slice 8 (patches 8.2–8.4)

Device QA script for the Galaxy S22 and S24. Record the Android version of each device; partial
photo access needs API 34+, so the limited-access cases only count on a device that has it. Fill in the device, the Android version and the result for
every row; the last column records device-specific differences (backend CPU/GPU, indexing speed,
Excluded Folders behaviour). `benchmark` build unless a row says otherwise.

Useful commands while reproducing:

```bash
adb shell am get-standby-bucket io.github.aymanmh.semanticphotosearch
adb shell dumpsys jobscheduler | grep -A12 io.github.aymanmh.semanticphotosearch
adb shell am kill io.github.aymanmh.semanticphotosearch
adb shell settings put global always_finish_activities 1   # "Don't keep activities"; 0 to undo
adb shell dumpsys activity services io.github.aymanmh.semanticphotosearch   # foregroundServiceType
```

## Onboarding and permissions

| # | Case | Steps | Expected result | Device | Android | Pass/Fail | Differences / notes |
|---|---|---|---|---|---|---|---|
| 1 | Fresh install | Uninstall, install the benchmark build, open the app. | Onboarding at step 1; after granting photos → step 2; download → folders → notifications → start; indexing starts; Home shows the banner. | | | | |
| 2 | Deny once, relaunch | Step 1 → deny the permission dialog once; force-stop; reopen. | Step 1 again, "Allow photo access" still actionable (rationale can be shown); no dead end. | | | | |
| 3 | Deny twice → Open Settings → grant | Deny twice until the button changes; tap **Open Settings**; allow Photos; come back without restarting. | Button says "Open Settings" with an explanation after the second denial; returning with the grant advances to step 2 automatically. | | | | |
| 4 | Partial grant | On the system dialog choose **Select photos** and pick a few. | Onboarding continues (step 2); Home shows the always-visible limited-access notification (deferred redesign, unchanged); indexing indexes only the selected photos. | | | | |
| 5 | Partial with zero photos → Select more | Choose **Select photos**, select none, finish onboarding; from Home open the notification's **Select more**, pick photos, return. | Onboarding completes; after **Select more**, indexing starts without an app restart (reconcile → `APP_OPEN`), and the new photos become searchable. | | | | |
| 6 | Background at every stage | Background/return at steps 1, 2 (mid-download), 3, 4 and 5; repeat with "Don't keep activities" on; repeat after `am kill`. | Background-and-return shows the same step; at step 2 the download keeps running with live progress. | | | | |
| 6a | Exit at each stage with a READY model | Install the model, then at steps 2 (READY), 3, 4 and 5 swipe the app away from recents; relaunch; repeat after force-stop. | The flow resumes at the furthest-reached stage (never back at step 2/MODEL when the model is READY); the permission grant still clamps back to step 1. (8.3 A) | | | | |
| 6b | Exit at step 3/4/5 and revoke | Reach step 4, swipe away, revoke Photos in system settings, relaunch. | Step 1 (PHOTOS) because the permission is gone; granting again resumes at the furthest-reached stage. | | | | |
| 7 | Download, pause, label | Step 2: Download, wait for bytes, Pause. | Primary button says **Resume download** (not Download); tapping it continues from the same bytes. Same on the Home model card after a paused download. | | | | |
| 8 | Re-tap Download | Tap Download twice quickly / background mid-download and return. | One download only (unique work); progress is not reset; logging shows one worker. | | | | |

## Model download

| # | Case | Steps | Expected result | Device | Android | Pass/Fail | Differences / notes |
|---|---|---|---|---|---|---|---|
| 9 | Airplane mode mid-download | Start on Wi-Fi, enable airplane mode mid-download, wait. | Download fails/waits; `.part` kept; disabling airplane mode resumes with a `Range` request (bytes continue, not 0). | | | | |
| 10 | Toggle mobile data mid-download | Wi-Fi off, mobile only: start the download → "Waiting for Wi-Fi"; tap **Download over mobile data**. | The download starts with `CONNECTED` and continues from the existing `.part`; the wait label changes; no second download. | | | | |
| 11 | Kill mid-download | Start on Wi-Fi, `am kill`, wait 3 s, reopen while it downloads: `adb logcat -s ModelDownloadPhases:I > dl.log` from before the kill. | **Known behavior (accepted by the owner, patch 8.4):** the download page shows **Retry** (the WorkInfo comes back `FAILED`, not `ENQUEUED`; see the report); Retry continues from `.part` immediately. The 8.3 phases in the log identify the failed step. | | | | |
| 11a | Resume phase timings (B) | Run case 11 (kill) and case 9/10 (network loss) with `adb logcat -s ModelDownloadPhases:I` capturing. Record, per device: `process_start` → `workmanager_init` → `enqueue`/worker `worker_start` → `part_length_read` → `request_sent` → `response_headers` → `first_byte_written`, and the `retry_scheduled` line for the network path. Also during a gap: `adb shell am get-standby-bucket <pkg>` and `adb shell dumpsys jobscheduler \| grep -A12 <pkg>` (stop reason). | The phase table shows where the ~20 s goes; compare S22 and S24. Excluded: no `.part` hash before `request_sent`. (8.3 B) | | | | |
| 12 | Swipe-away mid-download | Start, swipe the app from recents, wait, reopen. | Work continues in the background; on return, the step and progress are correct and the download resumes. | | | | |
| 13 | Wrong file import | Step 2 → Import from file → pick any non-model file. | "This isn't the expected model file"; `.import.part` is removed; the model is still missing; onboarding still works. | | | | |
| 14 | Kill mid-import | Start an import, `am kill` during the copy, reopen. | No download is resumed; the model stays missing (or the old model stays); a stale `.import.part` is gone after the next app start; a second import succeeds. | | | | |
| 15 | Android 15+ `dataSync` timeout | **Passed, confirmed by the owner** (regression check only). Record the device, Android version and the trigger method used. | Download stops without a crash; `.part` kept; the work resumes later from the same bytes (or a resumable state). | | | | Method: |
| 16 | Completion notification | Wait for the first index to finish. | "N photos are searchable now" with N equal to the in-app indexed count; "1 photo is searchable now" for exactly one. | | | | |

## Indexing, access and reconcile

| # | Case | Steps | Expected result | Device | Android | Pass/Fail | Differences / notes |
|---|---|---|---|---|---|---|---|
| 17 | Revoke "Don't Allow" after indexing | Finish an index; revoke Photos in system settings; reopen the app. | The app does not show stale results; the index is purged (in-app indexed count 0 / index metadata reset); the permission step offers the right state; no broken thumbnails. | | | | |
| 18 | Revoke then re-grant | After case 17, grant full access again and let it index. | The index is rebuilt from scratch; search works again; no crash; no duplicate notifications. | | | | |
| 19 | Revoke from the notification shade while foreground | While Home is in the foreground, open system settings from the notification shade, revoke Photos, return. | Re-check on resume: results cleared, index purged; the failure is visible (the banner or, on Settings/Viewer, a notification — foreground suppression applies only while the banner is on screen). | | | | |
| 20 | Limited → full with a paused run | Limited access, start indexing, pause; grant full access; resume. | The remaining limited-access photos finish (backend not re-evaluated mid-run, by design); while the paused limited run holds the slot the banner says **"Full library queued, starts when the current run finishes"** (8.3 F); right after the run ends the full-library job starts promptly (the access change is replayed). | | | | Replayed full job backend (CPU/GPU), from `Indexing run start: job=… reason=… access=…`: |
| 21 | Limited-access backend and speed | Limited access with ~100 photos, fresh index. | The first index (service) runs on GPU; a later update run (app open) runs on CPU by the documented AUTO rule. Record the backend and ms/photo from the banner/log for both. | | | | |
| 22 | Full-access backend and speed | Full access, fresh index. | GPU, record ms/photo. Compare the S22 with the S24: if one of them also runs full-access on CPU, record the run-start log's reason (`auto_after_gpu_failure` / `gpu_unavailable`). | | | | |

## Excluded folders, reset and notifications

| # | Case | Steps | Expected result | Device | Android | Pass/Fail | Differences / notes |
|---|---|---|---|---|---|---|---|
| 23 | Excluded Folders toggle | Onboarding step 3: tap a folder row and its checkbox. | The checkbox toggles from a row tap and from the checkbox; nothing else on the row is selected. Skip keeps nothing excluded. | | | | |
| 24 | Excluded Folders persistence | Exclude a folder, finish onboarding, background/return, `am kill`, reopen Settings (or re-enter via dev-tools reset). | The exclusion is still selected; the diff excludes the folder's photos (`last_excluded_count` / banner "Excluded N") and the photos are not indexed. Under limited access the list only contains folders of the selected photos. | | | | |
| 25 | Reset onboarding notification count | Dev tools → reset onboarding; finish again without changing photos; wait for the first index. | The notification says "Index up to date, N photos searchable" with the in-app count (not "0 photos"). Add one photo → the next first index says "1 photo is searchable now". | | | | |
| 25b | Limited-access banner across all surfaces | Limited access, select N photos, exclude M of them; finish onboarding and let indexing settle. | The always-visible limited-access banner, the indexing banner, the progress details and the completion notification all show **N−M**. Change the selection or the exclusions and confirm the limited-access banner follows. Layout/buttons unchanged. (8.4 C) | | | | |
| 25a | Exclusions and the searchable count (C) | Index a folder of ≥3 photos, then set the folder excluded (dev tools reset onboarding keeps the index; or Settings, whichever exists), let the next run settle. | The completion notification and the in-app "Indexed" count agree (excluded photos not counted); the excluded photos do not appear in any search result while their vectors are being removed; the count for a 1-photo result is singular. (8.3 C) | | | | |
| 26 | Reset onboarding clears the pending first index | Dev tools → reset onboarding before the first index has run (fresh reset), kill and reopen. | No `FIRST_INDEX` from the previous onboarding runs behind the new flow; the new onboarding's Start starts it once. | | | | |
| 27 | Failure visible in the foreground | While Home is resumed, cause a failure (revoke Photos) → banner shows it, no notification. While Settings or the Viewer is resumed, revoke Photos → a notification is posted because the banner is not on screen. | Both behaviours are correct; no duplicate notification with the same content. | | | | |

## Run log (owner-reported, 2026-10-27)

Summary of the device run after patches 8.2–8.4, as reported. Per-row device and Android version were not recorded; fill them into the tables above.

- Onboarding and permissions: cases 1–5, 7 and 8 passed. Case 6 failed after 8.2 (leaving the app at any stage returned to step 2); fixed in 8.3 and the 8.3 resume-at-step check passed.
- Model download: all cases passed. The ~20 s resume delay after network loss is gone (10 s backoff, 8.3). After a kill the page shows **Retry**, which continues from `.part` at once; accepted (case 11).
- Indexing, access and reconcile: cases 17–22 passed. In case 20 the paused limited run was resumed by the owner; the full-library job then started promptly on the GPU.
- Excluded folders, reset and notifications: cases 23–27 passed. A count mismatch after excluding a folder (notification showed 100 instead of 97, then the limited-access banner showed 15 instead of 13) was fixed in 8.3 and 8.4; case 25b is confirmed.
- Not covered on device (JVM tests only): the reconcile over-purge guard, the deferred `FIRST_INDEX`/`REINDEX` with the bulk flag re-armed, and `photoPermissionAsked` written on the dialog result.
