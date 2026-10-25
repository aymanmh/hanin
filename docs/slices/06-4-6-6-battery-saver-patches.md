# Patches 6.4–6.6: Battery Saver fixes

**Status:** built 2026-10-25; `check` and all three `assemble*` tasks pass. Device checks D-8b, D-7 (re-run) and D-7b (re-run) are pending (`test-plan.md` rev 2.6).

The patches were developed under the working names 6.1–6.3. They were renamed because the search-UI patches already use 6.1–6.3. This file records what was asked and what was built; the behaviour itself now lives in `runtime-behaviour.md` §1–§3, `code-contracts.md` §1.5a/§4 and `spec.md` §6.5, §6.7, §6.8 and §10.

## Finding (D-9, Galaxy S22)

With Battery Saver on, newly added photos were not indexed after Saver was turned off; only restarting the app process picked them up. When editing a photo, Saver was sometimes ignored and sometimes waited out until a restart.

Cause, confirmed from the code before any change:
- `AndroidPauseSignalSource` read its values once, when Hilt created it at process start.
- It registered receivers only while `IndexingService` ran.
- An `APP_OPEN` run, a coroutine with no service, could therefore pause on a stale Battery Saver value and never see it clear. A paused run holds the coordinator's active-run slot, and every later trigger was dropped silently.
- The opposite case, Saver turned on after process start, was never seen, so a run ignored it.

Also found in the same trace, and fixed below:
- pause hysteresis was lost between per-photo checks;
- worker runs paused (contrary to `runtime-behaviour.md` §3);
- trigger drops were not logged;
- a null-intent restart always ran as a GPU `APP_OPEN` service run;
- the periodic worker skipped plans that only remove photos.

## Patch 6.4: pause signals for the whole process

- **D1.** `AndroidPauseSignalSource` is a singleton started from `PhotoSearchApp.onCreate`. It registers once for the life of the process (no unregistering, no manifest receivers) and seeds every value at registration. `IndexingService` no longer starts or stops it.
- **D2.** `APP_OPEN` runs pause in place and resume by themselves. This needed no code beyond D1.
- **D3.** Worker-path runs (`PERIODIC`, `RETRY_SKIPPED` not run by the service) stop at the next photo boundary when they would pause. A run escalated to the service still pauses in place.
- **D4.** Every trigger received, dropped or skipped, every preemption, run start and end, and every change of the pause-reason set is logged, with enums and counts only.

As built:
- An Android-free `PauseSignalState` holds the signals and is the test seam.
- `stop()` was removed from the internal `PauseSignalSource` port.
- The `user_paused` combine moved into `PauseSignalState`.
- A worker stop throws `CancellationException` from the run's own progress collector.
- Extra skip logs were added in `UpdateWorker` and `IndexingService`.

Tests: U-PAUSE 5, U-COORD 14, U-COORD 15.

## Patch 6.5: hysteresis and worker-stop state

- `PauseConditionsImpl.active` is a hot `StateFlow`, backed by one `PauseRule` and started with `stateIn(Eagerly)` on a new `@ProcessScope` scope in `:data`. Its initial value comes from `PauseSignalSource.current`, an internal port addition.
- `RunIndexing` already waited with `active.first { it.isEmpty() }`; that code is unchanged.
- After a worker stop, the coordinator clears active, phase, trigger, backend and progress, and keeps the fallback and hint flags. `SearchViewModel` clears the banner's pause reason while no run is active.
- The four `SPS_RELEASE_*` signing properties are trimmed in `app/build.gradle.kts`, so trailing whitespace in `~/.gradle/gradle.properties` no longer breaks `assembleRelease`.

Tests: U-PAUSE 6, U-RUN 13, U-COORD 15 (extended: the boundary photo is never read and gets no `FailureLog` entry; asserted in `:domain`), U-COORD 16.

## Patch 6.6: restart after process death, bulk trigger, deletion-only runs

- `AppOpenDecision` and `IndexingCoordinator.appOpenDecision()` are shared by the app-open check and by a service restarted with a null intent. The possible outcomes are `Stopped`, `RunActive`, `RequestAppOpen` and `ResumeService(trigger)`.
- `IndexingService` tracks `ownsRun`; `onDestroy` cancels only its own run.
- **Contract addition (approved):** `IndexRunStore.bulkIndexTrigger: Flow<String>` and `setBulkIndexInProgress(value, trigger: IndexTrigger? = null)`, plus the DataStore key `bulk_index_trigger`.
  - The flag and the trigger are written and cleared in one edit; cancellation leaves both.
  - An empty or unknown trigger falls back to `APP_OPEN`, and this is logged.
  - A resumed `FIRST_INDEX` posts the completion notification (`shouldNotifyCompletion()`).
- `UpdateWorker` no longer skips when `pendingCount()` is 0. Its decision is in `runUpdate()`. An empty plan already reached DONE without using the engine.

Tests: U-COORD 17–19, U-SET 5, U-RUN 14, U-UPD 1–3, U-NOTIF 1–2.

## Open

- Confirm with the agent that the tests named U-UPD and U-NOTIF in the test plan match `UpdateWorkerTest` and `IndexingCompletionTest`.
- Device checks: D-8b, then D-7 and D-7b again.
