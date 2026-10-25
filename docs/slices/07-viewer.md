# Slice 7: Viewer

**Prerequisites:** slices 0–6, patches 6.1–6.6. **Next:** slice 8.

> **Rev. 2 (2026-10-25, planning after slice 6):** rewritten before the slice started. Decisions taken here: photo details come from a `:data`-only `MediaDetailsSource` (no contract change); the info panel shows the runtime version **in use**, not a stored one (`code-contracts.md` §1.3, rev. 2.6); the pager works on a snapshot of the result list; missing files are found by a batched existence query on open and on every resume; Viewer errors are logged by exception class and media ID only. New tests U-VIEW 1–8; D-10 extended.
>
> **Rev. 3 (2026-10-25, slice closed):** the pager crashed on open because its key was `MediaId`, which a `Bundle` cannot hold; keys are now the ID's `Long` value (see "Pager" and the new hard rule in `AGENTS.md`). `ViewerPaging.visible` also removes duplicate IDs (U-VIEW 9). Patch 7.1 removed the "Photo" title from the top bar. Patch 7.2 made `IndexingCoordinatorTest` deterministic (a test race, not a coordinator bug). D-10 passed, including the revoked-permission check (10). Details under "Patches after the slice" at the end.

## Read first
- `AGENTS.md` (hard rules, especially privacy in logs, strings in resources, no new dependencies, Bundle-storable lazy keys)
- `spec.md` §4.3 (one Home/Results screen, back behaviour), §4.4 (find similar, filter reset), §4.5, §7, §10 rules 9 and 12
- `code-contracts.md` §1.3 (`runtimeVersion`, `EmbedderFactory.descriptorFor`), §1.5 (`VectorIndex.get`, `IndexMetadata`), §1.9 end note (`FindSimilar`)
- `runtime-behaviour.md` §4.1 (partial access), §4.2 (the MediaStore query and MIME list)
- `test-plan.md` U-VIEW, D-10
- `slices/06-search-ui.md` (the search screen, the grid, the placeholder Viewer route this slice replaces)

## Goal
Open a result full-screen, swipe through the result list, zoom, share, open with, find similar and see the photo's details, with missing files handled gracefully and nothing about the photo ever reaching the log.

## Decisions (settled; do not re-open)

| Question | Decision |
|---|---|
| Where details come from | A `:data`-only `MediaDetailsSource`, used by the Viewer directly. Not a domain port and not a contract change; `PhotoCatalog` is unchanged |
| Runtime version in the info panel | The version **in use**: `embedderFactory.descriptorFor(settings.visionTokens).runtimeVersion`. Nothing is stored; no schema change |
| What the pager shows | A **snapshot** of the result list taken when the Viewer opens. It does not follow later re-searches or cache rebuilds |
| After process death | The snapshot is gone; the Viewer shows only the photo in its nav key |
| Missing files | Batched existence query on open and on every `ON_RESUME`, plus a load error at display time |
| Logging of Viewer errors | Exception class name and media ID only, never `message`, never a URI or path |
| Pager keys | The media ID's `Long` value (e.g. `"photo-${id.value}"`), never `MediaId` itself and never the page index (rev. 3) |
| Top bar title | None: back arrow and actions only (patch 7.1) |

## Build

### `:data`

**`MediaDetailsSource`** (interface + `MediaDetailsSourceImpl`, Hilt-bound, package `…data.media`). `:data`-internal API for the Viewer; it does not go into `:domain`.

