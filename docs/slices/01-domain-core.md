# Slice 1: Domain core

**Prerequisites:** slice 0. **Next:** slice 1a.

## Read first
- `code-contracts.md` §1 (all of it)
- `spec.md` §5.4, §5.5, §6.2, §6.4, §6.6
- `test-plan.md` U-EMB, U-DIV, U-NAME, U-YEAR, U-DIFF, U-ETA

## Goal
Every type, interface and pure function of `:domain` exactly as in `code-contracts.md` §1, with the pure logic fully unit-tested. After this slice, the rest of the app can be written against stable types.

## Build
In `:domain`, package `io.github.aymanmh.semanticphotosearch.domain`:
- §1.1–1.7 and §1.5a: all types, enums, sealed interfaces, data classes and interfaces, with KDoc copied from the contracts.
- §1.8: full implementations of `Embedding.of`/`dot`, `Divider`, `FileNameMatcher`, `YearDetector`, `IndexDiff`, `EtaEstimator`.
- §1.9: the use-case classes with the constructors from the contracts and `TODO("slice N")` bodies, with the slice number that implements them: `SearchPhotos` 6, `RunIndexing` 4, `ChangeModel` 9. Enums, `IndexProgress`, `AbortReason` and the exceptions are complete.
- `ScoringConfig.DEFAULT = ScoringConfig(floor = 0.64f, gap = 0.09f)` as a companion member.
- A `fake` package under `src/test` with `FakeClock` (later slices add more fakes).

Decisions to apply that the contracts leave implicit:
- `Embedding.dot` is a plain loop; no SIMD libraries.
- `IndexDiff` sorts by `dateTakenMs` descending, ties broken by `MediaId` descending.
- `YearDetector` uses `(?<![\p{L}\p{N}])(19\d\d|20\d\d)(?![\p{L}\p{N}])` (letters and digits are not boundaries; `_`, `-`, spaces and punctuation are).
- `EtaEstimator` thresholds as named constants: `MIN_SAMPLES_PHOTOS = 20`, `RANGE_PHASE_MS = 10 min`, `ROLLING_WINDOW_MS = 5 min`, `RANGE_FACTOR = 2.0`.

## Rev. 2 follow-up (after the first slice-1 run)

The first run is accepted with these changes. Apply them in `:domain` only:
- Add everything new in `code-contracts.md` rev. 2 §1:
  - `Clock` (§1.1);
  - the §1.5a interfaces, `PendingMassRemoval` and `ModelStatus`;
  - `EmbedderFactory.descriptorFor`, `ModelEngine.unload`, `VectorIndex.get` and `indexedVolumes`;
  - `IndexMetadata.from`;
  - `AbortReason` and `IndexProgress.abort`;
  - `RunIndexing.pendingCount()` and `run(trigger, backend, batchSize)`;
  - `ModelVerificationException`;
  - the revised use-case constructors.
- `IndexDiff.plan`: the `rebuiltVolumes` parameter.
- `EtaEstimator`: the active-time rules and the fallback; never `Unknown` after the range phase.
- `FileNameMatcher`: `IMAGE_EXTENSIONS` and trailing-extension stripping in `tokenizeQuery`.
- `YearDetector`: the lookaround regex above.
- New tests: U-EMB 4–5, U-NAME 7–8, U-YEAR 6–7, U-DIFF 8, U-ETA 5–6.

## Rev. 2.1 follow-up (after the rev. 2 run)

- `EtaEstimator`: apply the five rules of `code-contracts.md` §1.8 in their stated order. `< 20` photos is `Unknown` in both phases; "no rate" (latest `atMs == 0`) is `Unknown`; remove the defensive `Single(0)`.
- `YearDetector`: `queryWithoutYear` strips the separators around the year (§1.8).
- Add `ImageDecodeException` (§1.5).
- Tests: rewrite U-ETA 1 and 6, add U-ETA 7; extend U-YEAR 6–7 and add U-YEAR 8 (`test-plan.md` rev. 2.1).
- The `indexedFraction` and failure-classification clarifications apply to slices 6 and 4; nothing to do now.

## Not in this slice
- Any implementation of repositories, `Embedder`, `ModelEngine`, use-case bodies. No Android code.

## Tests
U-EMB, U-DIV, U-NAME, U-YEAR, U-DIFF, U-ETA (all cases in `test-plan.md`).

## Done when
- [ ] `./gradlew :domain:test` and `./gradlew check` pass.
- [ ] `:domain` has no `android.`/`androidx.` imports (grep in the report).
- [ ] Every public declaration matches `code-contracts.md` §1 by name and signature; any deviation is listed in the report with a reason.
