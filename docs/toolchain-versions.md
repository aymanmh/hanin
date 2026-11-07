# Toolchain versions

Pinned 2026-10-22 (rev. 2: LiteRT-LM 0.18.1, targetSdk 36, Kotlin 2.4.21 confirmed as required; rev. 4.0, 2026-11-04: Media3 1.11.1 for phase 2; **rev. 4.1, 2026-11-05**: slice 13 patches 13.1–13.3 changed no version or dependency; Media3 stays 1.11.1 and Kotlin 2.4.21. **Rev. 4.2, 2026-11-07**: slice 14 adds no library or version change; the splash screen uses the platform Android 12+ attributes (minSdk 33), not the `androidx.core:core-splashscreen` library, and lint's Security category is promoted via `app/lint.xml`. **Rev. 4.3, 2026-11-07**: 14.5.3 replaces the configuration-time git `ProcessBuilder` with `providers.exec`; the remaining `Configuration.setVisible` warning is AGP/KSP-side, see Known tooling issues). Latest **stable** releases only (no alpha, beta or RC). Checked against Maven Central, developer.android.com, the Gradle and GitHub release feeds. Google's Maven repository blocks automated reads, so AndroidX and AGP versions come from developer.android.com's release pages. This document is the source for `gradle/libs.versions.toml` (full catalog below).

## Toolchain

| Item | Version | Notes |
|---|---|---|
| Gradle wrapper | **9.8.2** | Current release (2026-10-19). AGP 9.4 needs at least 9.6.0 |
| Android Gradle Plugin | **9.4.0** | Latest stable (Sep 2026). 9.5 is still a preview |
| JDK | **21** to run Gradle/Studio, bytecode target **17** | AGP 9.4 needs JDK 17+. Use Android Studio's bundled JBR |
| Kotlin | **2.4.21** | Latest stable, and **required by LiteRT-LM** (the spike used it). Do not downgrade |
| KSP | **2.3.12** | KSP2. 2.3.10+ fixes Kotlin 2.4 module names and AGP 9 built-in Kotlin R-class resolution |
| Hilt | **2.60.1** | Hilt Gradle plugin requires AGP 9 (since 2.59.1) |
| SDK | minSdk **33**, compileSdk **37**, targetSdk **36** | targetSdk matches the test phones (Android 16). compileSdk 37 only lets the newest AndroidX compile; it changes no runtime behaviour |
| Build tools / NDK | 36.0.0 (AGP default) / **30.0.16248370** | No NDK build of our own; LiteRT-LM ships prebuilt `.so`. The NDK is only used to strip them; `ndkVersion` is pinned in `:app` to the installed version |

## Libraries

| Library | Version |
|---|---|
| Compose BOM | 2026.09.00 (Material3 1.4.0 stable) |
| Activity | 1.13.0 |
| Core | 1.19.1 |
| Lifecycle (incl. `lifecycle-viewmodel-navigation3`) | 2.11.0 |
| Navigation 3 | 1.2.0 |
| AndroidX Hilt (`hilt-lifecycle-viewmodel-compose`, `hilt-work`) | 1.4.0 |
| Room | 2.8.5 |
| DataStore | 1.3.0 |
| WorkManager | 2.12.0 |
| Coroutines | 1.11.0 |
| kotlinx-serialization (Navigation 3 keys) | 1.11.0 |
| OkHttp | 5.5.1 |
| Coil 3 | 3.6.2 |
| Telephoto | 0.19.0 |
| Media3 (`media3-exoplayer`, `media3-ui`; `:app` only) | **1.11.1** (stable, 2026-10-26; rev. 4.0). Added to `gradle/libs.versions.toml` by slice 13 on 2026-11-04 after re-checking the latest stable release. Requires minSdk 24 (the app is 33) and no compileSdk, AGP or Kotlin change |
| Timber | 5.0.1 |
| LiteRT-LM | **0.18.1** (2026-10-20; fixes an EmbeddingGemma 2 ABI issue) |
| Spotless plugin / ktlint | 8.10.4 / 1.8.0 |
| JUnit 4 / Turbine | 4.13.2 / 1.2.1 |
| SQLite bundled driver (**test only**, Room DAO tests) | `sqlite-bundled-jvm` 2.7.1 |

## Rules for the build files

1. **AGP 9 built-in Kotlin.** Do not apply `org.jetbrains.kotlin.android`. `kotlinOptions {}` becomes `kotlin { compilerOptions {} }`; `jvmTarget` follows `compileOptions`. Declaring the Kotlin plugins (`kotlin.compose`, `kotlin.serialization`, `kotlin.jvm`) at 2.4.21 in the root `build.gradle.kts` with `apply false` puts KGP 2.4.21 on the classpath, which AGP then uses.
2. **No kapt.** `kotlin-kapt` is incompatible with built-in Kotlin. Hilt, Room and AndroidX Hilt all run on KSP.
3. **`:domain`** is a plain `org.jetbrains.kotlin.jvm` module. It depends only on `kotlinx-coroutines-core` and, if used, `javax.inject` annotations through `hilt-core`. No Android dependencies.
4. **Room** uses the `androidx.room` Gradle plugin with schema export into `data/schemas/` (checked into git) so migrations can be tested later. Platform SQLite, no bundled driver at runtime. The JVM DAO test driver is the **JVM variant** (`androidx.sqlite:sqlite-bundled-jvm`), test-only; the Android AAR's JNI library cannot load on the host.
5. **LiteRT-LM GPU** needs these inside `<application>` in the manifest:
   `<uses-native-library android:name="libvndksupport.so" android:required="false"/>`
   `<uses-native-library android:name="libOpenCL.so" android:required="false"/>`
   Never use `latest.release` as the version (the official docs show it); pin the version.
6. **No `exifinterface`.** `ImageDecoder` applies EXIF orientation itself on API 28+, and minSdk is 33.
7. **Compose** artifacts take versions from the BOM only; never pin them individually.
8. **targetSdk 36.** Android 17 behaviour changes are not opted into. Raising it later is a deliberate step: re-check foreground-service and media-permission behaviour first.
9. **Lint.** `app/build.gradle.kts` sets `abortOnError = true`; `app/lint.xml` promotes the whole `Security` category to `error`, so a security warning fails `check`. Other categories still report warnings without failing. No baseline.

## Known tooling issues

- **Root Spotless stale cache after `clean` (2026-11-04).** On a clean tree the root `:spotlessKotlinGradleCheck` can fail with `build.gradle.kts:LINE_UNDEFINED ktlint(java.lang.reflect.InvocationTargetException)` even though the root file is unchanged. It is a stale Spotless state, not a source error. Workaround: run `./gradlew :spotlessKotlinGradleApply --rerun-tasks`, then `./gradlew check` again. Do not change the Spotless or lint configuration for it.
- **`Configuration.setVisible(boolean)` deprecation (2026-11-07, 14.5.3).** AGP 9.4.0 (`BasePlugin`, `VariantDependenciesBuilder`, `TaskManager`, `SourceSetManager`, `UtpTestUtils`) and KSP 2.3.12 (`KspConfigurations`, `KspSubplugin`) still call the method during configuration. Gradle 9.8.2 reports it with `--warning-mode all` (about 15 occurrences on app tasks, 58 on `help`). AGP 9.4.1 and KSP 2.3.13 were tested and still emit it; no stable patch fixes it yet, and a Gradle/AGP major jump is out of scope. Left as a plugin-side warning; revisit when a stable AGP/KSP release stops calling it. The configuration-time `ProcessBuilder` warning from our own git lookup is fixed with `providers.exec`.

## To confirm at project setup

1. **LiteRT-LM 0.18.1 vs the spike.** The spike ran on an older LiteRT-LM release. Before building on 0.18.1, re-run the benchmark app's quick check on it on the S22 (load, a few image and text embeddings, the cosine against the spike's vectors). This catches API or output changes early.
2. **First sync.** Run `./gradlew help` and a clean build once. Kotlin 2.4.21 is fixed by LiteRT-LM, so if anything disagrees, change the other piece (KSP patch, Hilt patch), never Kotlin.