```kotlin
data class MediaDetails(
    val id: MediaId,
    val displayName: String,
    val relativePath: String?,      // RELATIVE_PATH, e.g. "DCIM/Camera/"; null if MediaStore has none
    val volume: String,
    val dateTakenMs: Long,          // DATE_TAKEN if > 0, else DATE_ADDED * 1000 (same rule as the catalog)
    val sizeBytes: Long,
    val width: Int,                 // as stored by MediaStore (may be unrotated)
    val height: Int,
    val orientation: Int,           // ORIENTATION: 0, 90, 180 or 270
    val mimeType: String,
)

interface MediaDetailsSource {
    /** One photo's details, or null if MediaStore no longer returns it (deleted, trashed, unmounted, no longer shared). */
    suspend fun details(id: MediaId): MediaDetails?
    /** The subset of [ids] that MediaStore still returns. Order is not preserved. */
    suspend fun existing(ids: Collection<MediaId>): Set<MediaId>
}
```

- Same URI as the catalog: `MediaStore.Images.Media.getContentUri(VOLUME_EXTERNAL)`; default matching (pending and trashed excluded). Selection `_ID IN (…)`; for `existing`, chunks of at most 500 IDs per query. Projection for `existing` is `_ID` only.
- Everything on `Dispatchers.IO`. A `SecurityException` (permission revoked) or a null cursor is a failure, not "all missing": `existing` throws and the Viewer keeps its current list (see "Missing files" below).
- Under partial access MediaStore returns only the selected photos, so a photo that is no longer shared counts as missing. That is intended.
- No logging of anything the cursor returns.

### `:app`

**Navigation**
- Replace slice 6's placeholder Viewer route with `@Serializable data class Viewer(val snapshotToken: Long, val startId: Long)`.
- `ResultsSnapshotHolder` (`@Singleton`, in-memory only):
  - `fun put(ids: List<MediaId>): Long` stores the ordered result list (name matches first, then semantic results, exactly as the grid shows them) and returns a new token;
  - `fun get(token: Long): List<MediaId>?` returns it, or null when the token is unknown;
  - only the latest snapshot is kept.
- Tapping a grid item calls `put` and navigates with that token and the tapped ID.
- When `get(token)` returns null (process death, or a newer snapshot replaced it), the Viewer shows a one-page list of `startId`. It never shows an empty pager and never crashes.
- Back from the Viewer returns to the search screen with its query, filters and scroll position unchanged (the search screen's state is not touched by the Viewer).
- Search history: the search screen already records the query when a result is opened (slice 6). The Viewer writes no history.
- Find similar pops the Viewer, so the back stack never holds two Viewers. This is why the activity-scoped `ViewerViewModel` (Navigation 3 has no per-entry ViewModel store in this checkout) and the latest-only snapshot are safe; the route token resets the ViewModel when a different Viewer is entered.

**Pager**
- `HorizontalPager` over the visible list (below), with `beyondViewportPageCount = 1` and a key built from the media ID's `Long` value: `key = { page -> "photo-${visible[page].value}" }`. **Never** `MediaId` itself (a lazy-layout key must be Bundle-storable; `MediaId` crashed the Viewer on open) and never the page index (the key must follow the photo when missing IDs leave the list).
- Each page: Telephoto `ZoomableAsyncImage` (Coil 3) on the photo's content URI, with subsampling. Zoom state is per page, so it resets when the page changes. Swiping between pages works when the image is not zoomed or is panned to its edge (Telephoto's default behaviour with a pager).
- Black background, edge-to-edge. A single tap toggles the top bar and the system bars. Both orientations; the current page survives rotation.

**Visible list and missing files**
- The visible list is the snapshot minus the IDs known to be missing, without duplicates, computed by the pure helper `ViewerPaging` (U-VIEW 1–5, 9):

```kotlin
object ViewerPaging {
    /** Snapshot order, without missing ids and without duplicates; [keep] stays in the list even if missing (it is on screen). */
    fun visible(snapshot: List<MediaId>, missing: Set<MediaId>, keep: MediaId?): List<MediaId>
    /** Index in [visible] to show: [target] if present, else the next id after it in [snapshot] order, else the previous one; null if [visible] is empty. */
    fun indexFor(snapshot: List<MediaId>, visible: List<MediaId>, target: MediaId): Int?
}
```

