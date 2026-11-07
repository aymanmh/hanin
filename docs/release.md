# Release

Hanin is distributed as a signed APK on GitHub releases and installed/updated through Obtainium.
There is no Play Store or F-Droid listing.

## Versioning

- The release tag is `vX.Y.Z`; `versionName` is `X.Y.Z`.
- `versionCode = X*10000 + Y*100 + Z`. Slice 9 implements this in `app/build.gradle.kts`; it reads
  the latest tag for ordinary builds and `scripts/release.sh` passes the explicit values when it
  builds the release (the tag is created only after the APK succeeds).
- A checkout without a tag builds `0.0.0-dev` / `versionCode 1` by design. It cannot install over a
  release build.
- The first **published** release is **1.0.1**, tag **v1.0.1**, `versionName` **1.0.1**,
  `versionCode` **10001**. 1.0.0 was built and installed locally but never published; it has no
  GitHub release. 1.0.1 is the first GitHub/Obtainium release.
- The version name at tag `v1.0.1` matches the APK's `versionName`; Obtainium reads that and the
  increasing `versionCode`.

## Signing

Release signing is the slice-1a setup; the keystore file and alias keep their existing names. Put
these in `~/.gradle/gradle.properties` (never in the repository):

```
SPS_RELEASE_STORE_FILE=/home/<you>/keys/semantic-photo-search-release.jks
SPS_RELEASE_STORE_PASSWORD=...
SPS_RELEASE_KEY_ALIAS=semanticphotosearch
SPS_RELEASE_KEY_PASSWORD=...
```

Losing the keystore or its password means existing installs can never be updated. Keep the backup
offline in two places (see `slices/01a-release-signing.md`). The properties are trimmed when read,
so stray whitespace is harmless.

## 1.0.1: first public release

1.0.0 was built and installed locally only; there is no GitHub release for it. 1.0.1 is the first
published release. From the repository root:

1. Create the public GitHub repo `aymanmh/hanin` (empty; do not add a README or license).
2. `git remote add origin https://github.com/aymanmh/hanin.git`
3. `git push -u origin main` and push the local `v1.0.0` tag if it exists: `git push origin v1.0.0`.
4. `./scripts/release.sh 1.0.1`

The script creates tag `v1.0.1`, builds `versionName 1.0.1` / `versionCode 10001`, and uploads the
unchanged `hanin.apk` / `hanin.apk.sha256` assets. If a local `v1.0.1` tag already exists from an
earlier local build, delete it first: `git tag -d v1.0.1`. The script refuses to reuse a tag.

## One command

From a clean `main` with the properties configured:

```
./scripts/release.sh 1.0.1
```

The script stops at the first failure and does, in order:

1. Fail early if there is no `origin` remote, `gh` is not authenticated, the tag already exists or
   the `SPS_RELEASE_*` properties are missing (`:app:checkReleaseSigning`).
2. `./gradlew check` (Spotless, lint with the Security category fatal, unit tests).
3. `./gradlew :app:assembleRelease -Psps.versionName=1.0.1 -Psps.versionCode=10001`.
4. `apksigner verify --print-certs` on the signed APK.
5. Copy the APK to `dist/hanin.apk` and write `dist/hanin.apk.sha256`. The asset name is stable and
   must never change; Obtainium tracks it.
6. `git tag v1.0.1 && git push --tags` — only after the build and signature check succeeded.
7. `gh release create v1.0.1 dist/hanin.apk dist/hanin.apk.sha256`.

The script creates the tag and the GitHub release. Do not create the tag or release by hand first,
or the script stops with `tag v1.0.1 already exists`.

## Manual equivalent (review/verification)

```
./gradlew check
./gradlew :app:assembleRelease -Psps.versionName=1.0.1 -Psps.versionCode=10001

APKSIGNER="${ANDROID_HOME}/build-tools/36.0.0/apksigner"
"$APKSIGNER" verify --print-certs app/build/outputs/apk/release/app-release.apk

"${ANDROID_HOME}/build-tools/36.0.0/aapt2" dump badging \
  app/build/outputs/apk/release/app-release.apk | grep -E "package:|application-label"
```

Check that `package: name='io.github.aymanmh.hanin' versionCode='10001' versionName='1.0.1'` and
`application-label:'Hanin'`. `assembleRelease` produces **one** APK (arm64-v8a, minSdk 33) at
`app/build/outputs/apk/release/app-release.apk`; the release script copies it to the stable
`hanin.apk` name.

## Obtainium

- Source: the GitHub repository releases page, `https://github.com/aymanmh/hanin/releases`.
- Asset filter: `hanin.apk` (the `.sha256` file is informational; Obtainium installs the APK).
- Updates work because the tag, `versionName` and the increasing `versionCode` agree and every
  release is signed with the same key.
- The release APK has no dev tools and no debug score overlay.

## After the release

- Install `dist/hanin.apk` on the S22 over 1.0.0 with `adb install -r dist/hanin.apk`; the data and
  index must survive.
- Confirm About shows Version 1.0.1 (10001) and the launcher label is Hanin.
- Record the release result in the slice/report; do not move the tag.
