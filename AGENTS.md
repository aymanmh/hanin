# AGENTS.md

Rules for any coding agent working in this repository. Read this file first, every session.

## The project

**Hanin**: on-device semantic photo and video search for Android. The user types a description, the app finds matching photos and videos using EmbeddingGemma 2 embeddings computed on the phone with LiteRT-LM. No accounts, no cloud, GPL-3.0. v1 ships with photos and videos (phase 2, slices 10–13). The Kotlin package and namespace are `io.github.aymanmh.hanin`; the application ID is the same (both renamed in slice 14; the package moved in 14.5.4).

## Documents (in `docs/`)

| Document | Use it for |
|---|---|
| `spec.md` | What the app does and why. Product, UI, architecture, rules |
| `code-contracts.md` | **Normative** Kotlin signatures, Room schema, DataStore keys |
| `runtime-behaviour.md` | Indexing triggers and state machine, pause rules, MediaStore, model download, manifest |
| `toolchain-versions.md` | Exact versions, the version catalog, build-file rules |
| `test-plan.md` | Every test by ID; slices name the IDs they must make pass |
| `slices/NN-*.md` | The current unit of work |
| `phase2-video.md` | **History only.** The phase-2 design delta, merged into the documents above as rev. 4.0. Do not implement from it; where it differs from them, they win |

Precedence when they disagree: the slice doc for its own scope → `code-contracts.md` → `runtime-behaviour.md` → `toolchain-versions.md` → `spec.md`. **Report every disagreement** instead of silently picking one.

## How to work a slice

1. Read the slice doc completely, then every section it lists under "Read first". Do not read ahead into later slices' work.
2. Build only what the slice lists under "Build". Anything under "Not in this slice" stays untouched, even if it looks easy.
3. Make the slice's listed tests pass. Write them as you go, not at the end.
4. Run `./gradlew check` before saying the slice is done. It must pass.
5. Finish with a short report: what was built, test results, anything you could not do, every deviation from the docs and why, and the slice's device checks for the human to run.

## Hard rules

- **Ask, don't invent.** If an API, library behaviour or requirement is unclear or missing, stop and ask. In particular, never guess LiteRT-LM APIs: the reference is the benchmark port described in `code-contracts.md` §0 and §2.2.
- **Read-first contradictions:** If a file listed under Read first contradicts the repository (manifest, build files), fix it when it is in the slice's area or report it as a blocking deviation. Never leave it as "pre-existing".
- **Signatures in `code-contracts.md` are fixed.** Changing one is a spec change: propose it, don't do it.
- **Dependencies:** only what is in `gradle/libs.versions.toml`. No new libraries, plugins or version changes without approval. `androidx.sqlite:sqlite-bundled-jvm` is `testImplementation` only.
- **AGP 9 built-in Kotlin:** never apply `org.jetbrains.kotlin.android`; never use kapt. Annotation processing is KSP only.
- **Kotlin stays 2.4.21** (required by LiteRT-LM). If something conflicts, change the other piece.
- **`:domain` is pure Kotlin.** No `android.*`, no `androidx.*` imports, no `Bitmap`.
- **No network** except the model download in `ModelDownloadWorker`. No analytics, no crash reporting.
- **Privacy in logs:** never log photo content, search queries, file paths or file names. Media IDs and counts are fine.
- **Never modify the user's files.** Read-only MediaStore access. No deletes, moves or edits.
- **Never bulk-delete index rows** outside the guarded paths in `runtime-behaviour.md` §4.4 and `ChangeModel`. The one exception is the dev-tools "clear" (`PhotoIndexMaintenance`), which must stay reachable only from `src/devtools`, never from `main`.
- **GPL-3.0 header** on every Kotlin and Gradle Kotlin source file (Spotless enforces it).
- **Strings in resources**, English only. No hard-coded user-facing text in Kotlin.
- **Compose keys and saved state must be Bundle-storable.** Every `key` of a lazy layout (`LazyColumn`, `LazyVerticalGrid`, `HorizontalPager`, …) and every `rememberSaveable` value is a `Long`, `Int`, `String` or another type a `Bundle` can hold. Never pass a domain wrapper such as `MediaId`: unwrap it (`id.value`, or `"photo-${id.value}"`). Keys must be unique in their list and follow the item, not its index, when the list can change. A non-Bundle key compiles, passes every JVM test and crashes at runtime on the first measure (slice 7).
- **Tests are JVM unit tests only** (`src/test`). No instrumented tests, no Robolectric, no mocking library (use the hand-written fakes).
- **Deterministic coroutine tests.** Use `runTest` with the test scheduler; no real `delay`, sleeps, polling loops or retries in tests. Wait for the event the assertion is about (e.g. a `CompletableDeferred` completed by the fake), not for a state flag that is set earlier. A class whose coroutines a test must control may get an `internal` constructor taking a `CoroutineDispatcher`; the Hilt `@Inject` constructor stays as in the contracts. A flaky test is a bug to fix in its own patch, never something to re-run until it passes (patch 7.2).
- **ABI is arm64-v8a only.** There is no emulator target; device checks are done by the human on a Galaxy S22.
- **Scope: photos and videos.** No documents, video audio or speech, video-as-query, LAN indexing, image-as-query, tablets or translations. Video work happens only in slices 10–13; before slice 13, no Media3.

## Code style

- Kotlin, coroutines and Flow. No RxJava, no LiveData.
- MVVM: one immutable `UiState` `StateFlow` per ViewModel; one-off effects through a `Channel`.
- Hilt for injection. Constructor injection everywhere possible.
- Blocking work (MediaStore, files, engine calls) on `Dispatchers.IO`; never on the main thread.
- Prefer small, plain classes over abstractions the spec doesn't ask for. No convention plugins, no base classes "for later".
- ktlint formatting via Spotless (`./gradlew spotlessApply`).

## Build and run

- Host prerequisites (JDK, Android SDK packages, Gradle for the wrapper, adb access) are installed by the human with `scripts/setup-host.sh`. Run `scripts/setup-host.sh --check` if a build fails for a missing tool, and report what it says instead of installing anything yourself.
- `./gradlew check`: formatting, lint (errors fail; the Security category is promoted to error in `app/lint.xml`), unit tests.
- `./gradlew :app:assembleDebug`, `:app:assembleBenchmark`, `:app:assembleRelease`.
- **Run `check` and the `assemble*` tasks in separate Gradle invocations, never in one command line.** With `org.gradle.parallel=true`, `:app:lintAnalyzeDebugUnitTest` can read a Hilt file that `:app:kspBenchmarkKotlin` is still generating and fail with a `FileNotFoundException` (a lint/KSP race, not a code error). If `check` fails on its own with this error, report the exact command and output; do not change the build or lint configuration to work around it.
- Variants: `debug`; `benchmark` (release-like, debug-signed, `.benchmark` suffix, includes the dev tools); `release` (no dev tools).
- The model file is never committed. Until slice 8, it is installed through the dev tools (see `slices/02-embedder.md`).
