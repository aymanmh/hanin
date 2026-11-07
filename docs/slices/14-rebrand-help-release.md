# Slice 14: Hanin rebrand, Help and release 1.0.0

**Rev. 4 (2026-11-07). Status: Closed.** Patch 14.5 reopened the slice for five follow-up patches (Help labels, palette, Gradle deprecations, package rename, repo URL/release polish) and closed it again; 14.5 shipped as part of 1.0.0 rather than a 1.0.1 release.

**Rev. 3 (2026-11-07). Status: Closed.** Patch 14.4 reopened the slice briefly for the Settings layout fix (two groups, dividers only between rows within a group) and closed it again.

**Rev. 2 (2026-11-07). Status: Closed.** Rev. 1 was the plan; this revision records what landed. One commit per patch, in order; `./gradlew check`, `:app:compileBenchmarkKotlin` and `:app:compileReleaseKotlin` must pass before each commit.

**Prerequisites:** slices 0–13 (including 1a and 9). Distribution is a sideloaded GitHub-release APK tracked by Obtainium. There is no Play Store listing, so `asset-export-list.md` §3 (Play listing) and §4 (social preview) are out of scope. Historical slice docs keep their content.

## Read first

- `AGENTS.md`, `docs/branding.md`, `docs/asset-export-list.md`, `docs/spec.md`
- `slices/01a-release-signing.md`
- `slices/09-settings-release.md` (the release/versioning part)

## 14.1 — Rebrand to Hanin

**Status:** implemented in this patch (see the closing notes at the end of this document).

### Name and copy

- App name **Hanin**; subtitle **"Find photos and videos by describing them"**.
- Replace every user-facing "Semantic Photo Search" / "Photo Search" / similar app name: launcher label, onboarding, About, licenses screen, notification channel names (IDs unchanged), notification text, Share/Open-with labels, worker/notification titles, error copy. Grep strings, Kotlin and the manifest; list every change in the report.
- About and the onboarding welcome show the mark, "Hanin" and the subtitle, in the app's normal typeface. Do not bundle Nunito or Noto Naskh Arabic. Lockups are not available; do not create them.
- Update `spec.md`, `AGENTS.md`, `README.md`, and current docs that name the app. Historical slice docs keep their content. Add a one-line note to `spec.md` that the app was renamed in slice 14.

### `applicationId`

- `applicationId = "io.github.aymanmh.hanin"`. **Do not rename the Kotlin package or namespace.**
- Follow everything keyed to the old ID: FileProvider/ContentProvider authorities (both use `${applicationId}`), WorkManager unique names, deep links, intent actions, benchmark/test configs, baseline profile, scripts. Hard-coded old strings change; values built from `applicationId` follow automatically.
- The release keystore file and alias keep their existing names; signing does not change.
- Record in `runtime-behaviour.md` / the spec decision log that a dev phone uninstalls the old app and re-indexes once.

### Logo (Variant A)

Masters (source of truth, not edited or regenerated): `docs/brand/hanin-mark.svg` (gradient bowl, halo, dot on a 200 grid) and `docs/brand/hanin-mark-mono.svg`. Note: the masters were found at `docs/hanin-mark*.svg`; moved unchanged to `docs/brand/` to match `asset-export-list.md` §1.

- App tile: `docs/brand/hanin-app-tile.svg` = the mark with a navy `#1F2133` rect (`rx` 44 on the 200 grid) as the first element after `<defs>`.
- Small sizes (≤ 29 px / 24 dp): no halo, stroke ≈ 30, dot radius ≈ 22 on the 200 grid, solid bowl `#EE9A78` and dot `#FFE9B8`.
- Android, vector drawables only (no PNG mipmaps; minSdk 33):
  - `res/drawable/ic_launcher_foreground.xml`: 108 dp, viewport 108, 108 dp geometry from `asset-export-list.md` §2 (masters × 0.364, mark ≈ 56 dp wide, centred). `<aapt:attr>` gradients: linear bowl, radial halo. If the master and the listed geometry disagree, the master wins and the difference is reported.
  - `res/values/ic_launcher_background.xml`: `#1F2133`.
  - `res/drawable/ic_launcher_monochrome.xml`: same geometry as `hanin-mark-mono.svg`, solid opaque colour (vector drawables have no `currentColor`).
  - `res/mipmap-anydpi/ic_launcher.xml`: adaptive icon with background, foreground and monochrome. No `roundIcon`.
  - Notification small icon (24 dp): small-size geometry, white on transparent; replaces the indexing notification icon.
  - Splash (Android 12+ SplashScreen API): the mark on `#1F2133`. State the splash icon size and safe-area rules applied.
  - In-app mark (About, onboarding welcome): a vector drawable from `hanin-mark.svg`; use the small-size variant if ever drawn at ≤ 29 px.
