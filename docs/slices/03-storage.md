# Slice 3: Storage

**Prerequisites:** slices 0–2. **Next:** slice 4.

## Read first
- `code-contracts.md` §1.5, §1.5a (`VectorSearch`, `IndexRunStore`), §1.6, §3, §4
- `spec.md` §5.3
- `test-plan.md` U-F16, U-DAO, U-SET, U-CACHE, D-3

## Goal
Everything the app persists, plus the in-memory search cache, implemented and tested, so indexing (slice 4) and search (slice 6) only have to call the domain interfaces.

## Build (all in `:data`)
- Room database `photo_index.db`, version 1, `exportSchema = true`: entities and DAOs for `photo_vector`, `index_metadata`, `index_failure`, `search_history` exactly as contracts §3.1–3.4. Commit the generated schema JSON.
- `Float16Codec`: `FloatArray` ↔ 1536-byte little-endian blob (manual bit conversion, so it is JVM-testable; no `android.util.Half`).
- `SystemClock : Clock` (a plain `System.currentTimeMillis()` wrapper), bound by Hilt. Every `*_at_ms` / `indexed_at_ms` write uses the injected `Clock`, never `System.currentTimeMillis()` directly.
- Implementations:
  - `VectorIndexImpl`, including `get`, `indexedVolumes`, `resetFor` in one transaction, and `changes` from Room's invalidation tracker.
  - `FailureLogImpl`: a successful upsert also clears the failure row, in the same transaction.
  - `SearchHistoryImpl`: reads `historyEnabled` from settings.
  - `SettingsRepositoryImpl`: Preferences DataStore, keys from contracts §4; Long sets stored as strings. It replaces the slice-2 in-memory placeholder.
  - `IndexRunStoreImpl : IndexRunStore` over the DataStore keys of contracts §4:
    - `pendingMassRemoval` null ↔ count 0;
    - `lastAccessLevel` null ↔ "";
    - `mediastore_versions` as `volume=version` strings.
- `SearchCache : VectorSearch`:
  - snapshot of `n × 768` floats plus ids, dates, buckets and tokenized names;
  - `topK(query, filters, k, exclude)` and `nameMatches(words, filters, cap)` (contracts §1.5a);
  - staleness from `VectorIndex.changes`;
  - at most one rebuild per 20 s while a "bulk mode" flag is set; the previous snapshot serves reads during a rebuild.

  Keep the pure ranking code separate from Room so it is unit-testable.
- Hilt bindings for all of the above.

**Room tests on the JVM:** add `androidx-sqlite-bundled-jvm` as **`testImplementation` only** and use `BundledSQLiteDriver` with an in-memory database. The test dependency is the JVM variant, not the Android AAR: the Android AAR's JNI library cannot load on the host. A minimal handwritten `Context` is enough for Room's in-memory builder; do not add Robolectric or mocking libraries. The first DAO test is a smoke test that opens the in-memory database.

**Dev tools:** a **Storage panel**:
- insert N fake rows (random unit vectors, fake ids/dates/buckets);
- show the count and DB size;
- rebuild the cache, with timing;
- run a random-vector query, with timing;
- clear.

## Not in this slice
- MediaStore, indexing runs, search use case, UI beyond the dev panel.

## Tests
U-F16, U-DAO, U-SET (1–3), U-CACHE (1–4).

## Done when
- [ ] `./gradlew check` passes, including the DAO tests (or the human has decided the fallback).
- [ ] Schema JSON committed under `data/schemas/`.
- [ ] D-3 (human, benchmark build): 10k fake rows → cache rebuild < 2 s, query < 100 ms.
