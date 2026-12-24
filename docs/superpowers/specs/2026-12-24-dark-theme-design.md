# Dark theme aligned with the mockup palette — design spec

**Issue:** [#121](https://github.com/lespelos/punch-timer/issues/121) (UX issue of epic #4; follows #112–#114)
**Date:** 2026-12-24
**Design reference:** issue mockups (`home-dark`, `settings-dark`) and `docs/design/Maquette_PunchTimer.html`

## Problem

`DarkColors` sets `primary = #FFB4AB` with dark red content, so every button that uses `primary` (Start, Done, Next, switches) turns pale pink in the dark theme. The rest marker `#0F5A41` is nearly invisible on the near-black background. Some surfaces (bottom sheet, dialogs) fall back on Material baseline tints that do not belong to the palette, and the stop dialog is a hard-coded white card.

## Palette (issue table, single source of truth)

| Use | Light | Dark |
|---|---|---|
| Background | `#FFFFFF` | `#1D1413` |
| Text | `#1D1413` | `#F6E9E6` |
| Card | `#F6E9E6` | `#2E2220` |
| Main button, active switch | `#C4241C` / white | `#C4241C` / white |
| Selected chip or segment | `#1D1413` / white | `#F6E9E6` / `#1D1413` |
| Red text (section titles, text buttons) | `#A51C15` | `#FFB4AB` |
| Rest marker and strip | `#0F5A41` | `#2F9A74` |
| Outline, secondary text | `#7A6460` | `#A8928D` |
| Divider | `#E6D8D4` | `#4A3C39` |

Full-screen phase backgrounds (prep, work, rest, paused) are theme independent and unchanged.

## Design

- `Color.kt` declares a `PunchPalette` (one field per table row) and `LightPalette` / `DarkPalette`. No hex value lives outside `ui/theme`.
- `Theme.kt` builds both `ColorScheme`s (`lightScheme()`, `darkScheme()`) from the palettes. The two uses of red are separated:
  - `primary` / `onPrimary` = **red text** (`#A51C15` / `#FFB4AB`): what `TextButton`, `OutlinedButton` and links use, so text stays readable.
  - `primaryContainer` / `onPrimaryContainer` = **main button** (`#C4241C` / white) in both themes.
  - `onSurface` / `surface` = selected chip/segment pair (as Home already does).
  - `surfaceContainerLow`…`Highest` and `surfaceVariant` are set explicitly (background or card) so sheets, dialogs and app bars never show Material baseline tints.
- `ui/theme/ComponentColors.kt`: `mainButtonColors()` (Start, Done, Next, Allow notifications), `activeSwitchColors()` (checked track = main button), `selectedSegmentColors()` (settings segmented buttons: ink/blush fill like the Home chips).
- The rest marker differs per theme, so it is exposed as `LocalRestMarker` (provided by `PunchTimerTheme`) and a composable `markerColor(phase)`; the Home strip and duration markers use it. `phaseColor(phase)` stays the full-screen background colour.
- Stop dialog (the one hard-coded white surface) follows the theme: `surface` card, `Keep going` = selected pair, `End` = red text. The workout screen behind it is unchanged in both themes.
- Duration picker: the wheel highlight used `primaryContainer`, now the brand red; it moves to `surfaceContainerHigh` (card).
- No light flash: `values/colors.xml` + `values-night/colors.xml` define the window background used by `Theme.PunchTimer`, so the window is ink in a dark system before Compose draws. A user who forces Dark in a light system (or the reverse) still sees the system-theme window for one frame; avoiding that needs a splash theme, out of scope.

## Tests (JVM)

`ThemePaletteTest`: palette values per the table; every text pair of both palettes ≥ 4.5:1 (text on background/card, button and selected content, red text and secondary text on background/card); markers ≥ 3:1 (rest marker, main button, outline on background); schemes separate red text (`primary`) from the main button (`primaryContainer`); no surface colour outside the palette.

## Out of scope / pending

- Visual match and theme switching on device: pending device verification (no Compose UI tests).
- Red section titles: no settings section titles exist yet; `primary` already carries the right colour when added.
