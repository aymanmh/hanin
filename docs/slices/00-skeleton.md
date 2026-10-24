# Slice 0: Project skeleton

**Prerequisites:** none. **Next:** slice 1.

## Read first
- `AGENTS.md` (all)
- `toolchain-versions.md` (all)
- `spec.md` §2, §5.1, §7, §8
- `code-contracts.md` header only (package root)

## Goal
An empty but correctly configured four-module project that builds in all three variants, passes `check`, and opens a blank shell on the phone. Everything later slices need from the build system is decided here.

## Build

**Repository layout**
```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradle/wrapper/
app/  domain/  data/  embedding-litert/
docs/        (copy of the project documents; not built)
AGENTS.md  LICENSE  README.md  .gitignore
```
- `LICENSE`: the official GPL-3.0 text (the human adds it from gnu.org if you cannot).
- `README.md`: two paragraphs: what the app is, how to build, that the model is downloaded at runtime.

**Gradle**
- Gradle wrapper **9.8.2**, generated with the system Gradle that `scripts/setup-host.sh` installs: `gradle wrapper --gradle-version 9.8.2 --distribution-type bin`. Commit `gradle/wrapper/*` and `gradlew*`.
- `scripts/setup-host.sh` is provided by the human; keep it in the repository unchanged. Catalog exactly as in `toolchain-versions.md`.
- Root `build.gradle.kts`: every plugin from the catalog with `apply false`.
- `:domain`: `kotlin.jvm`, JVM target 17. Dependencies: `kotlinx-coroutines-core`, `hilt-core` (for `javax.inject`). Tests: `junit`, `kotlinx-coroutines-test`, `turbine`.
- `:embedding-litert`: `android.library`, depends on `:domain`, `litertlm-android`.
- `:data`: `android.library`, `ksp`, `room`; depends on `:domain`. Room schema export dir `data/schemas`.
- `:app`: `android.application`, `kotlin.compose`, `kotlin.serialization`, `ksp`, `hilt`; depends on all three.
- Android modules: `minSdk 33`, `compileSdk 37`, `targetSdk 36` (app), `compileOptions` Java 17, `ndk { abiFilters += "arm64-v8a" }` and `ndkVersion = libs.versions.ndk.get()` (30.0.16248370) in `:app`.
- Platform: the host has API 37 installed as `platforms/android-37.0` (that is how SDK Manager ships Android 17). Use AGP 9's `compileSdk { version = release(37) }` form. The first build must not download another platform: if Gradle reports `android-37` missing or starts downloading one, stop and report the exact message.
- **Built-in Kotlin:** no `org.jetbrains.kotlin.android`, no kapt, `kotlin { compilerOptions { … } }` only.

**Identity**
- App name: **Semantic Photo Search** (`app_name` string resource; launcher label the same).
- Namespace and applicationId: **`io.github.aymanmh.semanticphotosearch`**. Permanent: never change it (Obtainium users could not update). Packages under it: `.domain`, `.data`, `.embedding.litert`, `.app`.
- `versionCode = 1`, `versionName = "0.0.0-dev"` for now (slice 9 derives them from the git tag).

**Variants (`:app`)**
- `debug`: default.
- `release`: `isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-android-optimize.txt` + `proguard-rules.pro` (empty except a header comment for now).
- `benchmark`: `initWith(release)`, `applicationIdSuffix = ".benchmark"`, `isDebuggable = false`, `signingConfig = debug`, `matchingFallbacks += "release"`.
- **Dev tools source set:** `app/src/devtools/` added to the `debug` and `benchmark` source sets (not `release`). It holds a `DevToolsScreen` reachable from a "Developer" entry that exists only in those variants. Expose the entry through an interface in `main` with a no-op implementation in `release` (`app/src/release/`), so `release` compiles without dev code.

**Quality**
- Spotless: ktlint for `*.kt` and `*.kts`, plus a GPL-3.0 license header (short form: "Semantic Photo Search", copyright line with the author's name and the year, "SPDX-License-Identifier: GPL-3.0-or-later"). `check` depends on `spotlessCheck`.
- Android Lint: `abortOnError = false`, `checkReleaseBuilds = true`.
- `./gradlew check` runs Spotless, lint and all unit tests across modules.

**App shell**
- `@HiltAndroidApp` `PhotoSearchApp`. `MainActivity` with Compose, Material 3, dynamic color with a fallback palette, edge-to-edge.
- Navigation 3: a `NavDisplay` with `@Serializable` keys `Home` and `Settings` (placeholder screens with a title and, on Home, the top-bar Settings icon), plus `DevTools` in debug/benchmark.
- Logging: Timber. `DebugTree` in debug; in all variants a `FileLogTree` that writes to `filesDir/logs/app.log`, rotating at 1 MB, keeping 3 files. It writes level, tag and message only, never stack-trace file paths of user data (there are none yet; the rule is in `AGENTS.md`).
- `res/values/strings.xml` for every user-facing string.

## Not in this slice
- Any domain types, Room entities, MediaStore, permissions, services, LiteRT-LM calls. The manifest has no permissions yet.

## Tests
- One trivial unit test per module so `check` exercises every module.

## Done when
- [ ] `./gradlew check` passes.
- [ ] `./gradlew :app:assembleDebug :app:assembleBenchmark :app:assembleRelease` all succeed.
- [ ] The release APK contains no dev-tools classes (check with `apkanalyzer` or by name in the mapping file).
- [ ] D-0 (human): all three install on the S22; benchmark installs next to debug.
- [ ] Report includes the exact Gradle, AGP, Kotlin, KSP versions resolved (`./gradlew buildEnvironment`).
