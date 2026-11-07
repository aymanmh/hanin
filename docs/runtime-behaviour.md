# Runtime behaviour

How the app behaves while running: who does the indexing and when, how MediaStore is read, how the model gets onto the phone, and what goes in the manifest. Companion to `code-contracts.md` (signatures) and `spec.md` (what and why). Written 2026-10-22.

> **Rev. 2 (2026-10-22, after slice 1):** `pendingCount()` before update runs (§1); INDEX_MISMATCH abort and metadata initialisation (§2); MediaStore versions stored only at DONE (§4.3); large-drop check skipped under PARTIAL access, and a different count replaces the pending value (§4.4).
>
> **Rev. 2.1 (2026-10-24, patch 5.1):** `bulk_index_in_progress` is cleared only at DONE or ABORTED, never by cancellation (§2); wake lock acquired at service start (§3); failure notifications belong to slice 8 (§6.3); manifest backup attributes confirmed in the merged manifest (§6.2).
>
> **Rev. 2.2 (2026-10-24, slice 6 and patches 6.1–6.3):** a GPU run switches the engine to GPU before it starts, and the end-of-run engine rule applies at DONE, ABORTED and cancellation (§1, §2); progress reports the backend that actually ran (§2); DIFFING stores the excluded count (§2); a forced backend mode also sets the UI preload backend (§1).
>
> **Rev. 2.3 (2026-10-25, patches 6.4–6.6):**
> - Pause signals are registered once for the whole process, and one pause state with hysteresis is shared by every run (§3).
> - App-open runs pause in place; worker-path runs stop on a pause (§1, §3).
> - Every trigger, drop and pause change is logged (§1).
> - `bulk_index_trigger` is persisted next to the bulk flag, and a null-intent restart uses the app-open decision (§2).
> - The periodic worker also runs plans that only remove photos (§1).
>
> **Rev. 2.4 (2026-10-27, patch 8.1, slice 8 follow-ups):**
> - A mobile-data approval re-enqueues only a download that is still waiting for its network; a running, paused, failed or never-started one keeps its state (§5.2).
> - An import uses its own `.import.part` file, so an interrupted import is never resumed as a download; the dev-tools external install uses the same file (§5.1, §5.3).
> - Onboarding records the pending first index in the bulk flag, and a completed model download starts it when it is still pending, so a process restart in between still runs it as `FIRST_INDEX` (§2, §5.2).
> - Failure notifications are decided by one predicate that takes "the app is in the foreground", and are suppressed there (§6.3).
>
> **Rev. 2.5 (2026-10-27, patch 8.2, device QA):**
> - The onboarding step is derived from persisted state and kept in `SavedStateHandle`, so a background/return or process death no longer restarts the flow at screen 1 (§7.1).
> - The photo permission step has five states, including permanent denial (persisted "asked before" + no rationale) which offers **Open Settings**; a grant on resume advances the flow (§7.1).
> - The Excluded Folders rows are clickable (they never were in the committed code) (§7.1).
> - The index is reconciled with MediaStore on every app start and resume: a revoke purges, a narrowed selection prunes, added photos request a run; results never surface a row the catalog cannot open (§4.4, §7.2).
> - The backend is a pure function of mode, trigger and the run's own GPU failure, recomputed at every run start and logged with job id, reason and access level; a GPU fallback logs its reason (§1).
> - A dropped update trigger is replayed once the active run ends, instead of waiting for the next app open (§1).
> - An `ENQUEUED` download is only labelled "waiting for Wi-Fi" when the constraint is actually unmet; a paused download with bytes offers Resume; the completion notification reports the searchable total; a stale `.import.part` is removed at app start and after an install; a failure notification is suppressed only while the banner is on screen (§5.2, §5.3, §6.3).
>
> **Rev. 2.6 (2026-10-27, patch 8.3, device QA):**
> - The furthest-reached onboarding step is persisted (`onboarding_step`), so a swipe-away/process death resumes there instead of at the first unmet prerequisite. A READY model never lands on the model step (§7.1). Cleared on completion and reset-onboarding.
> - The photo "asked before" flag is written when the dialog returns, not when it opens, so a process death mid-dialog is not misread as a permanent denial (§7.1).
> - The reconcile defers a prune when the exposed catalog looks like a rescan (empty or below half the index), and an empty full-access catalog never prunes (§4.4 point 5).
> - A deferred `FIRST_INDEX`/`REINDEX` is replayed after the active run ends and re-arms the bulk flag immediately, so the first index cannot be lost (§1).
> - While a trigger waits for an active or paused run, the banner says "Full library queued, starts when the current run finishes" (§7.2).
> - The completion notification and the banner use one `SearchableCount` (indexed ∩ eligible: access, exclusions); excluded photos are also filtered out of results while their vectors remain (§6.3).
> - The download retries network errors after 10 s instead of WorkManager's default 30 s, and logs its resume phases at one tag (§5.2).
>
> **Rev. 2.7 (2026-10-27, patch 8.4):**
> - The always-visible limited-access banner's number is the shared `SearchableCount` (indexed ∩ eligible: access level, exclusions), so excluding M of N selected photos shows N−M. Its layout, buttons and visibility are unchanged (the redesign stays in slice 9).
> - The Search screen recomputes that figure when `excluded_bucket_ids`, the selected set, the access level or the index changes, and reloads the catalog when a run ends or the visible set changes (§7.2).
>
> **Rev. 2.8 (2026-10-27, slice 9.1):**
> - The queued line is a display decision, not the deferred-trigger flag: a deferred `FIRST_INDEX`/`REINDEX` always shows; a deferred update shows only while the active run's stored diff used a different access level or eligible count. A run that already picked up full access plus new exclusions no longer says "Full library queued" (§1, §7.2).
>
> **Rev. 2.13 (2026-10-27, slice 9.6):** documented the LiteRT-LM per-backend cache, its model file name/size/mtime key, measured cold vs warm loads (GPU 10.6 s → 2.4–3.2 s; CPU 1.4 s → 0.6 s at 70 tokens), the no-automatic-cleanup decision and the App-info Clear-cache behaviour (§5.5).
>
> **Rev. 2.12 (2026-10-27, slice 9.5):** notification actions follow the real run state and completion has no actions; Excluded folders is a screen; minimum score 0.60; activity-resume re-check; background-wait merge rules.
>
> **Rev. 2.11 (2026-10-27, slice 9.4):** queued-line table rewritten; the run scope is written at run start; loading phases; app-wide permission re-check; worker continuation for `index_when_charging`; one size-based charging rule; waiting text priority; minimum score floor.
>
> **Rev. 2.10 (2026-10-27, slice 9.3):**
> - A wait is only kept in-process while the app is in the foreground. With no visible UI the coordinator takes no slot, ends the service/worker immediately and enqueues the unique `index_when_charging` one-shot (charging constraint, `REPLACE`). The one-shot re-enters the normal start path; when it fires the policy sees charging and runs. No foreground service or preparing notification stays up while waiting (§1, §2).
> - Foreground transition: a pending background wait shows the in-app banner; **Index now** or an in-app plug-in/charging start cancels the one-shot and runs in the app. Going to the background during an in-app wait hands it to the one-shot and releases the slot.
> - Turning the setting off and `withIndexingStopped` cancel the work; `ChangeModel`, Clear index and Delete model all go through `withIndexingStopped`. Unplugging after a run starts still does not stop it.
>
> **Rev. 5.3 (2026-11-07, slice 14.5.4):** the Kotlin package/namespace move to `io.github.aymanmh.hanin`; the `applicationId`, release keystore/alias and benchmark suffix are unchanged. The three WorkManager Worker classes keep their old fully-qualified names so a stored spec still resolves after an in-place update; everything else moves.
>
> **Rev. 5.0 (2026-11-07, slice 14.1):** the `applicationId` is `io.github.aymanmh.hanin`; the Kotlin package/namespace and the release keystore/alias are unchanged at 14.1. A development phone that had the old app must uninstall it and index once again (no public installs). FileProvider/startup authorities and the benchmark `.benchmark` suffix follow `${applicationId}`; the hard-coded indexing toggle action is renamed. The manifest below still shows `${applicationId}`, so the mechanism is unchanged.
>
> **Rev. 2.9 (2026-10-27, slice 9.2):**
> - One charging policy gates every indexing start in `IndexingCoordinator`; the periodic worker no longer carries a WorkManager charging constraint. FIRST_INDEX/REINDEX wait while the setting is on and the device is unplugged; update triggers wait only above 100 pending photos. The waiting run holds the slot and shows "Waiting for charger · N photos" with **Index now**; plugging in starts it, and unplugging after it starts does not stop it (§1, §2).
> - Reconcile no longer treats photos in excluded folders as missing from the index, so a resume with exclusions does not start a no-op run (§7.2).
>
> **Rev. 4.0 (2026-11-04, phase 2: videos; from `phase2-video.md`):** videos join the one plan after photos, with no new trigger (§1, §2); work units drive escalation, the charging gate and the background-wait merge (§1); a video is checkpointed whole and pause/cancellation are checked between frames (§2); `READ_MEDIA_VIDEO` in every request and `videoAccess()` (§4.1); the Files query (§4.2); guards and reconcile over items, video vectors kept without video access (§4.4); manifest additions (§6); the `VIDEOS` onboarding step (§7.1); reconcile sees videos as the run does (§7.2); `minScore` on item scores (§7.3).
>
> **Rev. 4.3 (2026-11-06, slice 13 patch 13.6):** reconcile now also runs from a debounced MediaStore ContentObserver while the process is STARTED (split screen included), so deletions refresh the eligible scope without an activity resume; the observer is removed on STOP and never starts an indexing run (§4.4, §7.2). Every missing-item delete path uses one helper that writes the eligible scope with the delete (§4.4). A video failure row is retried on a `GENERATION_MODIFIED` change, a reindex or "Retry skipped"; size/date alone do not reset it (§2).
>
> **Rev. 4.2 (2026-11-05, slice 13 patches 13.4–13.5):** reconcile records the eligible scope (photos, videos, excluded, access) after every successful catalog read, including a deferred prune and `NoChange`; `NONE` writes zero, so a deletion/revocation starts no run yet pending returns to 0 (§4.4). A zero-frame video is a final first-attempt failure (§2). Model import is one process-wide state (§5.3); user pause is written only through `SetUserPaused` and the notification flips that state (§3, §6.3).
>
> **Rev. 4.1 (2026-11-05, slice 13 close):** onboarding steps persist as explicit string keys under `onboarding_step_key`; a legacy ordinal or unknown key restarts at `PHOTOS` (§7.1). DIFFING stores eligible counts split by kind, so pending and `indexedFraction` follow `indexVideos` without a run (§1, §7). Enabling videos from Settings requests video access when it is missing (§4.1).

