# Slice 5: Background indexing

**Prerequisites:** slices 0–4. **Next:** slice 6.

## Read first
- `runtime-behaviour.md` §1, §2, §3, §6 (all)
- `spec.md` §6.5–6.8, §7
- `code-contracts.md` §1.4 (engine switch), §1.5a (`IndexingControl`, `PauseConditions`, `IndexRunStore`), §4 (`bulk_index_in_progress`, `user_paused`, `last_update_completed_ms`)
- `test-plan.md` U-COORD, U-PAUSE, D-6, D-7, D-7b, D-8

## Goal
Indexing that survives the screen being off, the process being killed and the phone getting hot, started by the right trigger, with progress in a notification. This is the riskiest slice on Samsung; its acceptance test (D-6) is the most important device check of the project.

## Build

**`:app`**
- `IndexingService`:
  - `specialUse` foreground service with the subtype property from `runtime-behaviour.md` §6.2; `START_STICKY`;
  - partial wake lock acquired when the service starts (so it also covers DIFFING), released per §3 for battery and user pauses;
  - progress notification (channel `indexing`) with done/total, ETA (range or single), backend, pause reason, and a Pause/Resume action;
  - completion notification (channel `indexing_done`) for the first index.
- Real `PauseConditions` implementation (replaces slice 4's `NoPauseConditions`), with the sources from §3:
  - thermal listener with hysteresis;
  - `ACTION_BATTERY_CHANGED`, `ACTION_POWER_CONNECTED`, `ACTION_POWER_SAVE_MODE_CHANGED`;
  - user pause, persisted through `IndexRunStore.userPaused`.

  They are combined into `active: Flow<Set<PauseReason>>`.
- At the end of a GPU run: `ModelEngine.switchTo(CPU)` if the UI is a user, else release. (Later extended: patch 6.2 switches the engine to GPU before a GPU run starts, and patch 6.3 applies this end rule at ABORTED and cancellation too; see `code-contracts.md` §1.4.)
- `UpdateWorker` (Hilt `WorkerFactory`; WorkManager's default initializer removed as in §6.2):
  - periodic, every 6 h; constraints charging + idle when `updatesOnlyWhileCharging`;
  - `setForeground` (type `specialUse`) when the plan has > 50 photos;
  - returns immediately if a run is active.
- `SystemForegroundService` override with `dataSync|specialUse` types. Permissions from §6.1 that this slice needs: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `FOREGROUND_SERVICE_DATA_SYNC`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- App-open check in `PhotoSearchApp`/a lifecycle observer: if `bulkIndexInProgress` and no run is active → restart the service; otherwise request `APP_OPEN`.
- Battery-exemption request helper (system dialog `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), used by the dev tools now and onboarding in slice 8.

**`:data`**
- `IndexingCoordinator` now implements `IndexingControl` (contracts §1.5a), with the full trigger and collision rules from §1:
  - for update triggers it calls `RunIndexing.pendingCount()` first; above 500 it requests the service through an injected `ServiceStarter` interface implemented in `:app`;
  - a CPU update is preempted by `FIRST_INDEX`/`REINDEX`;
  - `withIndexingStopped` stops the active run at the next photo, holds the lock while its block runs, and drops triggers meanwhile;
  - it writes `bulkIndexInProgress`: set when a service run starts, cleared only at DONE or ABORTED (`runtime-behaviour.md` §2), never by cancellation;
  - without the battery exemption, a background escalation is postponed to the next app open.
- AUTO backend fallback: a GPU run that ends `ABORTED(ENGINE_FAILED)` is repeated on CPU, with a flag the UI can show. The bulk flag stays set until the retry ends.
- **Diagnostics:** once a minute during a run, log median ms/photo, thermal status and `getThermalHeadroom(10)`; no names or paths.
- **Samsung delay hint:** on app open, if `IndexRunStore.lastUpdateCompletedMs()` is more than 48 h ago while photos are pending, expose a flag (the UI shows the hint in slice 6).

**Dev tools:** the Index panel gets a trigger selector (FIRST_INDEX / APP_OPEN), "Start first index (service)" (or "Start update (service)"), "Pause/Resume", and shows the coordinator state, pause reasons, and the last 20 per-minute log lines (exportable through a share sheet).

> **Built as (patch 5.1):** `PauseConditions` interface is in `:domain`, `PauseConditionsImpl`
> in `:data`, and `AndroidPauseSignalSource` in `:app`. Internal ports `IndexingRunner`,
> `ServiceStarter`, `PauseSignalSource` and `IndexDiagnostics` exist; they are not contract changes.
> `IndexingCoordinator.scope` is `internal` so the scope-cancellation test can cancel it.

## Not in this slice
- Home banner and search UI (slice 6), onboarding (slice 8). `POST_NOTIFICATIONS` is declared but requested at runtime only in slice 8; grant it by hand for D-6 and D-8.

## Tests
U-COORD (1–11), U-PAUSE (plus U-GUARD and U-RUN still passing).

## Done when
- [ ] `./gradlew check` passes.
- [ ] **D-6 (human): bulk-index acceptance** on the S22, screen off, 30+ minutes, benchmark build, started from the dev tools. The exported per-minute log shows steady ms/photo after the thermal step and no gaps over 2 minutes (thresholds in `test-plan.md`).
- [ ] D-7 (human): process kill mid-run → resumes, at most one batch redone.
- [ ] D-7b (human): force-stop or service stop mid-run → the next app open restarts the service.
- [ ] D-8 (human): Battery Saver, user pause and low battery pause and resume as specified.