- Duplicates cannot occur upstream (`photo_vector.media_id` is the primary key, `topK` excludes the name matches, find similar excludes its source); the `distinct()` is a guard so a duplicate can never become a duplicate pager key.
- **On open:** `existing(snapshot)` once. The start page is `indexFor(snapshot, visible, startId)`, so a tapped photo that is already gone opens on the next valid one.
- **On every `ON_RESUME`** (the D-10 case: delete in the gallery app, come back): `existing(snapshot)` again, then:
  - the photo currently on screen, if now missing, stays in the list (`keep`) and shows the placeholder;
  - every other missing ID leaves the list;
  - the current page index is recomputed with `indexFor` so the user stays on the same photo.
- **When the user swipes away from a placeholder page**, that ID leaves the list (recompute with `keep` = the new current page).
- **At display time:** a Coil/Telephoto load error shows the same placeholder and marks the ID missing (dropped on the next swipe, as above).
- **All missing:** a single full-screen message "This photo is no longer available" with a Back action.
- **If `existing` throws** (permission revoked mid-session): keep the current list, rely on load errors for placeholders, log the exception class only. The search screen's partial-access and permission handling stays as it is.
- **Placeholder page:** an icon and "This photo is no longer available" (string resource). Share, Open with, Find similar and Info are disabled on it.
- **Grid:** the search grid shows the same placeholder (Coil error image plus the content description) for a thumbnail that fails to load. The grid is not refreshed when a photo is deleted after the search; tapping such a thumbnail opens the Viewer, which lands on the next valid photo.

