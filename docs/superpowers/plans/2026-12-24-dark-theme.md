# Dark theme aligned with the mockup palette — Implementation Plan

**Goal:** Dark theme with the brand identity of the light one (red main buttons, readable red text, visible rest marker) on every screen.

**Spec:** `docs/superpowers/specs/2026-12-24-dark-theme-design.md`

## Global Constraints

- English everywhere; Conventional Commits; colours only in `ui/theme`.
- No new dependency. Phase full-screen colours untouched.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass on the build machine (JDK 21).
- Update `docs/MASTER_PLAN.md` in the same PR. Do not check exit criteria needing a device.

## Tasks

- [x] **1. Palette + scheme tests (RED)** — `ThemePaletteTest`.
- [x] **2. Palette + schemes (GREEN)** — `Color.kt`, `Theme.kt`.
- [x] **3. Component helpers** — `ComponentColors.kt`; apply to Home Start, picker, complete, onboarding, settings, stop dialog.
- [x] **4. Rest marker** — `LocalRestMarker`, `markerColor` in Home strip + markers.
- [x] **5. Window background** — `colors.xml`, `values-night/colors.xml`, `themes.xml`.
- [x] **6. Previews** — dark previews for settings, music settings, complete, onboarding, stop dialog, workout (Home and picker already have one).
- [x] **7. Docs** — spec, this plan, `MASTER_PLAN.md`.
- [x] **8. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine. Passed 2026-12-24: 253 unit tests, 0 failures.
- [ ] **9. Device verification (user, PR debug build)** — see PR checklist.

## Test-first steps

| # | Element | RED test first | Then implement |
|---|---|---|---|
| A | Palette values | `ThemePaletteTest`: table values per theme | `PunchPalette`, `LightPalette`, `DarkPalette` |
| B | Contrast | text pairs ≥ 4.5, markers ≥ 3 in both palettes | adjust only if the issue table fails |
| C | Scheme mapping | red text = `primary`, button = `primaryContainer`, surfaces from palette | `Theme.kt` |
| D | Components, rest marker, window, previews | none (Compose/visual, device) | helpers, screens |