- If the theme colours clash with the new icon, report it; do not redesign the theme in this slice.

### Device checks (14.1)

- Launcher icon under circle, squircle and rounded masks.
- Themed icons on.
- Notification icon in the status bar and shade.
- Splash screen.
- About and onboarding header in light and dark mode.

## 14.2 — Help

**Status:** implemented in this patch.

- A standalone Help screen reachable from **Settings → Help** and a **Help** link on About.
- A contextual **"Not finding it? Search tips"** link in the search-results empty state and below weak results. The app has no distinct "weak" state (only the "Less relevant" divider), so this version places it only in the empty state. It opens Help scrolled to **"Searching well"**.
- Static, offline, no WebView. Expandable cards, all collapsed except the first; the deep link expands its target.
- Copy is final and used verbatim as string resources. No `indexVideos` variant in this version: the copy covers photos and videos.
- Add the Help copy to the slice's string audit so future copy changes stay in one place.

### Help copy and string resources

| Section | Resource |
|---|---|
| What Hanin does | `help_what_hanin_does` |
| Searching well | `help_searching_well` |
| What Hanin can't do | `help_what_hanin_cant_do` |
| Indexing | `help_indexing` |
| Privacy | `help_privacy` |
| Access and folders | `help_access_folders` |
| Skipped items | `help_skipped_items` |
| Storage | `help_storage` |
| I know it's there, but Hanin can't find it | `help_cant_find_it` |

The full text is the prompt's "Help copy" block, verbatim in `app/src/main/res/values/strings.xml` (`help_*`). Labels referenced by the copy (`Media access`, `Search videos`, `Advanced`, `Clear index`, `Retry`, `Skipped`) must match the actual UI; differences are reported, not silently changed in the copy.

### Tests and device checks

- **U-HELP** for the pure section/deep-link state helper: default state expands only the first section; a deep link expands the target and reports its index; an unknown ID falls back to the first.
- Device: open Help from Settings, About and the empty search state; the deep link expands "Searching well"; long text wraps at the largest font size and in dark mode.

## 14.3 — Hardening, check and 1.0.0

**Status:** implemented in this patch.

1. **Pending clamp.** Confirm pending is clamped at ≥ 0 wherever it is derived (banner, notification, Advanced status, `indexedFraction`). Add a test for eligible < indexed → pending 0.
2. **Same-source pending (conditional).** Pending is a live indexed count minus a stored eligible count. Change both terms to one source only if it is tiny: confined to the pending/fraction derivation, no contract change, no new storage, no new trigger. Otherwise make no change and record the reason in the spec as accepted.
3. **Network audit.** List every network call site; confirm the model download (onboarding and Advanced → download again) is the only one. Confirm no analytics/crash-reporting/other network libraries, including transitively (dependency tree). Confirm HTTPS and pinned SHA-256 verification before use or replacement; a mismatch deletes the partial file, keeps the previous model and shows the existing failure/retry. If already in place, point to the test; otherwise add it with tests. `allowBackup` / `dataExtractionRules`: exclude the index database and model from cloud backup and device transfer; state what was there before.
4. **Lint security.** Make Android Lint's Security category fail the build. Fix or justify (suppression + comment) anything it reports.
5. **Documents indexing — check only.** `docs/notes/document-indexing-feasibility.md`: pages as images in the existing item/frame model; access (SAF, `MANAGE_EXTERNAL_STORAGE`, sideloading); `PdfRenderer` cost/ETA; image-model quality on text-heavy pages versus a text-embedding path; verdict: fits as-is / fits with changes / separate design.
6. **Release 1.0.0 (last).** `versionName 1.0.0`, `versionCode` above every installed build (tag rule: 10000). Follow the tag-based versioning from slice 9; release tag `v1.0.0`. Confirm one signed GitHub-release APK that Obtainium can track (tag matches `versionName`, stable APK name). Document release steps in `docs/release.md` if missing. Do not create the tag or GitHub release; list the commands for the human.

### Tests and device checks (14.3)

- **U-PENDING**: eligible < indexed → pending 0.
- **U-DL5** extension: a non-pinned hash never replaces the installed model and deletes the partial file.
- Device: none new beyond the release-install check; the report lists the commands.

## Docs to update

