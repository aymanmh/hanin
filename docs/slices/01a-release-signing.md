# Slice 1a: Release signing

**Prerequisites:** slices 0–1, and the human has created the release keystore (below). **Next:** slice 2.

Pulled forward from slice 9 so the `release` variant can be installed for device checks (D-0, later D-14).

## Read first
- `AGENTS.md` (hard rules)
- `spec.md` §8.3
- `slices/09-settings-release.md` "Release" (for context only; the rest stays in slice 9)

## Done by the human before this slice (not by the agent)

1. Create the keystore **outside the repository** (keytool ships with the JDK):
   ```
   mkdir -p ~/keys && chmod 700 ~/keys
   keytool -genkeypair -v \
     -keystore ~/keys/semantic-photo-search-release.jks \
     -alias semanticphotosearch \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
   PKCS12 keystores use one password for the store and the key.
2. Add to `~/.gradle/gradle.properties` (user-level, never the project's):
   ```
   SPS_RELEASE_STORE_FILE=/home/<you>/keys/semantic-photo-search-release.jks
   SPS_RELEASE_STORE_PASSWORD=...
   SPS_RELEASE_KEY_ALIAS=semanticphotosearch
   SPS_RELEASE_KEY_PASSWORD=...
   ```
   `chmod 600 ~/.gradle/gradle.properties`.
3. Back up the `.jks` file and the password **offline, in two places** (e.g. password manager + encrypted USB). Losing either means no update can ever reach existing installs.

## Build (agent)

- In `:app`, a `release` signing config that reads the four `SPS_RELEASE_*` Gradle properties (`providers.gradleProperty(...)`).
  - All four present → `release` uses it.
  - Any missing → `release` has **no** signing config (unsigned APK) and the build logs one clear warning: "Release signing not configured; see docs/slices/01a-release-signing.md". **Never fall back to the debug key** for `release`.
  - `./gradlew check` and the `debug`/`benchmark` builds must work without the properties (the agent's environment may not have them).
- `benchmark` keeps the debug signing config.
- `.gitignore`: add `*.jks`, `*.keystore`, `keystore.properties`.
- No secrets, paths or passwords in any committed file.

## Not in this slice
- Version naming from tags, `scripts/release.sh`, About, anything else from slice 9.

## Tests
- None automated (build configuration). `./gradlew check` must still pass without the properties.

## Done when
- [ ] Without the properties: `assembleRelease` produces an unsigned APK and prints the warning; `check` passes.
- [ ] With the properties (human): `assembleRelease` → `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk` shows the new certificate; the APK installs on the S22 (D-0 for release).
- [ ] `git status` shows no keystore or properties file.
