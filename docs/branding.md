# Branding decisions

## Status (2026-11-07)
- Name "Hanin" chosen. Checked: no Play Store collision, no GitHub collision.
- Logo variant A chosen. Native Arabic review of the noon letterform: done.
- Subtitle updated to "Find photos and videos by describing them" (videos are searchable since slice 13).
- `applicationId` decided: `io.github.aymanmh.hanin` (changed in slice 14.1; no public installs). Distribution: sideloaded via Obtainium, no Play listing.
- Still open: domain and social handles, trademark search (only if shipping commercially), a test of the mark with people who don't know the concept (smiley / bowl-of-food read).

## Name
**Hanin** (حنين): Arabic for nostalgia or longing. Subtitle: "Find photos and videos by describing them".
Always use the spelling "Hanin" (not Hanīn, Haneen). Secure the domain and handles under this spelling.

## Logo: Variant A
- Mark: the isolated Arabic letter noon (ن), drawn as a wide, asymmetrical bowl cradling one glowing dot.
- Bowl: thick stroke (24 on a 200 grid), round caps, amber-to-dusty-rose gradient.
- Dot: cream-gold with a soft halo, noticeably larger than in normal calligraphy, floating inside the bowl.
- App icon: mark on a deep warm navy tile.
- Small sizes (29 px and below): drop the halo, use solid colours, thicken the stroke (about 30) and enlarge the dot (radius about 22).
- One-colour version required (dark on cream, cream on dark) for favicons, watermarks and monochrome icons.

## Android adaptive icon
- Two 108 dp layers: foreground (gradient mark with halo) and background (flat #1F2133).
- Mark scaled to about 56 dp wide and centred, so it sits inside the 66 dp safe zone for every launcher mask.
- Monochrome layer for Android 13+ themed icons: bowl and dot only, no gradient or halo.

## Palette (working values)
| Role | Hex |
|---|---|
| Tile / dark background | #1F2133 |
| Bowl gradient start (amber) | #F4B266 |
| Bowl gradient end (dusty rose) | #E27D8E |
| Dot | #FFE9B8 |
| Cream background | #FBF3E8 |
| Ink on cream | #2B2230 |

## Wordmark
- Latin: lowercase "hanin", Nunito 800, with the dot of the "i" drawn as a gold circle echoing the noon's dot.
- Arabic: حنين, Noto Naskh Arabic 700, shown beneath the Latin.

## Risks and checks
- Noon.com (Gulf e-commerce, yellow brand): keep to rose/terracotta, avoid a yellow-dominant icon.
- The bowl-plus-dot can read as a smiley or a bowl of food: test with people who don't know the concept.
- Avoid a saturated red or orange dot (reads as a sun or flag).

## Source
Design canvas (variants A to D, lockup, Android icon sheet): https://claude.ai/artifact/B4Tc1GzpsGpjvKwWF2zVTS (private to the owner).
