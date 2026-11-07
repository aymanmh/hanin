# Hanin

![Hanin app tile](docs/brand/hanin-app-tile.svg)

Find photos and videos by describing them.

Hanin is an Android app that finds the photos and videos on your phone by description: you type what
you are looking for and the app ranks your media by meaning rather than by file name or album. The
embeddings are computed on the phone with EmbeddingGemma 2 and LiteRT-LM; there are no accounts, no
cloud and no analytics. Videos are optional and searched by frames, not by sound. It requires a
64-bit ARM device running Android 13 or newer. The project is licensed under GPL-3.0.

To build, install a JDK 21 and the Android SDK pieces listed in `scripts/setup-host.sh` (run
`./scripts/setup-host.sh --check` to see what is missing), then run `./gradlew check` and one of
`./gradlew :app:assembleDebug`, `:app:assembleBenchmark` or `:app:assembleRelease`. On a new
machine, run `./scripts/dev-keystore.sh` (or restore your backup of the pinned dev keystore) before
the first debug or benchmark build, and install the benchmark with `./scripts/install-benchmark.sh`;
it checks the signing certificate first and refuses rather than requiring an uninstall. The Gradle
wrapper pins the toolchain, so no global Gradle install is needed. The model file is not committed
and is not bundled in the APK: it is downloaded at runtime on first use, so the build works without
it and no model ever enters the repository.

Release builds take `versionName`/`versionCode` from the latest `vX.Y.Z` Git tag. A checkout without
tags (including a shallow clone whose tags were not fetched, or a source tarball with no `.git`)
builds as `0.0.0-dev` with `versionCode 1`; such a development build cannot install over a release
build, so use the debug or benchmark variant on a phone that already has a release. To build and
publish a release, run `./scripts/release.sh X.Y.Z` with the `SPS_RELEASE_*` properties configured;
the steps and the stable `hanin.apk` release asset are documented in `docs/release.md`.

The app was renamed from "Semantic Photo Search" in slice 14. The Kotlin package and namespace are
`io.github.aymanmh.hanin` (moved in 14.5.4); the application ID is unchanged, so the published
1.0.0 APK installs over the pre-publication 1.0.0 build in place. A phone with the pre-14 app
(old application ID) must uninstall it and index once.
