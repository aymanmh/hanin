# Runtime behaviour

How the app behaves while running: who does the indexing and when, how MediaStore is read, how the model gets onto the phone, and what goes in the manifest. Companion to `code-contracts.md` (signatures) and `spec.md` (what and why). Written 2026-10-22.

> **Rev. 2 (2026-10-22, after slice 1):** `pendingCount()` before update runs (§1); INDEX_MISMATCH abort and metadata initialisation (§2); MediaStore versions stored only at DONE (§4.3); large-drop check skipped under PARTIAL access, and a different count replaces the pending value (§4.4).
>
> **Rev. 2.1 (2026-10-24, patch 5.1):** `bulk_index_in_progress` is cleared only at DONE or ABORTED, never by cancellation (§2); wake lock acquired at service start (§3); failure notifications belong to slice 8 (§6.3); manifest backup attributes confirmed in the merged manifest (§6.2).
>
> **Rev. 2.2 (2026-10-24, slice 6 and patches 6.1–6.3):** a GPU run switches the engine to GPU before it starts, and the end-of-run engine rule applies at DONE, ABORTED and cancellation (§1, §2); progress reports the backend that actually ran (§2); DIFFING stores the excluded count (§2); a forced backend mode also sets the UI preload backend (§1).

---

## 1. Who runs indexing

All indexing goes through one `@Singleton IndexingCoordinator` in the app process (it implements `IndexingControl`, `code-contracts.md` §1.5a). It owns a `Mutex`: **at most one run at a time**, whatever started it.

| Trigger | Runs in | Backend (AUTO) | Notes |
|---|---|---|---|
| `FIRST_INDEX` (end of onboarding) | `IndexingService` (`specialUse` foreground service) | GPU | Partial wake lock while running |
| `REINDEX` (token budget changed) | `IndexingService` | GPU | After `ChangeModel` has reset the index |
| `RETRY_SKIPPED` | `IndexingService` if > 500 photos, else the worker path | GPU / CPU | |
| `APP_OPEN` | Coroutine in the app's process scope (not a worker) | CPU | The coordinator calls `RunIndexing.pendingCount()` first; above 500 it requests `IndexingService` instead. Otherwise same rules as `PERIODIC` |
| `PERIODIC` | `UpdateWorker` (WorkManager, every 6 h; charging + idle when `updatesOnlyWhileCharging`) | CPU | The coordinator calls `pendingCount()` first; above 500 it requests `IndexingService`. Calls `setForeground` if the plan has > 50 photos |

**Escalation rule.** If any update plan (app open, periodic, retry) has **more than 500 photos to embed**, it does not run them on CPU (~5 s/photo on the S22, so > 40 min). It starts `IndexingService` with GPU instead. Typical cause: restored phone, newly mounted SD card, a big camera import.