- `test-plan.md`: U-HELP, U-PENDING, U-DL5 addition, D-34–D-38 (rebrand/help device checks).
- `spec.md`: rename note, product name and `applicationId`, decision log (rename, new ID + reinstall, same-source pending decision).
- `code-contracts.md`: only if a contract changed (none expected).
- `runtime-behaviour.md`: new `applicationId`, intent action/authority note, dev-phone reinstall note.
- `toolchain-versions.md`: any new dependency (none expected; SplashScreen uses platform attributes).
- `docs/release.md`: release commands and the stable `hanin.apk` asset.

## Done when

- [ ] All ten patches (14.1–14.5.6) are committed, one commit each.
- [ ] `./gradlew check`, `:app:compileBenchmarkKotlin`, `:app:compileReleaseKotlin` pass before every commit.
- [ ] The report lists commit hashes, changes by module, test IDs, command results, the full string/rename list, `applicationId` handling, network audit, backup rules before/after, lint findings, the same-source pending decision, the documents note and verdict, release commands and device checks.
- [ ] Slice doc marked Closed (Rev. 4) with the closing notes.

---

## Closing notes (Rev. 2)

### Commits

| Patch | Commit | Content |
|---|---|---|
| 14.1 | `433b0d2` | Hanin name, subtitle, icon set, `applicationId`, docs and scripts |
| 14.2 | `b168756` | Offline Help screen, U-HELP, Settings/About entries, search empty-state deep link |
| 14.3 | `0e9a62f` | Pending clamp test, model-install hash guard, network/backup audit, Security lint, documents note, release 1.0.0 docs and asset name |
| 14.4 | `25776b9` | Settings rows grouped through one helper; dividers within groups only; 12 dp group gap; D-40 |
| 14.5.1 | `3a6ddd1` | Help copy uses "Retry skipped items" and "Skipped items" |
| 14.5.2 | `3a9b173` | Warm light/dark fallback palette from the icon masters; dynamic color unchanged |
| 14.5.3 | `9a1558e` | `providers.exec` for the tag version; remaining `setVisible` warning recorded as AGP/KSP-side |
| 14.5.4 | `b2b7cf6` | Package/namespace move, `HaninApp`/`HaninTheme`/`Theme.Hanin`; Worker FQNs kept stable; D-42 |
| 14.5.5 | `3cd5304` | Repo URL, release-script guards, release docs, D-41–D-43 |
| 14.5.6 | the commit that adds this row | Docs: first published release is 1.0.0; default builds are 0.0.22 until the v1.0.0 tag exists |

### String and rename audit (14.1)

User-facing changes: `app_name` "Semantic Photo Search" → "Hanin"; new `app_subtitle` "Find photos and videos by describing them" (About and onboarding welcome); `onboarding_title` "Set up Semantic Photo Search" → "Set up Hanin"; `onboarding_photos_body` starts "Hanin reads…"; `about_gpl_notice` starts "Hanin is…". The About header and the onboarding welcome now show `ic_hanin_mark` + "Hanin" + the subtitle. The search top bar already used `app_name`, so it follows. No notification-channel name, notification title/text, Share/Open-with label or error string contained the app name, so none changed; the channel IDs (`indexing`, `indexing_done`) are unchanged. The share log archive name changed `semantic-photo-search-logs.zip` → `hanin-logs.zip`. The GPL headers changed "Semantic Photo Search" → "Hanin" mechanically in all Kotlin/Gradle sources and the scripts.

### `applicationId` (14.1)

`applicationId = io.github.aymanmh.hanin`; the Kotlin package/namespace stays `io.github.aymanmh.semanticphotosearch`; the release keystore/alias and the `SPS_RELEASE_*` property names are unchanged. Handled:

- FileProvider and AndroidX Startup authorities use `${applicationId}`; the merged manifest shows `io.github.aymanmh.hanin.fileprovider` and `io.github.aymanmh.hanin.androidx-startup`. The benchmark build automatically becomes `io.github.aymanmh.hanin.benchmark`.
- No deep links exist. No baseline profile exists. No WorkManager unique name is derived from the package (`model-download`, `index-updates`, the charging-wait tags are unchanged).
- The hard-coded indexing toggle action changed to `io.github.aymanmh.hanin.action.TOGGLE_PAUSE_INDEXING`.
- `scripts/install-benchmark.sh` uses the new benchmark ID; `scripts/release.sh` writes the stable `dist/hanin.apk`; `scripts/setup-host.sh`'s title changed (its shell-rc marker uses the old project slug deliberately, so existing blocks are not duplicated); the dev/release keystore paths and filenames are unchanged.
- `docs/manual-qa.md` and the eval-path example in `docs/test-plan.md` use the new ID. The Room schema path stays under the Kotlin package.
- Dev phones must uninstall the old app and index once. Recorded in `runtime-behaviour.md` and the spec decision log.