---

## 1. Who runs indexing

All indexing goes through one `@Singleton IndexingCoordinator` in the app process (it implements `IndexingControl`, `code-contracts.md` §1.5a). It holds a single active-run slot: **at most one run at a time**, whatever started it. A paused run keeps the slot.

| Trigger | Runs in | Backend (AUTO) | Notes |
|---|---|---|---|
| `FIRST_INDEX` (end of onboarding) | `IndexingService` (`specialUse` foreground service), or `index_when_charging` worker when the wait fires in the background | GPU | Partial wake lock while running |
| `REINDEX` (token budget changed) | `IndexingService`, or `index_when_charging` worker when the wait fires in the background | GPU | After `ChangeModel` has reset the index; continuation never wipes again |
| `RETRY_SKIPPED` | `IndexingService` if > 500 photos, else the worker path | GPU / CPU | |
| `APP_OPEN` | Coroutine in the app's process scope (not a worker) | CPU | The coordinator calls `RunIndexing.pendingCount()` first; above 500 it requests `IndexingService` instead. Otherwise same rules as `PERIODIC`, except that it pauses in place (below) |
| `PERIODIC` | `UpdateWorker` (WorkManager, every 6 h) | CPU | The coordinator calls `pendingCount()` first; above 500 it requests `IndexingService`. Otherwise the run is requested **even when the count is 0**, so plans that only remove photos (and the large-drop confirmation, §4.4) are applied. An empty plan ends at DONE without loading the engine. Calls `setForeground` if the plan has > 50 photos |

**Work units (rev. 4.0).** Every count in this section that decides something (escalation > 500, foreground > 50, the charging gate > 100, the background-wait merge) is in work units: 1 per photo, `FrameSampler.frameCount` per video (`code-contracts.md` §1.8). Labels the user reads count items.

**Escalation rule.** If any update plan (app open, periodic, retry) has **more than 500 work units to embed**, it does not run them on CPU (~5 s/photo on the S22, so > 40 min). It starts `IndexingService` with GPU instead. Typical cause: restored phone, newly mounted SD card, a big camera import.

