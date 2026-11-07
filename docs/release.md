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
- The first release is **1.0.0**, tag **v1.0.0**, `versionCode` **10000**. The previous tags are
  `v0.0.22` and earlier (`versionCode` 22), so 10000 is higher than every installed build.
- The version name at tag `v1.0.0` matches the APK's `versionName`; Obtainium reads that and the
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

## One command

From a clean `main` with the properties configured:

```
./scripts/release.sh 1.0.0
```

The script stops at the first failure and does, in order:

1. Fail early if the `SPS_RELEASE_*` properties are missing (`:app:checkReleaseSigning`).
2. `./gradlew check` (Spotless, lint with the Security category fatal, unit tests).
3. `./gradlew :app:assembleRelease -Psps.versionName=1.0.0 -Psps.versionCode=10000`.
4. `apksigner verify --print-certs` on the signed APK.
5. Copy the APK to `dist/hanin.apk` and write `dist/hanin.apk.sha256`. The asset name is stable and
   must never change; Obtainium tracks it.
6. `git tag v1.0.0 && git push --tags` — only after the build and signature check succeeded.
7. `gh release create v1.0.0 dist/hanin.apk dist/hanin.apk.sha256`.

The script creates the tag and the GitHub release. Slice 14.3 does **not** run steps 6–7; the human
runs the script after reviewing the changes. Do not create the tag or release by hand first, or the
script stops with `tag v1.0.0 already exists`.

## Manual equivalent (review/verification)

```
./gradlew check
./gradlew :app:assembleRelease -Psps.versionName=1.0.0 -Psps.versionCode=10000

APKSIGNER="${ANDROID_HOME}/build-tools/36.0.0/apksigner"
"$APKSIGNER" verify --print-certs app/build/outputs/apk/release/app-release.apk

"${ANDROID_HOME}/build-tools/36.0.0/aapt2" dump badging \
  app/build/outputs/apk/release/app-release.apk | grep -E "package:|application-label"
```

Check that `package: name='io.github.aymanmh.hanin' versionCode='10000' versionName='1.0.0'` and
`application-label:'Hanin'`. `assembleRelease` produces **one** APK (arm64-v8a, minSdk 33) at
`app/build/outputs/apk/release/app-release.apk`; the release script copies it to the stable
`hanin.apk` name.

## Obtainium

- Source: the GitHub repository releases page.
- Asset filter: `hanin.apk` (the `.sha256` file is informational; Obtainium installs the APK).
- Updates work because the tag, `versionName` and the increasing `versionCode` agree and every
  release is signed with the same key.
- The release APK has no dev tools and no debug score overlay.

## After the release

- Fresh-install `dist/hanin.apk` on the S22 (`adb install dist/hanin.apk`); there are no existing
  users and the applicationId changed, so an in-place upgrade over a previous release is not
  meaningful.
- Confirm About shows Version 1.0.0 (10000) and the launcher label is Hanin.
- Record the release result in the slice/report; do not move the tag.