### Logo / icon (14.1)

The masters were found at `docs/hanin-mark.svg` and `docs/hanin-mark-mono.svg`, not under `docs/brand/`; they were moved unchanged to `docs/brand/` (no content edit). `docs/brand/hanin-app-tile.svg` adds the navy tile. The 108 dp foreground uses the asset-export-list §2 geometry exactly (master × 0.364); no master/list mismatch was found. The launcher uses background + foreground + monochrome, no `roundIcon`; the notification icon is the small-size geometry (stroke 30, dot r 22, no halo) white on transparent; the splash uses the platform Android 12+ attributes (`windowSplashScreenAnimatedIcon` = the 108 dp foreground, background/icon background `#1F2133`), with the system's 240 dp splash container and the 160 dp circle for an icon with a background; the 56 dp mark scales to about 124 dp and stays inside it. No SplashScreen library was added. The theme palette is a cool blue while the icon is navy/amber/rose; this is a mild mismatch, not a bad clash, and the theme was not redesigned (reported, not changed).

### Help (14.2)

- Settings → Help, About → Help, and the empty search result **"Not finding it? Search tips"** open the same static screen. The link deep-links `searching-well`; `helpInitialState` expands the first card and the target and sets the scroll index.
- Copy is verbatim in `help_*` resources; a script compared the rendered strings with the prompt's copy and they match exactly. No `indexVideos` variant is used because the copy covers both kinds.
- Label check: **Media access**, **Search videos**, **Advanced** and **Clear index** match the UI. The copy's "Retry" and "Skipped" are concepts, not standalone labels: the UI says **Retry skipped items** and **Skipped items** (Home says "N skipped"). Reported, copy and UI unchanged.
- There is no distinct weak-results state, only the "Less relevant" divider, so the contextual link is in the empty state only, as the prompt allows.
- U-HELP: default expansion, deep-link expansion/index, deep link to the first section, unknown ID, unique stable IDs/last section.

### Pending clamp and same-source decision (14.3)

- Banner pending is clamped in `BannerCountsRule.pending` for both the active-progress and idle subtraction paths. Advanced pending is `IndexDiff.plan` work units (non-negative by construction). The completion notification uses item totals, not a subtraction. `indexedFraction` now clamps both ends (`coerceIn(0f, 1f)`) in `SearchPhotos` and `SearchViewModel`.
- U-PENDING 1: eligible 100, indexed 120 → pending 0. The existing U-UI 6 cases still pass.
- **Same-source pending: no change.** Combining the live indexed count and the stored eligible count would need the catalog in the banner/fraction derivation, a new dependency/contract change and a possible MediaStore read on every progress tick. It is not confined to the derivation, so the two-source version plus the clamp is accepted and recorded in the spec decision log.

### Network audit (14.3)

- One call site: `ModelDownloadWorker` (`OkHttpClient.newCall(...).execute()` against `ModelArtifact.URL`, `https://huggingface.co/.../resolve/<pinned commit>/...`). Onboarding and Advanced → Download again both go through the same `ModelDownloadScheduler`/worker. No other `URL`, `HttpURLConnection`, Retrofit or OkHttp use in `main`.
- Release dependency tree (`:app:dependencies --configuration releaseRuntimeClasspath`) contains OkHttp and no analytics, crash-reporting or ads library (no Firebase, Crashlytics, Sentry, AppCenter, Amplitude, Mixpanel, Segment, Datadog, Bugsnag, Play Services). Coil is used for local content URIs; no Coil network fetcher is added.
- The worker verifies the pinned size and SHA-256 after the download; a mismatch deletes the `.part`, retries once without `Range`, then fails with the existing hash error. The previous model is only replaced by `installVerifiedPart` after the match. Added defense in depth in `ModelFilesImpl`: a non-pinned hash is rejected and the part deleted before any move; U-DL5's new case proves the old model is untouched. The existing hash retry policy is U-DL5 5.
- Backup before/after: `android:allowBackup="false"` and `data_extraction_rules.xml` already excluded `root`, `file`, `database`, `sharedpref` and `external` (`path="."`) in both cloud backup and device transfer. Slice 14.3 changed no rule; it added a comment stating that the index database and model are intentionally covered by the no-backup policy.

### Lint (14.3)