**Collision rules.**
- A trigger that arrives while a run is active is **dropped**, not queued (the active run's diff already covers it, or the next trigger will). Exception (patches 8.2–8.3): a dropped trigger is remembered and replayed once that run ends — an update trigger (`APP_OPEN`, `PERIODIC`, `RETRY_SKIPPED`) so an access change is not lost, and `FIRST_INDEX`/`REINDEX` so a first index requested during a run is not lost. A service trigger outranks a deferred update. The replay waits ~1 s so the finished run's notification is posted first. A deferred service trigger re-arms `bulk_index_in_progress` before the replay, so a process death in the window still resumes it on app start.
- The queued banner line follows the table below. It is text only; the replay is unchanged.

**Queued-line table (slice 9.4).** `scope differs` means the active run's scope, recorded when it started, differs from the current access or eligible count. A deferred trigger exists (`queuedTrigger`); if not, no line. `Full library` is used only for a FULL `FIRST_INDEX`/`REINDEX`; every other visible line uses "More photos queued · starts after the current run".

| Run state | Access | Deferred trigger | Shown? | Text |
|---|---|---|---|---|
| idle | any | any | no | — |
| waiting for charger | any | any | no | only "Waiting for charger · N photos" ("N photos and videos" when videos are pending; rev. 4.0) |
| running | FULL | `FIRST_INDEX` | only if scope differs | Full library queued |
| running | FULL | `REINDEX` | yes | Full library queued |
| running | FULL | update / reselection / exclusion change | only if scope differs | More photos queued |
| running | PARTIAL | `FIRST_INDEX` | only if scope differs | More photos queued |
| running | PARTIAL | `REINDEX` | yes | More photos queued |
| running | PARTIAL | update / reselection / exclusion change | only if scope differs | More photos queued |
| running | NONE | any | no | — |

Reselection and exclusion change arrive as an update trigger (`APP_OPEN`); the scope comparison is what distinguishes "the active run already picked it up" from "a second run will add work".

**Charging gate (slice 9.2, hand-off slice 9.3).** Every start path goes through `IndexingCoordinator`: service FIRST_INDEX/REINDEX, app-open, periodic, retry, escalated updates and deferred replays. With "Index large batches only while charging" on and the device unplugged:
- Every trigger waits only when its pending count is above 100 work units; at or below 100 it runs immediately. `FIRST_INDEX`/`REINDEX` pending = all eligible photos; update pending = new/changed photos.
- **App in the foreground:** the wait keeps the active-run slot. Its state carries `waitingForCharger`, `waitingTrigger` and `waitingPending`; the banner shows "Waiting for charger · N photos" with an **Index now** action. Plugging in or **Index now** starts it; turning the setting off also lets it run.
- **No visible UI (periodic worker, service, background start):** the coordinator takes no slot, returns immediately and enqueues the unique one-shot `index_when_charging` with `setRequiresCharging(true)`. While the work is **ENQUEUED/BLOCKED**, a new trigger merges without downgrading: REINDEX > FIRST_INDEX > update, and the larger pending scope wins; the merged work is enqueued with `REPLACE`. While it is **RUNNING**, a new trigger never cancels it: `APPEND_OR_REPLACE` records the continuation (and the coordinator also defers a trigger that arrives while its run is active). The service/worker ends; no foreground service and no preparing notification stay up. The one-shot re-enters the normal start path; when it fires, the policy sees charging and runs.
- **Foreground with a pending one-shot:** the coordinator exposes the waiting state, so the in-app banner appears with **Index now**. **Index now** cancels the work and forces that one trigger; an in-app plug-in/charging start cancels the work and runs in the app. If the app goes to the background during an in-app wait, the wait is handed to the one-shot and the slot is released.
- Unplugging after the run has started does not stop it. Only the start is gated.
- `UpdateScheduler` adds no WorkManager charging constraint, so a small periodic update can run on battery; the coordinator makes the decision. If the process dies while waiting, WorkManager owns the wait; the next app open/periodic run re-evaluates.
- Turning the setting off cancels pending `index_when_charging` work. `withIndexingStopped` (used by `ChangeModel`, Clear index and Delete model) cancels both the in-process wait and the unique work; every trigger is dropped while it runs.
- **Worker continuation (9.4).** When `index_when_charging` fires, the worker runs the trigger itself (`runInWorker`), never starting a foreground service. It has an 8-minute budget (below WorkManager's 10-minute limit). On timeout it cancels the run (the last completed batch is the checkpoint), computes the remaining pending count and appends a continuation of the same unique work (`APPEND_OR_REPLACE`, same charging constraint). The next execution resumes from the checkpoint; `REINDEX` never wipes again. A foreground app sees the same coordinator progress/banner.
- Exception: `FIRST_INDEX`/`REINDEX` arriving while a CPU update run is active: the update run stops at the next batch boundary, then the service run starts.
- `UpdateWorker` returns `Result.success()` immediately if a run is active.

**Pausing by run type.**

| Run | On a pause reason (§3) |
|---|---|
| Service run (`FIRST_INDEX`, `REINDEX`, any escalated update) | Pauses in place |
| `APP_OPEN` (coroutine in the app process) | Pauses in place and keeps the run slot. Triggers arriving meanwhile are dropped; the run resumes when no reason is active |
| Worker path (`PERIODIC`, `RETRY_SKIPPED` ≤ 500) | Stops at the next photo boundary. The boundary photo is neither read nor recorded as a failure, upserted batches stay, and `bulk_index_in_progress` is untouched. The worker returns `Result.success()`. Nothing re-triggers; the next app open or periodic run picks up the rest |

After a worker-path stop, the coordinator returns to idle: no active run, and phase, trigger, backend and progress cleared. The CPU-fallback, escalation-postponed and Samsung-hint flags are kept.

**Backend modes.** `GPU` and `CPU` in Advanced force that backend for every run. In AUTO, if GPU fails to load (`EmbedderLoadException`, surfaced as ABORTED(ENGINE_FAILED)), the coordinator re-runs on CPU, logs it, and shows "Using CPU (slower)" in the banner. A forced mode also sets the backend of the UI engine preload (`GPU` → GPU, otherwise CPU). Until slice 9 adds Advanced, the dev-tools Index panel sets the mode through the same `SettingsRepository` path.

**Backend choice (patch 8.2).** The AUTO rule is a pure function of the mode, the trigger and whether the GPU already failed in this run, recomputed at every run start. Every run start logs job id, trigger, backend, reason, access level and source; a GPU preparation failure and the AUTO GPU→CPU fallback log their reasons. Access level does not change the rule (bulk → GPU, update → CPU, >500 pending escalates); it is carried into the log so a device trace shows whether the run was full-library or limited access.

**Engine at run start.** The UI may already hold a CPU engine when a GPU run starts (the app-start preload, `spec.md` §5.2), and `ModelEngine.use` serves whatever is loaded. So the coordinator switches the engine to GPU before each GPU attempt (`code-contracts.md` §1.4). UI queries then use the GPU for the rest of the run.

**Videos (rev. 4.0).** There is no video trigger and no video run. With `indexVideos` on, every run's plan holds videos after photos; `FIRST_INDEX` therefore finishes, and posts its completion notification, when photos **and** videos are done. Worker continuation (8-minute budget) needs no change: the checkpoint is the last complete photo batch or video, and one video costs at most ~3 min on background CPU (30 frames × ~6 s), so every execution makes progress. `SetVideoIndexing(false)` runs inside `withIndexingStopped`, which cancels any charging wait as for `ChangeModel`.

**Logging.** One log line, with enums and counts only (no names, paths, queries or IDs), for each of:
- a trigger received, and its source;
- a trigger dropped or skipped, with the reason (`run_active`, `with_indexing_stopped`, `bulk_index_in_progress`, `service_trigger`, `escalated_to_service`, `escalation_postponed`, `service_start_failed`);
- a preemption;
- run start and run end, with the final phase;
- each change of the active pause-reason set;
- early returns in `UpdateWorker` and `IndexingService`.

No path from a trigger to a run is silent.

---

## 2. Indexing run state machine

Rev. 4.0: the states are unchanged for videos. INDEXING works through the photo part, then the video part; a photo batch is the checkpoint for photos and a whole video for videos (a partial photo batch is saved before the first video). Pause and cancellation are checked between frames; a paused run keeps the current video's frames, a cancelled run or a worker-path stop discards them. `IndexProgress.kind` says which part is running.

```
            ┌──────────► ABORTED(reason)            reason: NO_PERMISSION, CATALOG_FAILED,
            │                                               MODEL_MISSING, ENGINE_FAILED,
            │                                               INDEX_MISMATCH
IDLE ──► DIFFING ──► LOADING_MODEL ──► PREPARING_GPU? ──► INDEXING ──► SWITCHING_BACKEND ──► DONE
            │            ▲   │
            │            │   ▼
            │          PAUSED(reason)               reason: THERMAL, LOW_BATTERY, BATTERY_SAVER, USER
            │
            └──► DONE  (plan is empty)
```

- **Waiting for charger (slices 9.2/9.3).** Before DIFFING, a foreground wait holds the slot with `waitingForCharger=true`, no progress and no `IndexPhase`. It moves to DIFFING when the charger connects, **Index now** is tapped, or the setting is turned off. If the app leaves the foreground, the wait is cancelled and handed to the charging one-shot; no service or worker stays alive. A background wait has no slot; its state is mirrored from the one-shot and the banner is available when the app is back in the foreground. A service run's bulk flag stays set if its wait is cancelled. The banner line and **Index now** are driven by the coordinator state.
- **DIFFING.** Check the model file and access level, read the catalog (§4), check the index metadata, compute `IndexDiff.plan`, apply removals (with the guards in §4.4), then go to INDEXING. A null index metadata row is initialised from the current descriptor; a different key aborts the run (INDEX_MISMATCH). Order of work: re-index edited photos first, then new photos, both newest first. Exact order of checks: `code-contracts.md` §1.9 `RunIndexing`. DIFFING also stores the eligible counts split by kind (photos/videos), the excluded count (catalog photos in excluded folders) and the access level, which the banner reads. The per-kind split matters because turning videos off changes the scope without a run (patch 13.2, B2).
- **LOADING_MODEL.** The diff is complete; the engine is loading. The banner is indeterminate ("Loading model…"); no `Indexing 0 of M` is shown. The scope was already written for the queued-line table.
- **PREPARING_GPU.** Only for the GPU backend, after the engine load and before the first photo: the GPU transition label. The banner is indeterminate ("Preparing GPU…"). LiteRT-LM does not expose a separate delegate-creation callback through the current engine API, so the long model/engine/delegate load stays under "Loading model…"; the report records this limitation.
- **INDEXING.** Batches of 16. Per photo: read + preprocess → embed → collect. Per batch: one `upsert` transaction (the checkpoint), failures recorded, progress emitted. Cancellation and pause conditions are checked **between photos**. The ETA clock counts active time only. Progress carries the backend that actually embeds (`code-contracts.md` §1.9).
- **PAUSED.** The run keeps its plan in memory and resumes from the next unprocessed photo. Conditions in §3. Worker-path runs stop instead of pausing (§1).
- **SWITCHING_BACKEND.** Emitted by `IndexingCoordinator`, not by `RunIndexing`, after a GPU run reaches DONE. The coordinator then applies the engine end rule: if the UI is a user of the engine, `ModelEngine.switchTo(CPU)`; otherwise `release(INDEXER)`. The coordinator then emits the final DONE. `RunIndexing` itself ends at DONE.
- **DONE.** Store the MediaStore volume versions (§4.3), clear `bulk_index_in_progress` and `bulk_index_trigger`, post the completion notification for a `FIRST_INDEX` run (including one resumed after a restart), stop the service. Update runs also store `last_update_completed_ms`.
- **ABORTED.** Nothing is deleted. `bulk_index_in_progress` and `bulk_index_trigger` are cleared, except for an AUTO-mode `ABORTED(ENGINE_FAILED)` on GPU, which is followed by the CPU retry and leaves them set until that retry ends. The banner shows the reason with an action (grant permission, re-download model, retry, rebuild index). For a GPU attempt the coordinator applies the same engine end rule as at DONE (without emitting SWITCHING_BACKEND), so no GPU memory is held after an abort; an AUTO `ABORTED(ENGINE_FAILED)` goes straight to the CPU retry instead.
  - Consequence: a first index that aborts part-way (for example `NO_PERMISSION`) is not resumed as a bulk run on the next app open. The next `APP_OPEN` run sees the remaining photos; above 500 it escalates to the GPU service (§1), so the index still completes. This is intended.

**Failure rows (13.6 B, current behaviour).** A row is cleared by a successful `upsert`/`upsertVideo` for the same kind, by `delete` (including a prune), by `resetFor`/`deleteAllVideos`, or by "Retry skipped" (`clearAll`). An item below the skip threshold is retried by the next run's diff automatically. Once skipped, it is put back in the diff only when its `GENERATION_MODIFIED` differs from the failure row's stored generation. A change to `SIZE` or `DATE_MODIFIED` alone does not reset the row or retry a skipped item; the only other retry paths are a reindex (which resets the table) or the manual "Retry skipped" action.

**Persisted state** (DataStore, through `IndexRunStore`, from `code-contracts.md` §4):
- `bulk_index_in_progress`: set when a service run starts, cleared at DONE or ABORTED. It is never cleared by cancellation (service teardown, scope cancellation, `onDestroy`, `cancelActive()` or process stop), so the next app open restarts the interrupted run. An update run (`APP_OPEN`, `PERIODIC`, `RETRY_SKIPPED` on the worker path) that is preempted or stopped for a pause never touches the flag. If true on app open and no run is active, the app restarts the service (the plan is recomputed; writes are idempotent, so nothing is lost but the current batch).
  - Onboarding also writes it, with `FIRST_INDEX`, just before it requests the first index (patch 8.1), and only dispatches that request when the model is `READY`. A process death or a failed service start between that step and the run therefore still ends in a `FIRST_INDEX` on the next app start, with its completion notification. A model that is not `READY` keeps the flag pending, and a completed model download starts it as `FIRST_INDEX` (§5.2).
- `bulk_index_trigger`: the `IndexTrigger` of the service run that set the flag.
  - It is written in the same DataStore edit as `bulk_index_in_progress = true`, and cleared in the same edit when the flag is cleared. Cancellation leaves both.
  - A restarted run uses it, so an interrupted `FIRST_INDEX` resumes as `FIRST_INDEX`.
  - An empty or unknown value with the flag set falls back to `APP_OPEN` as a service run, and this is logged.
- `user_paused`: survives process death. A restarted service with `user_paused = true` goes straight to PAUSED(USER). Patch 13.5 F makes `SetUserPaused` its only writer: the in-app control, the notification action and the dev tools all call it, and both the banner/Index status and the notification observe the same flow. The notification carries one toggle command, flips this state, and is rebuilt from the observed value; it never keeps its own paused flag.

**App-open decision.** One decision (`IndexingCoordinator.appOpenDecision()`) serves the app-open check, a restarted service and the "model became `READY`" check (patch 8.1):
- indexing stopped → nothing;
- a run is active → nothing (a trigger would be dropped);
- `bulk_index_in_progress` true → resume the service run with the persisted trigger;
- otherwise → request `APP_OPEN`.

**Process death.** `IndexingService` returns `START_STICKY`. On a restart with a null intent it applies the app-open decision:
- resume → the service runs it itself;
- request `APP_OPEN` → it hands the trigger to the coordinator and stops itself;
- nothing → it stops itself.

Service teardown (`onDestroy`) cancels only a run the service itself owns, never a run it handed to the coordinator.

**Cancellation and the engine.** A cancelled GPU run (service teardown, `cancelActive()`, `withIndexingStopped`) also applies the engine end rule, under `NonCancellable`. When the UI is a user this can mean loading CPU (up to ~7 s) before the cancellation completes; `withIndexingStopped` waits for it.

---

## 3. Pause and resume

| Condition | Pause when | Resume when | Wake lock while paused |
|---|---|---|---|
| Thermal | `PowerManager` status ≥ `THERMAL_STATUS_CRITICAL` | status ≤ `THERMAL_STATUS_MODERATE` (hysteresis) | Kept; listener via `addThermalStatusListener` |
| Low battery | < 15% and not charging | charging starts, or ≥ 20% | Released; re-acquired on resume |
| Battery Saver | `isPowerSaveMode` | Battery Saver off | Released |
| User | Pause tapped in banner/notification | Resume tapped | Released |

- Several conditions can be true at once; the run resumes only when **none** are. The banner shows the most important one (USER > LOW_BATTERY > BATTERY_SAVER > THERMAL).
- The partial wake lock is acquired when the service starts, so it also covers DIFFING. It is released for USER, LOW_BATTERY and BATTERY_SAVER pauses and kept for a THERMAL pause.
- **Signals belong to the whole process, not to the service.**
  - `AndroidPauseSignalSource`, a singleton started from `HaninApp.onCreate`, registers the receivers (`ACTION_BATTERY_CHANGED`, `ACTION_POWER_CONNECTED`, `ACTION_POWER_DISCONNECTED`, `ACTION_POWER_SAVE_MODE_CHANGED`, with `RECEIVER_NOT_EXPORTED`) and the thermal listener **once**, and keeps them for the life of the process.
  - At registration it seeds every value: `isPowerSaveMode`, battery level and plugged state from the sticky `ACTION_BATTERY_CHANGED` intent, `currentThermalStatus`, and `user_paused`.
  - No manifest receivers. `IndexingService` registers nothing itself; it only manages the wake lock.
  - Reason: before patch 6.4 the listeners lived only while the service ran. An `APP_OPEN` run could pause on a Battery Saver value read at process start and never see Saver turn off, so it held the run slot until the process died (found during D-9).
- **One pause state with hysteresis for the whole process.** `PauseConditions.active` is backed by a single `PauseRule` and exposed as a hot `StateFlow` on a process-lifetime scope.
  - Hysteresis (CRITICAL → MODERATE, 15% → 20%) therefore holds across `RunIndexing`'s per-photo checks.
  - The banner and every run read the same state.
  - A paused run waits with `active.first { it.isEmpty() }`; it does not poll.
- The service stays in the foreground while paused, with the reason in the notification.
- **Worker-path runs don't pause; they stop** at the next photo boundary when a pause reason appears (§1, "Pausing by run type"). WorkManager also stops them when their constraints fail. Either way they checkpoint and end, and the next trigger resumes.
- The banner shows a pause reason only while a run is active.

---

## 4. MediaStore

### 4.1 Permissions (minSdk 33)

Request `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` (rev. 4.0) and, on API 34+, `READ_MEDIA_VISUAL_USER_SELECTED` **in the same request**, so Android shows one "photos and videos" dialog and Android 14+ offers "Allow all / Select photos". This applies to every path that requests: onboarding, the NONE request and **Add or change selected photos**. Videos are requested whatever the video choice; the choice controls indexing only. Enabling **Search videos** later requests `READ_MEDIA_VIDEO` (plus the API 34+ selection permission) when the app does not already have video access (patch 13.2).

| Granted | `PhotoAccess` |
|---|---|
| `READ_MEDIA_IMAGES` | `FULL` |
| only `READ_MEDIA_VISUAL_USER_SELECTED` | `PARTIAL` |
| neither | `NONE` |

- Access is re-checked on every app resume and before every diff (the user can change it in system settings at any time).
- "Select more" repeats the same permission request (Android shows the picker again). "Grant full access" opens the app's system settings page.
- `PhotoAccess` still comes from the image permission alone (table above). `MediaCatalog.videoAccess()` is true when `READ_MEDIA_VIDEO` or `READ_MEDIA_VISUAL_USER_SELECTED` is granted; under partial access the selected videos are visible without `READ_MEDIA_VIDEO`. If it is false while `indexVideos` is on, videos are not queried and their vectors are **kept** (like an unmounted volume). The banner's "Allow video access" action is **scheduled for the slice that adds the video permission UI (slice 12)**; slice 11 only enforces the storage/removal rule.
- Not requested: `READ_EXTERNAL_STORAGE` (below minSdk), `ACCESS_MEDIA_LOCATION` (no GPS data is used).

### 4.2 The query

- URI (rev. 4.0): `MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)` (all mounted external volumes, including an SD card), one query for images and videos.
- Projection: `_ID`, `VOLUME_NAME`, `DISPLAY_NAME`, `BUCKET_ID`, `BUCKET_DISPLAY_NAME`, `DATE_TAKEN`, `DATE_ADDED`, `GENERATION_MODIFIED`, `MIME_TYPE`, `SIZE`, `WIDTH`, `HEIGHT`, `MEDIA_TYPE`, `DURATION` (0 when missing).
- Pending and trashed items are excluded by MediaStore's default matching; do not override it.
- Selection: `(MEDIA_TYPE = IMAGE AND MIME_TYPE IN (<image list below>)) OR (MEDIA_TYPE = VIDEO AND MIME_TYPE LIKE 'video/%')`, the video half only when `includeVideos`. No `.nomedia` handling of our own: whatever MediaStore returns is what the user sees in their gallery.
- `dateTakenMs` = `DATE_TAKEN` if > 0, else `DATE_ADDED * 1000`.
- One query, cursor read into a list on `Dispatchers.IO`. About 10k rows is a few hundred ms.
- **D-21 (passed 2026-11-04):** the Files query returns exactly the selected items under partial access on the S22, with `videoAccess()` true. The fallback (two queries — Images, Video — merged behind the same `allMedia` contract, with the shared volume versions) is not needed. The contract does not change either way.

**Included MIME types:** `image/jpeg`, `image/png`, `image/webp`, `image/heic`, `image/heif`, `image/avif`, `image/gif` (first frame).
**Included video MIME types (rev. 4.0, when `indexVideos`):** every `video/*` MediaStore returns. A file the retriever cannot decode is a DECODE failure, not an exclusion.
**Excluded:** RAW/DNG (usually a duplicate of a JPEG, and slow to decode), SVG, BMP/ICO.

### 4.3 Change detection

- Edited photo or video: catalog `GENERATION_MODIFIED` > stored value. Generations live in the one Files table, so photos and videos share these rules.
- Generation counters are per volume. Keep `MediaStore.getVersion(context, volume)` per volume in DataStore (`mediastore_versions`, a `Set<String>` of `volume=version`). If a volume's version changed (MediaStore database rebuilt), compare with `!=` instead of `>` for that volume on the next diff (`IndexDiff.plan` `rebuiltVolumes`), and store the new version only when the run reaches DONE, so an interrupted run repeats the `!=` comparison. A volume with no stored version (first run, new SD card) is not treated as rebuilt.
- Folder exclusion is by `BUCKET_ID` and covers videos. The folder list in onboarding and Settings comes from the same query, grouped by `BUCKET_ID`, with photo and video counts.

### 4.4 Guards against wiping the index

These are in addition to "abort on missing permission or a failed query" (`MediaCatalog` throws, the run goes to ABORTED). Rev. 4.0: every count here is in items (photos + videos), and an empty result means no photos **and** no videos. Turning video indexing off (`SetVideoIndexing`) never goes through these guards.

1. **Empty result with FULL access** → treat as a failure, abort. (A phone with photos that are actually all deleted keeps stale vectors; the UI already tolerates missing files.)
2. **Empty result with PARTIAL access** → legitimate (the user selected nothing); removals go ahead, because vectors of no-longer-shared photos must go.
3. **Unmounted volumes.** Only remove vectors whose `volume` is in `MediaStore.getExternalVolumeNames()`. Photos on a removed SD card keep their vectors; they come back without reindexing when it is re-inserted. Their thumbnails show the missing-file placeholder meanwhile.
4. **Large-drop check.** If a diff would remove more than 30% of the index *and* more than 500 items, skip the removals for this run and remember the count and time (`pending_mass_removal`, `pending_mass_removal_at_ms`). Apply them only if a later run, at least 10 minutes after the first sighting, computes a removal set of similar size (±10%). A run within 10 minutes with a similar count keeps the pending value; a run with a count outside ±10% replaces the pending value and starts a new confirmation; a run below the threshold clears it and applies its removals normally. This guards against a transient bad read; a real mass deletion is applied one run later. Exception: while access is PARTIAL the large-drop check is skipped entirely (the selection defines what is eligible, and narrowing it must apply at once).
5. **Reconcile (patch 8.2, guarded in 8.3).** `ReconcileIndex` is the other guarded bulk path: it prunes rows MediaStore no longer exposes (deleted photos, photos no longer selected) and, on `NONE` access, purges every vector and failure row (`resetFor`). It reads the catalog first, so a failed query deletes nothing, applies the unmounted-volume rule of point 3, and has no 10-minute confirmation because it compares against the current exposure rather than a diff. Every app start and resume runs it; added or edited photos request `APP_OPEN`, which the coordinator replays if a run holds the slot. **Foreground changes (13.6 A):** while `ProcessLifecycleOwner` is STARTED, a ContentObserver on `content://media/external/images/media` (and `…/video/media` while `indexVideos` is on) debounces ~1.5 s and calls the same reconcile. It is unregistered on STOP; a burst produces one pass. It does not request a run: a new or edited item is picked up by the next `APP_OPEN` (activity resume/app start/permission result) or the periodic worker, as before. Every remove path for missing items (reconcile, the run's removals/failure-only rows) goes through one helper that deletes and writes the eligible scope together, so pending cannot drop the indexed count without the scope.
   - **Eligible scope refresh (13.4 A).** After a successful catalog read it writes the same `last_eligible_photos` / `last_eligible_videos`, excluded count and access level that DIFFING writes. A deleted or revoked item therefore lowers the snapshot without a run, and pending (= eligible − indexed − skipped) returns to 0; the orphan row/frames are pruned by the same pass. `NONE` writes zeros with the purge. A failed read still writes nothing.
   - **Videos (rev. 4.0).** It reads the catalog exactly as the run does (`allMedia(includeVideos = indexVideos && videoAccess())`). Without that, every resume would prune every video vector. With `indexVideos` on and no video access, video rows are left out of the comparison (never pruned, never a run request) and the eligible video count is 0; with `indexVideos` off, leftover video rows are pruned. `NONE` purges photos and videos.
   - **Rescan guard (8.3).** A reboot or OS update can make MediaStore return an empty or much smaller catalog. When the exposure is empty or below half the index, the first pass prunes nothing; the arm is process-local, and the prune only happens on a later pass at least 2 minutes after the first suspicious read. A process restart re-arms, so it cannot wipe the index by accident. An empty catalog with FULL access is the "failed read" rule of point 1 and never prunes. `NONE` access is a synchronous permission check, not a transient read, so the purge is not subject to the guard.

---

## 5. Model download and import

### 5.1 Files

| Path | Purpose |
|---|---|
| `filesDir/models/embeddinggemma-2-text-vision-440m.litertlm` | The installed model. Internal storage: private, not backed up |
| `filesDir/models/<file>.part` | Download in progress; the only file a `Range` resume reads |
| `filesDir/models/<file>.import.part` | Import (or dev-tools external install) in progress; separate so an interrupted import is never resumed as a download |
| `cacheDir/litert-gpu` | ML Drift programs, ~15 MB. Safe to lose; next GPU load is cold |
| `cacheDir/litert-cpu` | XNNPACK repacked weights, ~277 MB. Safe to lose; next CPU load is cold |

### 5.2 Download (`ModelDownloadWorker`)

1. **Space check.** Need `SIZE_BYTES + 200 MB` free (`StorageManager.getAllocatableBytes`). If not, fail with "Free up N MB", no partial file written.
2. **Network constraint.** `UNMETERED` by default. The user's "use mobile data" choice re-enqueues with `CONNECTED` while the work is still waiting for its network (`ENQUEUED`); a running download is not restarted, and a paused, failed or never-started one keeps its state and picks the choice up from the next Download/Retry tap (patch 8.1). The worker runs long, so it calls `setForeground` (type `dataSync`) with a progress notification.
3. **Request.** `GET ModelArtifact.URL` with OkHttp, following redirects (Hugging Face redirects to its CDN). If `.part` exists, send `Range: bytes=<partSize>-`.
   - `206` → append.
   - `200` → the server ignored the range; truncate `.part` and start over.
   - `416` or a `Content-Length`/`Content-Range` total that doesn't match `SIZE_BYTES` → delete `.part`, start over once, then fail.
4. **Progress.** Emitted as `WorkInfo` progress (bytes, total) for the onboarding screen.
5. **Verify.** When `.part` reaches `SIZE_BYTES`, stream it through SHA-256 (≈ 1–2 s). Match → atomic rename to the final name, store `model_file_sha256`. Mismatch → delete `.part`, retry the whole download once automatically, then fail with "The download was corrupted. Try again."
6. **Retries.** Network errors return `Result.retry()` with WorkManager's exponential backoff; the `.part` file is kept so the next attempt resumes.
7. **Resume phases (patch 8.3).** Every phase from `process_start`/`workmanager_init` to `first_byte_written` and `hash_done` is logged at the single tag `ModelDownloadPhases`, with elapsed-since-process-start and elapsedRealtime on each line. Nothing hashes or scans the existing `.part` before the Range request; the hash runs once, after the size matches. Network errors retry after a 10 s exponential backoff (WorkManager's default is 30 s).
8. **Labels (patch 8.2).** `ENQUEUED` is shown as "Waiting for Wi-Fi" only when the network constraint is really unmet (no unmetered connection and mobile data not allowed), as "Waiting for a network" with no connection, and as "Resuming…" otherwise — right after a process kill the worker simply has not started yet. A cancelled download with bytes in `.part` shows **Resume**, not Download, on the onboarding step and the Home model card.

### 5.3 Import from a file

- `ACTION_OPEN_DOCUMENT` (any MIME type). Copy the stream into `.import.part`, then the same size + SHA-256 check as the download. Only the pinned file is accepted; anything else is rejected with "This isn't the expected model file", and the part is deleted.
- Same space check before copying.
- The separate file name means an import killed by process death is never found by the download worker and never resumed with `Range`. A stale import part is deleted before the next import starts, at app start (an import cannot survive the process), and after any successful install (the dev-tools external install does the same).
- The copy runs in the calling coroutine (`Dispatchers.IO`), not in a worker (patch 8.1). If it needs to survive the user leaving the app or process death, move it into a worker.
- **One loading state (patch 13.5 E).** `ModelImportController` is a process-wide, mutex-guarded `idle / loading / ready / failed` state with copied-bytes progress. Onboarding, the Home model banner and Settings/Advanced all observe it; a second tap anywhere is a no-op while one load runs. During loading the surfaces show "Loading model…" in place and disable another import, a download, a backend change and leaving the onboarding step (`BackHandler`); success returns to the normal screen and a failure keeps the previously installed model and shows a retry.

### 5.4 On app start

- Model present and size equals `SIZE_BYTES` → OK (`ModelFiles.status() == READY`). The full hash is not recomputed on every start (it was verified at install).
- Missing or wrong size → model state `MISSING`; search and indexing are disabled with a "Download model" action. The index is **not** wiped (the same model re-downloaded matches it).
- "Delete model" in Settings removes the file and leaves the index alone, for the same reason.

### 5.5 LiteRT-LM cache

LiteRT-LM keeps compiled artifacts in the app cache directory, per backend:

| Directory | What is cached | Size |
|---|---|---|
| `cacheDir/litert-gpu` | ML Drift programs | ~15 MB |
| `cacheDir/litert-cpu` | XNNPACK repacked weights | ~277 MB |

Entries are keyed by the model file name, size and modification time, so a different model does not reuse a previous entry. The cache is evictable by Android and safe to lose: the next load is cold and rebuilds it.

Measured on the S22 at **70 vision tokens**:

| Backend | Cold model load | Warm model load |
|---|---|---|
| GPU | 10.6 s | 2.4–3.2 s |
| CPU | 1.4 s | 0.6 s |

140 tokens was not measured (Advanced setting).

There is **no automatic cleanup per backend or per model**. A user who switches backends in Advanced can reclaim the other backend's cache with **Clear cache** in Android's App info. Verified on device: clearing the cache from App info while the app is running is safe; the next load is cold and rebuilds the cache.

---

## 6. Manifest (`:app`)

### 6.1 Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_IMAGES` | Full photo access |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Android 14+ partial access |
| `READ_MEDIA_VIDEO` | Full video access (rev. 4.0) |
| `INTERNET` | Model download only |
| `ACCESS_NETWORK_STATE` | WorkManager network constraints |
| `POST_NOTIFICATIONS` | Progress and completion notifications |
| `FOREGROUND_SERVICE` | Foreground services |
| `FOREGROUND_SERVICE_SPECIAL_USE` | `IndexingService`, and WorkManager's service for large update batches |
| `FOREGROUND_SERVICE_DATA_SYNC` | Model download through WorkManager (declared since slice 5, because the `SystemForegroundService` override uses `dataSync`) |
| `WAKE_LOCK` | Bulk index with the screen off |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Onboarding asks for the exemption directly (the app is not on Google Play, so the Play policy on this permission does not apply) |

Not declared by `:app`: `RECEIVE_BOOT_COMPLETED`. WorkManager's own manifest adds it (for `RescheduleReceiver`), so it appears in the merged manifest and the APK; the app itself declares nothing for boot. An interrupted bulk index resumes on the next app open, and WorkManager re-schedules its own periodic work.

### 6.2 Components

```xml
<application
    android:allowBackup="false"
    android:dataExtractionRules="@xml/data_extraction_rules"   <!-- excludes everything -->
    ... >

    <!-- LiteRT-LM GPU -->
    <uses-native-library android:name="libvndksupport.so" android:required="false"/>
    <uses-native-library android:name="libOpenCL.so" android:required="false"/>

    <service
        android:name=".indexing.IndexingService"
        android:exported="false"
        android:foregroundServiceType="specialUse">
        <property
            android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
            android:value="On-device photo and video indexing: computes search embeddings for the user's photos and videos with a local AI model, which can take more than an hour."/>
    </service>

    <!-- WorkManager's own foreground service: add our types -->
    <service
        android:name="androidx.work.impl.foreground.SystemForegroundService"
        android:foregroundServiceType="dataSync|specialUse"
        tools:node="merge"/>

    <!-- Hilt WorkerFactory: disable WorkManager's default initializer -->
    <provider
        android:name="androidx.startup.InitializationProvider"
        android:authorities="${applicationId}.androidx-startup"
        tools:node="merge">
        <meta-data
            android:name="androidx.work.WorkManagerInitializer"
            android:value="androidx.startup"
            tools:node="remove"/>
    </provider>
</application>
```

- `applicationId` is `io.github.aymanmh.hanin` (slice 14.1). The FileProvider authority is `${applicationId}.fileprovider` and the startup provider is `${applicationId}.androidx-startup`; both change with the ID. The benchmark build appends `.benchmark`. The indexing Pause/Resume action is `io.github.aymanmh.hanin.action.TOGGLE_PAUSE_INDEXING` (explicit component intent, so it is internal only). No WorkManager unique name is derived from the package; the names `model-download`, `index-updates` and the charging-wait tags are unchanged. A dev phone must uninstall the old app and re-index once.
- No backup at all: the index (tens of MB) and model (388 MB) are rebuilt or re-downloaded, and settings are few. This also keeps photo-derived data off Google's backup servers. `res/xml/data_extraction_rules.xml` excludes `root`, `file`, `database`, `sharedpref` and `external` (`path="."`) in both `<cloud-backup>` and `<device-transfer>`. Verified in the merged manifest of all three variants (patch 5.1; re-checked in slice 14.3).
- Why `specialUse`: `dataSync` and `mediaProcessing` have a 6-hour limit per 24 h on Android 15+, and a 140-token first index on a slow phone can exceed it.
- **Background start.** The service is normally started from the foreground (onboarding, Settings, the app-open check). A restart after process death or the escalation from a background worker relies on the battery-optimization exemption, which lets the app start foreground services from the background. Without the exemption, the escalation is postponed to the next app open, and the banner says so.

- `<queries>` (slice 7) declares `ACTION_VIEW` and `ACTION_SEND` for `image/*`; rev. 4.0 adds the same for `video/*`, so Open with and Share find video handlers.
- Media3 (`:app`, slice 13) ships its own consumer R8 rules; the release check (D-14) covers playback.

### 6.3 Notification channels

| Channel | Importance | Used for |
|---|---|---|
| `indexing` | Low (silent) | Bulk-index progress, pause reasons, large update batches, model download |
| `indexing_done` | Default | First-index completion (also after a resumed first index), failures that need the user (model missing, permission lost). Failure notifications are implemented in slice 8, not slice 5. |

One predicate decides a failure notification, and only when the failure is **not already on screen**: the app is in the foreground *and* the Home/Results surface (which shows the indexing banner) is resumed. On Settings or the Viewer the banner is not visible, so the notification is posted even in the foreground (patch 8.2). The service, `UpdateWorker` and the in-process `APP_OPEN` run all post through the same notifier. A single failure has one poster: service runs notify from the service, worker-path runs from `UpdateWorker`, and an in-process `APP_OPEN` run from the screen's ViewModel, which is the only site that sees that run end.

**Notification actions (slice 9.5).** The progress notification is ongoing and has exactly one action, derived from the real state: running → **Pause**, user-paused → **Resume**, waiting for charger/inactive/complete/aborted → no action. Pause/Resume use the same `SetUserPaused` path as the in-app control (patch 13.5 F). The notification action is a state-driven toggle: it flips the observed value and is rebuilt from it, so a change made elsewhere updates the label and action and a double tap cannot leave the two sides split. The completion notification has **no actions**, is not ongoing, opens the app and auto-dismisses after 6 seconds (or on tap/swipe); the progress notification is cancelled when the run ends. No notification action changes only its own label.

The completion notification, the indexing banner and the limited-access banner all read `SearchableCount` (patches 8.3–8.4): indexed rows ∩ currently eligible photos, where eligible is the access level's catalog minus the excluded folders. Excluded photos can keep their vectors until a run removes them, so the raw row count is not the searchable count; results are also filtered by the excluded folders at query time while a removal is pending (privacy-relevant if the filter is ever removed). A run that indexed nothing says "Index up to date, N photos searchable"; otherwise "N photos are searchable now" with correct singular/plural (patch 8.2).

### 6.4 R8 keep rules (`app/proguard-rules.pro`)

```
# LiteRT-LM: JNI looks classes and members up by name
-keep class com.google.ai.edge.litertlm.** { *; }
```

Room, Hilt, WorkManager, kotlinx-serialization (Navigation 3 keys) and OkHttp ship their own consumer rules. Release acceptance: the R8 build must load the model, embed one image and one query on the S22, and navigate every screen; any missing rule shows up there.

---

## 7. Onboarding and the index on resume (patch 8.2)

### 7.1 Steps and permission states

The visible step is a function of persisted state plus `SavedStateHandle`, not of ViewModel memory:

| Persisted state | Step |
|---|---|
| no photo access | `PHOTOS` |
| model not `READY` | `MODEL` (this is the "returned mid-download" case; the screen shows live `WorkInfo` progress) |
| access + model `READY` | the restored in-session step when present, otherwise the furthest step persisted under its stable key in `onboarding_step_key`; a persisted step at or below `MODEL` becomes `VIDEOS` (rev. 4.0; was `FOLDERS`), so a READY model never lands on the model step (patch 8.3) |

- The step is saved to `SavedStateHandle` on every navigation and on resume (activity recreation, "Don't keep activities", system process death), and the furthest-reached step is persisted under its stable string key in `onboarding_step_key` so a swipe-away/force-stop resumes there too. A legacy Int ordinal under the old `onboarding_step` key (or in `SavedStateHandle`) and an unknown key are discarded and restart the flow at `PHOTOS`; there is nothing to migrate because there are no public installs (patch 13.1). The persisted step is cleared when onboarding completes and by reset-onboarding. Back never lowers it.
- A prerequisite lost while away moves back (revoked permission → `PHOTOS`, model deleted → `MODEL`); Back still reaches `PHOTOS` because a clamp never moves forward.
- A grant observed on resume advances from `PHOTOS` to `MODEL`.
- The download is unique work (`REPLACE`), so a second Download tap cannot start a second download; its `.part` is resumed with `Range` (8.1 §5.2).
- Photo permission states: `GRANTED_FULL`, `PARTIAL`, `PARTIAL_EMPTY` (API 34+ only), `DENIED_CAN_ASK`, `DENIED_PERMANENT`. Permanent denial requires a persisted "asked before" flag (`photo_permission_asked`) because the rationale flag is also false before the first ask. The flag is written when the permission dialog **returns**, so a process death while it is open is not read as a permanent denial (8.3). `DENIED_PERMANENT` replaces the primary button with **Open Settings** (application details) and a short explanation; re-checking on resume advances when the permission is granted. `PARTIAL_EMPTY` is a normal partial state: onboarding completes, and the always-visible limited-access notification is deferred to slice 9.
- **Steps (rev. 4.0):** `PHOTOS, MODEL, VIDEOS, FOLDERS, NOTIFICATIONS, START`. `VIDEOS` asks whether to include videos, with real counts and the estimate (`spec.md` §4.2). It is skipped forwards and backwards when the catalog has no videos (`indexVideos` stays false). The choice is written on tap, so a process death on the step shows it again. Steps are persisted as explicit keys (`photos`, `model`, `videos`, `folders`, `notifications`, `start`), never ordinals, so reordering or inserting a step cannot corrupt a stored value (patch 13.1).
- Excluded folders: every row toggles the bucket in `excluded_bucket_ids`, persisted immediately and applied by the next diff. Under limited access the list and the counts come from the selected photos only.

### 7.2 Index reconcile and results

- **Foreground catalog changes (13.6 A):** while `ProcessLifecycleOwner` is STARTED, a MediaStore ContentObserver covers images and, when `indexVideos` is on, videos. It debounces 1.5 s and runs `ReconcileIndex` (the same path as a resume), then the Home screen reloads its catalog and counts. It is unregistered on STOP; the ON_START/app-resume reconcile stays the fallback for background changes. The observer never calls `IndexingControl.request`: a newly added or edited item still waits for the next `APP_OPEN` (activity resume, app start, permission result) or the periodic worker.
- The access re-check is app-wide (9.5): **`MainActivity.onResume`** calls `ResumeRecheck` once for the whole app (serialized through `RecheckAccess`). Permission-result callbacks in Settings/Home also call it explicitly. Per-screen resume calls were removed from `SettingsViewModel.refresh` and `IndexingAppStartup`; Home never requests from its own resume path. `RecheckAccess` requests `APP_OPEN` only when `ReconcileResult.Changed.indexingNeeded`, so repeated resumes without changes start nothing. Returning from the App info page to Home therefore updates the limited-access UI and starts indexing.
- The queued line follows the table in §1; it is text only and does not preempt the run (8.3).
- It compares indexed IDs (photos and videos, rev. 4.0; see §4.4 point 5) with the exposed catalog in both directions, prunes rows that are gone (unmounted volumes kept), purges the index on `NONE` access, and requests `APP_OPEN` when photos were added or edited. Photos in excluded folders are not expected in the index and never request a run (slice 9.2: before this, every resume with an exclusion started a no-op run and flashed the banner). A trigger that arrives while a run is active is replayed (see §1).
- The results grid only shows rows the loaded catalog knows (the loaded catalog includes videos when `indexVideos` is on); unknown rows are dropped by the reducer and, if one still reaches the layout, it renders the missing-photo placeholder without building a URI. A catalog reload refreshes the loaded rows and drops the vanished ones.
- Limited access is deliberately **not** a warning (slice 9): the intro card, end-of-results nudge and zero-access state come from the pure `photoAccessSurfaces` function in `:domain`, and the intro flag resets when access is FULL, NONE or PARTIAL with 0 selected. The top "Searching N selected photos · Manage" line was removed in 9.4. The completion notification and the indexing banner still read the shared `SearchableCount`.

### 7.3 Minimum score and no-match

`ScoringConfig.minScore` is 0.60 for the calibrated 70-token key and the uncalibrated defaults (140 tokens). The value was set from device observation: results below 0.60 were always irrelevant. Text search drops semantic results below it; if none remain (and there are no name matches), the existing no-match empty state is shown. Find similar does not apply the floor. Rev. 4.0: the floor applies to item scores, a video's being its best frame. The floor is part of the per-index-key config next to the model/quantization key, not user-editable. Existing private-eval measurements (`spec.md` §5.4): specific best 0.8x to late 0.7x, typical ~0.70, generic 0.66–0.69; below 0.64 relevance falls, below 0.60 it is irrelevant. 0.60 matches the observed irrelevant boundary and biases towards showing too much rather than hiding real matches.