**Top bar** (all actions on the current photo)
- No title (`title = {}`): the back arrow on the left, the actions on the right (patch 7.1).
- **Share:** `ACTION_SEND` with the content URI, the photo's MIME type and `FLAG_GRANT_READ_URI_PERMISSION`, through `Intent.createChooser`.
- **Open with:** `ACTION_VIEW` with the content URI and MIME type, `FLAG_GRANT_READ_URI_PERMISSION`, through a chooser. No app found → a short snackbar (string resource). The manifest declares `<queries>` for image `ACTION_VIEW`/`ACTION_SEND`, so package visibility does not hide the handlers.
- **Find similar:**
  - enabled only when `VectorIndex.get(id) != null`, checked when the page settles (cached per ID for the Viewer's lifetime);
  - disabled with a "Not indexed yet" content description otherwise (`spec.md` §10 rule 9);
  - tapping it pops the Viewer and starts find similar on the search screen with this photo as the source chip. This goes through the same entry point as the grid's "Find similar", so filters reset exactly as `spec.md` §4.4 says. The old snapshot is not reused.
- **Info:** opens the info bottom sheet.

**Info bottom sheet** (`ModalBottomSheet`). Loaded when opened, from `MediaDetailsSource.details`, `VectorIndex.get`, `VectorIndex.metadata` and `EmbedderFactory.descriptorFor`.

| Row | Source | Format |
|---|---|---|
| Date taken | `dateTakenMs` | Locale date and time |
| Size | `sizeBytes` | `Formatter.formatShortFileSize` |
| Dimensions | `width`, `height`, `orientation` | `W × H` px, swapped when orientation is 90 or 270 (pure helper, U-VIEW 6) |
| Path | `relativePath` + `displayName`, on its volume | e.g. `DCIM/Camera/IMG_1234.jpg`; with a non-primary volume, the volume name first. Shown to the user, **never logged** |
| Model | `metadata.modelId` + `metadata.quantization` | e.g. `embeddinggemma-2-text-vision-440m (bundle-92dcbea10889)` |
| Token budget | `metadata.visionTokens` | e.g. `70` |
| Backend | `VectorIndex.get(id).backend` | `GPU` / `CPU` |
| Runtime | `descriptorFor(settings.visionTokens).runtimeVersion` | e.g. `LiteRT-LM 0.18.1`, labelled as the runtime in use |

- Photo not indexed yet: the index rows are replaced by one line "Not indexed yet".
- No index metadata (fresh install, never indexed): the same single line.
- `details` returns null: the sheet closes and the page switches to the placeholder.
- The labels and the path/dimension formatting are pure helpers where they contain logic (U-VIEW 6–7); all user-facing text is in resources. The dimensions helper returns a `ViewerDimensions(width, height)` value and the UI formats it with a string resource.

**Logging** (`spec.md` §7, `AGENTS.md`)
- A Viewer error is logged as one line with the exception's class name and the media ID, through one helper `viewerErrorLine(kind, mediaId, throwable)` (U-VIEW 8). It never includes `throwable.message`, the cause chain's messages, a URI or a path. Reason: opening a deleted file throws `FileNotFoundException` whose message usually contains the full `/storage/…` path.
- Coil runs without a logger in every variant (no `DebugLogger`), so it never writes request URIs or failure messages to logcat or Timber.
- No other Viewer log lines are needed. Page changes, shares and info opens are not logged.

## Not in this slice
- Editing, deleting, favourites, slideshow, video, a "Set as" action.
- Any `:domain` change, any contract signature change, any Room schema change.
- The partial-access banner (slice 8), Settings (slice 9).
- New dependencies: Telephoto (`zoomable-image-coil3`), Coil 3 and the Compose foundation pager are already in the catalog.

## Tests
U-VIEW 1–9 (`:app`, JVM, pure helpers only; no Android types in the tested functions except `MediaId`).

## Done when
- [x] `./gradlew check` passes (run on its own, not in the same command line as an `assemble*` task).
- [x] The report lists every deviation from this slice and the formats for which subsampling was observed to work or fall back in D-10.
- [x] D-10 (human), all parts as listed in `test-plan.md`. **Passed 2026-10-25**, including (10) revoked permission; subsampling worked for HEIC and a very large photo (no fallback).

## Patches after the slice

**Viewer crash fix (part of the slice, before D-10).** The pager key was `MediaId`; Compose's lazy layouts require keys a `Bundle` can hold, so the Viewer crashed on open with `IllegalArgumentException: Type of the key MediaId(…) is not supported`. Fixed by keying on the ID's value. A repo-wide audit found every other lazy key Bundle-safe; the skipped-photos list keyed on display names, which are not unique across folders, and now uses index keys. Every `rememberSaveable` holds a `Boolean`. A defensive page-index key fallback was removed, so pager keys are ID-only.

**Patch 7.1: no title in the Viewer top bar.** `title = {}`; the unused `viewer_title` string was removed. Back arrow and actions unchanged.

**Patch 7.2: `IndexingCoordinatorTest` race.** Root cause in the test: the coordinator sets `active = true` before the run coroutine reaches `runner.run()`, and the tests asserted on the fake runner's calls after waiting only for `active` or a real `delay`. Four tests fixed (`withIndexingStoppedCancelsTheRunAndDropsTriggersWhileItRuns`, `aSecondTriggerWhileARunIsActiveIsDropped`, U-COORD 14 and U-COORD 17): `runTest` with `StandardTestDispatcher`, waits on the real runner calls via `CompletableDeferred`, `runCurrent()` instead of real delays; assertions unchanged. No real `delay` remains in the class. The coordinator has a new `internal` constructor taking a `CoroutineDispatcher` (tests only); the Hilt `@Inject` constructor is unchanged and passes `Dispatchers.Default`. No runtime behaviour changed. The class passed 50 consecutive runs.

**Deviations recorded in the slice report:** `<queries>` in the manifest; `ViewerDimensions` value instead of a formatted string; activity-scoped `ViewerViewModel` with a route token; `distinct()` in `ViewerPaging.visible`; the skipped-photos key change (slice 6 area); the coordinator's internal test constructor (patch 7.2).
