# Slice 14: Hanin rebrand, Help and release 1.0.0

**Rev. 1 (2026-11-07).** Status: in progress. One commit per patch, in order; `./gradlew check`, `:app:compileBenchmarkKotlin` and `:app:compileReleaseKotlin` must pass before each commit.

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

- [ ] All three patches are committed, one commit each.
- [ ] `./gradlew check`, `:app:compileBenchmarkKotlin`, `:app:compileReleaseKotlin` pass before every commit.
- [ ] The report lists commit hashes, changes by module, test IDs, command results, the full string/rename list, `applicationId` handling, network audit, backup rules before/after, lint findings, the same-source pending decision, the documents note and verdict, release commands and device checks.
- [ ] Slice doc marked Closed (Rev. 2) with the closing notes.