## Version catalog

```toml
# gradle/libs.versions.toml
# Versions checked 2026-10-22 against Maven Central, developer.android.com and GitHub releases.
# Media3 re-checked 2026-11-04 (slice 13): latest stable is still 1.11.1.
# Latest stable only (no alpha/beta/RC). Update manually; see toolchain-versions.md.

[versions]
# --- Build ---
agp = "9.4.0"                 # needs Gradle >= 9.6.0, JDK 17+, max API 37
kotlin = "2.4.21"             # REQUIRED by LiteRT-LM (spike used it); do not downgrade. Puts KGP 2.4.21 on the classpath; AGP 9 built-in Kotlin uses it
ksp = "2.3.12"                # KSP2; >= 2.3.10 supports Kotlin 2.4 and AGP 9 built-in Kotlin
hilt = "2.60.1"               # Hilt Gradle plugin requires AGP >= 9.0 (since 2.59.1)
spotless = "8.10.4"
ktlint = "1.8.0"

# --- SDK levels (not catalog-resolved; read in build files via libs.versions) ---
minSdk = "33"
compileSdk = "37"
ndk = "30.0.16248370"        # installed on the host; set as ndkVersion in :app so AGP does not download its default
targetSdk = "36"           # matches the test phones (Android 16); compileSdk stays 37 for the newest AndroidX

# --- AndroidX ---
composeBom = "2026.09.00"
activity = "1.13.0"
core = "1.19.1"
lifecycle = "2.11.0"
navigation3 = "1.2.0"
hiltAndroidx = "1.4.0"
room = "2.8.5"
datastore = "1.3.0"
work = "2.12.0"

# --- Other runtime ---
coroutines = "1.11.0"
serialization = "1.11.0"
okhttp = "5.5.1"
coil = "3.6.2"
telephoto = "0.19.0"
media3 = "1.11.1"             # latest stable re-checked 2026-11-04; added by slice 13; :app only (video player)
timber = "5.0.1"
litertlm = "0.18.1"           # 2026-10-20; fixes an EmbeddingGemma 2 ABI issue. Requires Kotlin 2.4.21

# --- Tests (JVM only) ---
junit = "4.13.2"
turbine = "1.2.1"
sqliteBundled = "2.7.1"        # TEST ONLY: Room DAO tests on the JVM, sqlite-bundled-jvm (approved 2026-10-22)

[libraries]
# Compose (versions from the BOM)
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-ui = { module = "androidx.compose.ui:ui" }
compose-ui-graphics = { module = "androidx.compose.ui:ui-graphics" }
compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
compose-foundation = { module = "androidx.compose.foundation:foundation" }
compose-material3 = { module = "androidx.compose.material3:material3" }

# AndroidX
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "core" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activity" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-navigation3 = { module = "androidx.lifecycle:lifecycle-viewmodel-navigation3", version.ref = "lifecycle" }
androidx-lifecycle-service = { module = "androidx.lifecycle:lifecycle-service", version.ref = "lifecycle" }
androidx-lifecycle-process = { module = "androidx.lifecycle:lifecycle-process", version.ref = "lifecycle" }
androidx-navigation3-runtime = { module = "androidx.navigation3:navigation3-runtime", version.ref = "navigation3" }
androidx-navigation3-ui = { module = "androidx.navigation3:navigation3-ui", version.ref = "navigation3" }
androidx-room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
androidx-room-ktx = { module = "androidx.room:room-ktx", version.ref = "room" }
androidx-room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
androidx-datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }
androidx-work-runtime-ktx = { module = "androidx.work:work-runtime-ktx", version.ref = "work" }

# Hilt
hilt-android = { module = "com.google.dagger:hilt-android", version.ref = "hilt" }
hilt-compiler = { module = "com.google.dagger:hilt-compiler", version.ref = "hilt" }
hilt-core = { module = "com.google.dagger:hilt-core", version.ref = "hilt" }   # for pure-Kotlin modules if needed
androidx-hilt-lifecycle-viewmodel-compose = { module = "androidx.hilt:hilt-lifecycle-viewmodel-compose", version.ref = "hiltAndroidx" }
androidx-hilt-work = { module = "androidx.hilt:hilt-work", version.ref = "hiltAndroidx" }
androidx-hilt-compiler = { module = "androidx.hilt:hilt-compiler", version.ref = "hiltAndroidx" }

# Kotlin
kotlinx-coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
kotlinx-serialization-core = { module = "org.jetbrains.kotlinx:kotlinx-serialization-core", version.ref = "serialization" }

# Other
okhttp = { module = "com.squareup.okhttp3:okhttp", version.ref = "okhttp" }
coil-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil" }
telephoto-zoomable-image-coil3 = { module = "me.saket.telephoto:zoomable-image-coil3", version.ref = "telephoto" }
androidx-media3-exoplayer = { module = "androidx.media3:media3-exoplayer", version.ref = "media3" }   # slice 13
androidx-media3-ui = { module = "androidx.media3:media3-ui", version.ref = "media3" }                 # slice 13
timber = { module = "com.jakewharton.timber:timber", version.ref = "timber" }
litertlm-android = { module = "com.google.ai.edge.litertlm:litertlm-android", version.ref = "litertlm" }

# Tests
junit = { module = "junit:junit", version.ref = "junit" }
turbine = { module = "app.cash.turbine:turbine", version.ref = "turbine" }
androidx-sqlite-bundled-jvm = { module = "androidx.sqlite:sqlite-bundled-jvm", version.ref = "sqliteBundled" }   # testImplementation only

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }                       # :domain only
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
room = { id = "androidx.room", version.ref = "room" }
spotless = { id = "com.diffplug.spotless", version.ref = "spotless" }
# Do NOT add org.jetbrains.kotlin.android or kotlin-kapt: AGP 9 has built-in Kotlin and kapt is incompatible.
```
