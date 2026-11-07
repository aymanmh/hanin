# Hanin: icon and asset export list

Distribution is a GitHub release APK installed and updated through Obtainium. Not on Google Play or F-Droid (spec.md §1; branding.md status). Revised 2026-11-07. GitHub and Android specs checked against docs.github.com and developer.android.com; items marked (unverified) come from memory.

Project facts this depends on: minSdk 33, targetSdk 36 (toolchain-versions.md). So no legacy PNG mipmaps, no `-v26` resource qualifier, and themed (monochrome) icons work natively.

## 1. Master sources (keep in the repo under `docs/brand/`)
| File | Content |
|---|---|
| `hanin-mark.svg` | Mark on a 200 grid: gradient bowl, halo, dot |
| `hanin-mark-mono.svg` | Same geometry, one colour, no halo |
| `hanin-app-tile.svg` | The mark on the navy app tile (`#1F2133`, `rx` 44), for the README |
| `hanin-lockup-light.svg` / `-dark.svg` | Mark + "hanin" + حنين + subtitle. Text converted to outlines so the fonts (Nunito, Noto Naskh Arabic) are not needed |

## 2. In the Android project (`:app`, vector drawables, no PNGs)
| File | Spec |
|---|---|
| `res/drawable/ic_launcher_foreground.xml` | 108 x 108 dp vector, viewport 108. Gradient bowl, halo, dot. Mark about 56 dp wide, centred (Android requires 48 to 66 dp) |
| `res/values/ic_launcher_background.xml` | Colour `ic_launcher_background` = `#1F2133` |
| `res/drawable/ic_launcher_monochrome.xml` | 108 x 108 dp vector, same geometry, solid single colour, no gradient or halo |
| `res/mipmap-anydpi/ic_launcher.xml` | `<adaptive-icon>` with `<background>`, `<foreground>`, `<monochrome>` |
| Manifest | `android:icon="@mipmap/ic_launcher"`. `roundIcon` is optional and not needed |
| `res/drawable/ic_stat_indexing.xml` | 24 dp notification small icon for the background-indexing notification: white on transparent, bowl + dot only (check slice 05 for what it already specifies) |
| Splash (optional) | Reuse the foreground as the Android 12+ splash icon on `#1F2133` (check the SplashScreen icon size rules when building) (unverified) |
| Launcher label | `app_name` = "Hanin" |

Geometry for the 108 dp drawables (the 200-grid mark scaled by 0.364 and centred; same as the Android icon sheet on the design canvas):
- Bowl path: `M30.36,48.74 C30.36,66.94 46.38,72.04 59.48,69.86 C71.13,68.04 76.95,59.66 77.68,47.29`, stroke width 8.74, round caps and joins, no fill.
- Dot: circle centre (53.66, 43.65), radius 6.19, fill `#FFE9B8`.
- Halo (foreground only): circle centre (53.66, 43.65), radius 13.1, radial gradient `#FFD88A` 60% opacity to 0%.
- Bowl gradient: `#F4B266` to `#E27D8E`, left to right, slight downward slant.
- Monochrome: bowl and dot in one opaque colour; Android tints it.

## 3. GitHub repository
| Asset | Spec | File |
|---|---|---|
| Social preview | PNG, JPG or GIF, under 1 MB. 1280 x 640 px gives the best display; 640 x 320 is the minimum recommendation. Uploaded by hand in the repo's Settings > Social preview (it is not a file in git). Use a solid background | `social-preview-1280x640.png`: navy, lockup centred, subtitle |
| README header | Lockup SVG, light and dark variants, switched with a `<picture>` element using `prefers-color-scheme` (unverified) | `docs/brand/hanin-lockup-light.svg`, `-dark.svg` |
| README screenshots | 3 to 4 PNGs at the phone's native resolution (the S22 is 1080 x 2340) (unverified). Photos used must be openly licensed or your own, never private photos | `docs/screenshots/01-search.png` etc. |

Suggested screenshots: (1) a natural-language query with results, (2) a second query, (3) viewer, (4) video result, (5) onboarding / model download.

## 4. Release assets (Obtainium)
- Obtainium reads the APK's own icon and label; no separate store assets are needed.
- Stable asset names: `hanin.apk` and `hanin.apk.sha256`. Slice 14.3 renamed the release script's output from `semantic-photo-search.apk`; the name must never change now. The `SPS_RELEASE_*` signing properties keep their names and must match `~/.gradle/gradle.properties`.

## 5. Parked (not planned)
If Google Play ever comes back: app icon 512 x 512 px 32-bit PNG with alpha, max 1024 KB; feature graphic 1024 x 500 px JPEG or 24-bit PNG without alpha; phone screenshots 9:16, min 1080 x 1920 px, 2 to 8 each, JPEG or 24-bit PNG without alpha, each side 320 to 3840 px with the long side at most twice the short side. For F-Droid or IzzyOnDroid, reuse the same files in that project's metadata format (not checked).

## 6. Open items
1. ~~Make the project documents agree on the name and application ID.~~ Done in slice 14.1: the docs use "Hanin" and `io.github.aymanmh.hanin` (the Kotlin package stayed `io.github.aymanmh.semanticphotosearch`; it moved to `io.github.aymanmh.hanin` in 14.5.4).
2. ~~Rename the release asset.~~ Done in slice 14.3: the script writes `dist/hanin.apk` and `dist/hanin.apk.sha256`.