- `app/build.gradle.kts` now sets `abortOnError = true`; `app/lint.xml` promotes the **Security** category to `error` (verified by temporarily exposing `SetWorldReadable`: the build failed with that check as an error).
- Findings: `SetWorldReadable` in the debug/benchmark dev tools (`writeResult` makes the eval JSON readable for `adb pull`) is justified with `@SuppressLint("SetWorldReadable")` and a comment; it is dev-tools-only, writes backend/timing data, never photo content. `ExportedContentProvider` on the AndroidX Startup provider is fixed by an explicit `android:exported="false"`.
- Four `UnsafeOptInUsageError` findings in the Viewer were fixed with `@androidx.annotation.OptIn(UnstableApi::class)`. No baseline and no other suppressions.

### Documents note (14.3)

`docs/notes/document-indexing-feasibility.md`. Verdict: **needs a separate design**. Pages-as-frames fit the shape, but `MediaKind`, `MediaItem` (page count), the catalog/SAF access, Room/`VectorIndex`, `SearchInput.Similar`, `ScoredItem` and the Viewer change (public contracts), and image embeddings alone are weak on text-heavy pages; a useful version needs text extraction/OCR and a text-embedding path. `PdfRenderer` is enough for rendering; cost is roughly a photo per page (estimate, to measure).

### Release 1.0.0 (14.3)

- Versioning stays tag-based: tag `v1.0.0`, `versionName` 1.0.0, `versionCode = 1*10000 + 0*100 + 0 = 10000`, higher than `v0.0.22` (22). `scripts/release.sh 1.0.0` passes the values to Gradle and creates the tag only after the signed APK passes `apksigner`.
- Verified locally with `:app:assembleRelease -Psps.versionName=1.0.0 -Psps.versionCode=10000`: one signed APK; `apksigner verify` shows the release certificate; `aapt2 dump badging` shows `io.github.aymanmh.hanin`, versionCode 10000, versionName 1.0.0 and label Hanin; the release resources contain no `devtools_*` strings and 22 `help_*` strings.
- Asset: `dist/hanin.apk` + `hanin.apk.sha256` (stable). Steps in `docs/release.md`. **The tag and GitHub release were not created.**

### Settings layout (14.4)

All Settings rows now render through one `SettingsGroup` helper: it inserts a divider between adjacent rows only, so there is none above the first row or below the last row of a group. The preference rows (media access, excluded folders, search history + clear, videos, storage, retry skipped) form group 1; Advanced, Help and About (plus the debug-only Developer entry) form group 2. The two groups are separated by 12 dp, the app's existing vertical section spacing. Row content, order, padding, icons, text and navigation are unchanged; no strings or dependencies were added.

### 14.5 follow-up (14.5.1–14.5.5)

- 14.5.1: the Help copy now uses the actual UI labels **Retry skipped items** and **Skipped items**; no test asserted the old copy.
- 14.5.2: the fallback light/dark schemes come from navy `#1F2133`, amber `#F4B266` and rose `#E27D8E`; dynamic color stays on. Contrast is ≥ 4.5:1 for text roles and ≥ 3:1 for icons/dividers in both modes.
- 14.5.3: the configuration-time `git describe` process is now `providers.exec`. The remaining `Configuration.setVisible` warning is emitted by AGP 9.4.0 and KSP 2.3.12; AGP 9.4.1 and KSP 2.3.13 were tested and still emit it, so it is recorded in `toolchain-versions.md`.
- 14.5.4: the Kotlin package/namespace moves to `io.github.aymanmh.hanin`; `PhotoSearchApp` → `HaninApp`, `SemanticPhotoSearchTheme` → `HaninTheme`, `Theme.SemanticPhotoSearch` → `Theme.Hanin`. WorkManager persists class names, so `ModelDownloadWorker`, `UpdateWorker` and `IndexWhenChargingWorker` keep their old packages; all three unique works use `REPLACE`/`UPDATE`/`APPEND_OR_REPLACE`, no `KEEP`.
- 14.5.5: the About URL points to `https://github.com/aymanmh/hanin`; `release.sh` now fails before building when there is no `origin` remote or `gh` is not authenticated. The 1.0.0 release order is in `release.md`.

### Device checks for the human

D-34 launcher masks/themed icon, D-35 notification icon, D-36 splash, D-37 About/onboarding header in light/dark, D-38 Help from three entries + deep link + largest font/dark mode, D-39 fresh `adb install dist/hanin.apk` (1.0.0 / 10000, label Hanin, no dev tools or score overlay), D-40 Settings dividers/group gap in light/dark at the largest font, D-41 palette on all screens, D-42 post-package-move smoke test, D-43 in-place 1.0.0 update. Details and pass criteria are in `docs/test-plan.md`.