**Collision rules.**
- A trigger that arrives while a run is active is **dropped**, not queued (the active run's diff already covers it, or the next trigger will).
- Exception: `FIRST_INDEX`/`REINDEX` arriving while a CPU update run is active: the update run stops at the next batch boundary, then the service run starts.
- `UpdateWorker` returns `Result.success()` immediately if a run is active.
- While `IndexingControl.withIndexingStopped` is running (`ChangeModel`), every trigger is dropped.

**Backend modes.** `GPU` and `CPU` in Advanced force that backend for every run. In AUTO, if GPU fails to load (`EmbedderLoadException`, surfaced as ABORTED(ENGINE_FAILED)), the coordinator re-runs on CPU, logs it, and shows "Using CPU (slower)" in the banner. A forced mode also sets the backend of the UI engine preload (`GPU` → GPU, otherwise CPU). Until slice 9 adds Advanced, the dev-tools Index panel sets the mode through the same `SettingsRepository` path.

**Engine at run start.** The UI may already hold a CPU engine when a GPU run starts (the app-start preload, `spec.md` §5.2), and `ModelEngine.use` serves whatever is loaded. So the coordinator switches the engine to GPU before each GPU attempt (`code-contracts.md` §1.4). UI queries then use the GPU for the rest of the run.

---

## 2. Indexing run state machine

```
            ┌──────────► ABORTED(reason)            reason: NO_PERMISSION, CATALOG_FAILED,
            │                                               MODEL_MISSING, ENGINE_FAILED,
            │                                               INDEX_MISMATCH
IDLE ──► DIFFING ──► INDEXING ──► SWITCHING_BACKEND ──► DONE
            │            ▲   │
            │            │   ▼
            │          PAUSED(reason)               reason: THERMAL, LOW_BATTERY, BATTERY_SAVER, USER
            │
            └──► DONE  (plan is empty)
```

- **DIFFING.** Check the model file and access level, read the catalog (§4), check the index metadata, compute `IndexDiff.plan`, apply removals (with the guards in §4.4), then go to INDEXING. A null index metadata row is initialised from the current descriptor; a different key aborts the run (INDEX_MISMATCH). Order of work: re-index edited photos first, then new photos, both newest first. Exact order of checks: `code-contracts.md` §1.9 `RunIndexing`. DIFFING also stores the eligible count, the excluded count (catalog photos in excluded folders) and the access level, which the banner reads.
- **INDEXING.** Batches of 16. Per photo: read + preprocess → embed → collect. Per batch: one `upsert` transaction (the checkpoint), failures recorded, progress emitted. Cancellation and pause conditions are checked **between photos**. The ETA clock counts active time only. Progress carries the backend that actually embeds (`code-contracts.md` §1.9).
- **PAUSED.** The run keeps its plan in memory and resumes from the next unprocessed photo. Conditions in §3.
- **SWITCHING_BACKEND.** Emitted by `IndexingCoordinator`, not by `RunIndexing`, after a GPU run reaches DONE. The coordinator then applies the engine end rule: if the UI is a user of the engine, `ModelEngine.switchTo(CPU)`; otherwise `release(INDEXER)`. The coordinator then emits the final DONE. `RunIndexing` itself ends at DONE.
- **DONE.** Store the MediaStore volume versions (§4.3), clear `bulk_index_in_progress`, post the completion notification (first index only), stop the service. Update runs also store `last_update_completed_ms`.
- **ABORTED.** Nothing is deleted. `bulk_index_in_progress` is cleared, except for an AUTO-mode `ABORTED(ENGINE_FAILED)` on GPU, which is followed by the CPU retry and leaves the flag set until that retry ends. The banner shows the reason with an action (grant permission, re-download model, retry, rebuild index). For a GPU attempt the coordinator applies the same engine end rule as at DONE (without emitting SWITCHING_BACKEND), so no GPU memory is held after an abort; an AUTO `ABORTED(ENGINE_FAILED)` goes straight to the CPU retry instead.
  - Consequence: a first index that aborts part-way (for example `NO_PERMISSION`) is not resumed as a bulk run on the next app open. The next `APP_OPEN` run sees the remaining photos; above 500 it escalates to the GPU service (§1), so the index still completes. This is intended.

**Persisted state** (DataStore, through `IndexRunStore`, from `code-contracts.md` §4):
- `bulk_index_in_progress`: set when a service run starts, cleared at DONE or ABORTED. It is never cleared by cancellation (service teardown, scope cancellation, `onDestroy`, `cancelActive()` or process stop), so the next app open restarts the interrupted run. An update run (`APP_OPEN`, `PERIODIC`, `RETRY_SKIPPED` on the worker path) that is preempted never touches the flag. If true on app open and no run is active, the app restarts the service (the plan is recomputed; writes are idempotent, so nothing is lost but the current batch).
- `user_paused`: survives process death. A restarted service with `user_paused = true` goes straight to PAUSED(USER).

**Process death.** `IndexingService` returns `START_STICKY`. On restart (null intent) it behaves like the app-open check above.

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
- Listeners are registered by `IndexingService` at runtime (`ACTION_POWER_CONNECTED`, `ACTION_BATTERY_CHANGED`, `ACTION_POWER_SAVE_MODE_CHANGED`, thermal listener). No manifest receivers. They feed the `PauseConditions` implementation.
- The service stays in the foreground while paused, with the reason in the notification.
- Worker runs don't pause: WorkManager stops them when their constraints fail; they checkpoint and end, and the next trigger resumes.

---

## 4. MediaStore

### 4.1 Permissions (minSdk 33)

Request `READ_MEDIA_IMAGES` and, on API 34+, `READ_MEDIA_VISUAL_USER_SELECTED` **in the same request**, so Android 14+ shows "Allow all / Select photos".

| Granted | `PhotoAccess` |
|---|---|
| `READ_MEDIA_IMAGES` | `FULL` |
| only `READ_MEDIA_VISUAL_USER_SELECTED` | `PARTIAL` |
| neither | `NONE` |

- Access is re-checked on every app resume and before every diff (the user can change it in system settings at any time).
- "Select more" repeats the same permission request (Android shows the picker again). "Grant full access" opens the app's system settings page.
- Not requested: `READ_EXTERNAL_STORAGE` (below minSdk), `ACCESS_MEDIA_LOCATION` (no GPS data is used), `READ_MEDIA_VIDEO` (phase 2).

### 4.2 The query

- URI: `MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)` (all mounted external volumes, including an SD card).
- Projection: `_ID`, `VOLUME_NAME`, `DISPLAY_NAME`, `BUCKET_ID`, `BUCKET_DISPLAY_NAME`, `DATE_TAKEN`, `DATE_ADDED`, `GENERATION_MODIFIED`, `MIME_TYPE`, `SIZE`, `WIDTH`, `HEIGHT`.
- Pending and trashed items are excluded by MediaStore's default matching; do not override it.
- Selection: `MIME_TYPE IN (...)` with the list below. No `.nomedia` handling of our own: whatever MediaStore returns is what the user sees in their gallery.
- `dateTakenMs` = `DATE_TAKEN` if > 0, else `DATE_ADDED * 1000`.
- One query, cursor read into a list on `Dispatchers.IO`. About 10k rows is a few hundred ms.

**Included MIME types:** `image/jpeg`, `image/png`, `image/webp`, `image/heic`, `image/heif`, `image/avif`, `image/gif` (first frame).
**Excluded in phase 1:** RAW/DNG (usually a duplicate of a JPEG, and slow to decode), SVG, BMP/ICO, all video.

### 4.3 Change detection

- Edited photo: catalog `GENERATION_MODIFIED` > stored value.
- Generation counters are per volume. Keep `MediaStore.getVersion(context, volume)` per volume in DataStore (`mediastore_versions`, a `Set<String>` of `volume=version`). If a volume's version changed (MediaStore database rebuilt), compare with `!=` instead of `>` for that volume on the next diff (`IndexDiff.plan` `rebuiltVolumes`), and store the new version only when the run reaches DONE, so an interrupted run repeats the `!=` comparison. A volume with no stored version (first run, new SD card) is not treated as rebuilt.
- Folder exclusion is by `BUCKET_ID`. The folder list in onboarding and Settings comes from the same query, grouped by `BUCKET_ID`, with counts.

### 4.4 Guards against wiping the index

These are in addition to "abort on missing permission or a failed query" (`PhotoCatalog` throws, the run goes to ABORTED):

1. **Empty result with FULL access** → treat as a failure, abort. (A phone with photos that are actually all deleted keeps stale vectors; the UI already tolerates missing files.)
2. **Empty result with PARTIAL access** → legitimate (the user selected nothing); removals go ahead, because vectors of no-longer-shared photos must go.
3. **Unmounted volumes.** Only remove vectors whose `volume` is in `MediaStore.getExternalVolumeNames()`. Photos on a removed SD card keep their vectors; they come back without reindexing when it is re-inserted. Their thumbnails show the missing-file placeholder meanwhile.
4. **Large-drop check.** If a diff would remove more than 30% of the index *and* more than 500 photos, skip the removals for this run and remember the count and time (`pending_mass_removal`, `pending_mass_removal_at_ms`). Apply them only if a later run, at least 10 minutes after the first sighting, computes a removal set of similar size (±10%). A run within 10 minutes with a similar count keeps the pending value; a run with a count outside ±10% replaces the pending value and starts a new confirmation; a run below the threshold clears it and applies its removals normally. This guards against a transient bad read; a real mass deletion is applied one run later. Exception: while access is PARTIAL the large-drop check is skipped entirely (the selection defines what is eligible, and narrowing it must apply at once).

---

## 5. Model download and import

### 5.1 Files

| Path | Purpose |
|---|---|
| `filesDir/models/embeddinggemma-2-text-vision-440m.litertlm` | The installed model. Internal storage: private, not backed up |
| `filesDir/models/<file>.part` | Download or import in progress |
| `cacheDir/litert-gpu`, `cacheDir/litert-cpu` | Compiled-shader / engine caches. Safe to lose (next GPU load is slower) |

### 5.2 Download (`ModelDownloadWorker`)

1. **Space check.** Need `SIZE_BYTES + 200 MB` free (`StorageManager.getAllocatableBytes`). If not, fail with "Free up N MB", no partial file written.
2. **Network constraint.** `UNMETERED` by default. The user's "use mobile data" choice re-enqueues with `CONNECTED`. The worker runs long, so it calls `setForeground` (type `dataSync`) with a progress notification.
3. **Request.** `GET ModelArtifact.URL` with OkHttp, following redirects (Hugging Face redirects to its CDN). If `.part` exists, send `Range: bytes=<partSize>-`.
   - `206` → append.
   - `200` → the server ignored the range; truncate `.part` and start over.
   - `416` or a `Content-Length`/`Content-Range` total that doesn't match `SIZE_BYTES` → delete `.part`, start over once, then fail.
4. **Progress.** Emitted as `WorkInfo` progress (bytes, total) for the onboarding screen.
5. **Verify.** When `.part` reaches `SIZE_BYTES`, stream it through SHA-256 (≈ 1–2 s). Match → atomic rename to the final name, store `model_file_sha256`. Mismatch → delete `.part`, retry the whole download once automatically, then fail with "The download was corrupted. Try again."
6. **Retries.** Network errors return `Result.retry()` with WorkManager's exponential backoff; the `.part` file is kept so the next attempt resumes.

### 5.3 Import from a file

- `ACTION_OPEN_DOCUMENT` (any MIME type). Copy the stream into `.part`, then the same size + SHA-256 check as the download. Only the pinned file is accepted; anything else is rejected with "This isn't the expected model file", and `.part` is deleted.
- Same space check before copying.

### 5.4 On app start

- Model present and size equals `SIZE_BYTES` → OK (`ModelFiles.status() == READY`). The full hash is not recomputed on every start (it was verified at install).
- Missing or wrong size → model state `MISSING`; search and indexing are disabled with a "Download model" action. The index is **not** wiped (the same model re-downloaded matches it).
- "Delete model" in Settings removes the file and leaves the index alone, for the same reason.

---

## 6. Manifest (`:app`)

### 6.1 Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_IMAGES` | Full photo access |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Android 14+ partial access |
| `INTERNET` | Model download only |
| `ACCESS_NETWORK_STATE` | WorkManager network constraints |
| `POST_NOTIFICATIONS` | Progress and completion notifications |
| `FOREGROUND_SERVICE` | Foreground services |
| `FOREGROUND_SERVICE_SPECIAL_USE` | `IndexingService`, and WorkManager's service for large update batches |
| `FOREGROUND_SERVICE_DATA_SYNC` | Model download through WorkManager (declared since slice 5, because the `SystemForegroundService` override uses `dataSync`) |
| `WAKE_LOCK` | Bulk index with the screen off |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Onboarding asks for the exemption directly (the app is not on Google Play, so the Play policy on this permission does not apply) |

Not declared: `RECEIVE_BOOT_COMPLETED` (an interrupted bulk index resumes on the next app open; WorkManager re-schedules its own periodic work).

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
            android:value="On-device photo indexing: computes search embeddings for the user's photos with a local AI model, which can take more than an hour."/>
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

- No backup at all: the index (tens of MB) and model (388 MB) are rebuilt or re-downloaded, and settings are few. This also keeps photo-derived data off Google's backup servers. `res/xml/data_extraction_rules.xml` excludes `root`, `file`, `database`, `sharedpref` and `external` (`path="."`) in both `<cloud-backup>` and `<device-transfer>`. Verified in the merged manifest of all three variants (patch 5.1).
- Why `specialUse`: `dataSync` and `mediaProcessing` have a 6-hour limit per 24 h on Android 15+, and a 140-token first index on a slow phone can exceed it.
- **Background start.** The service is normally started from the foreground (onboarding, Settings, the app-open check). A restart after process death or the escalation from a background worker relies on the battery-optimization exemption, which lets the app start foreground services from the background. Without the exemption, the escalation is postponed to the next app open, and the banner says so.

### 6.3 Notification channels

| Channel | Importance | Used for |
|---|---|---|
| `indexing` | Low (silent) | Bulk-index progress, pause reasons, large update batches, model download |
| `indexing_done` | Default | First-index completion, failures that need the user (model missing, permission lost). Failure notifications are implemented in slice 8, not slice 5. |

### 6.4 R8 keep rules (`app/proguard-rules.pro`)

```
# LiteRT-LM: JNI looks classes and members up by name
-keep class com.google.ai.edge.litertlm.** { *; }
```

Room, Hilt, WorkManager, kotlinx-serialization (Navigation 3 keys) and OkHttp ship their own consumer rules. Release acceptance: the R8 build must load the model, embed one image and one query on the S22, and navigate every screen; any missing rule shows up there.
