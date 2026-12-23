# Duration picker bottom sheet — design spec

**Issue:** [#112](https://github.com/lespelos/punch-timer/issues/112) (first of three UX issues; Home redesign #113 depends on it)
**Date:** 2026-12-23
**Design reference:** `docs/design/Maquette_PunchTimer.html` (Home screen, `sheet` block: wheel sizes 60/34/26, band `72dp` high with 24dp radius, 48dp quick picks, Cancel + wider Done)

## Goal

A reusable Material 3 `ModalBottomSheet` to pick a duration in minutes and seconds, so nobody types "180" to get a 3-minute round. It is **not** wired into Home here (#113).

## Public API

```kotlin
@Composable
fun DurationPickerSheet(
    title: String,
    initialSeconds: Int,
    minSeconds: Int,
    quickPicksSeconds: List<Int>,
    onConfirm: (Int) -> Unit,   // only on Done
    onDismiss: () -> Unit,      // Cancel, back, swipe down, outside tap
    modifier: Modifier = Modifier,
)
```

The host shows the sheet while it is in composition and removes it in either callback. Titles come from `duration_picker_title_prep|work|rest` strings (the caller picks one). Work passes `minSeconds = 1`, prep/rest `0`.

## Design decisions

1. **In-house wheel, no library.** A `LazyColumn` with `rememberSnapFlingBehavior(SnapPosition.Center)` and two empty spacer items at each end (so the first/last value can reach the centre slot). The issue's candidate (Compose-Pickers) has no generic-enough API for off-step values and adds a dependency for ~100 lines; avoiding the licence/BOM-compat check entirely. No new dependency.
2. **Selection = total seconds.** One `rememberSaveable` `Int` (survives rotation). Minutes wheel changes `m` and keeps `s`; seconds wheel the reverse. All conversion lives in pure functions (`DurationPickerLogic.kt`) so it is JVM-tested.
3. **Off-step values are never rounded.** The seconds wheel is `0..55 step 5`, **plus** the initial seconds when they are not a multiple of 5 (e.g. 47 → `…45, 47, 50…`), inserted in order. The wheel opens on that exact value, so Done without scrolling returns the unchanged total. Once the user moves to another value the off-step entry stays reachable for the rest of the session.
4. **Out of range input.** Durations ≥ 1 h are out of scope; the initial value is clamped to `0..59:59` so the wheels can always represent it.
5. **Min / Done.** `Done` is enabled iff `selected >= minSeconds`. Quick picks are not filtered (a 0:00 prep pick is legal; for work the Done button simply stays disabled).
6. **Cancel semantics.** Nothing is reported until Done. Cancel/back/swipe/outside-tap all go through `onDismiss`. Done and Cancel first animate the sheet away (`sheetState.hide()`), then call back. `skipPartiallyExpanded = true` (the sheet is short; avoids a half-height state).
7. **Wheel rendering.** 5 visible rows of 64dp; centre number 56 / neighbours 34 / far 26 (dp-based sizes: they do not grow with the system font scale, otherwise 200% would overflow fixed-height rows; unit label, title, buttons still scale). Centre sits on a `primaryContainer` rounded band with its unit (`min` / `s`) beside it. Neighbours use `onSurfaceVariant` fully opaque (no alpha fade) so contrast stays ≥ 4.5:1 in both themes. Sizes follow the live centred item while scrolling. Tapping any visible cell selects it (the wheel then animates to it). The design's HTML wraps the wheels around (circular); the issue says 0–59 / 0–55 so ours do not wrap — noted for review.
8. **Quick picks** move the wheels and keep the sheet open. Labels use `formatDuration()`. At font scale ≥ 1.5 they lay out as 2 × 2 instead of 4 × 1.
9. **Accessibility.** The sheet body scrolls vertically (actions stay reachable at 200% font on 360 × 640dp). Each wheel is one semantics node: `contentDescription` = "Minutes"/"Seconds", `stateDescription` = "3 minutes" (plurals), and custom actions "Increase"/"Decrease". Individual cells are cleared from the a11y tree (touch only). Cells, quick picks and actions are ≥ 48dp. Title is marked as a heading.
10. **Theme.** Uses the current Material 3 baseline colour scheme via `MaterialTheme`; the maquette's palette/fonts (Barlow) are a later, app-wide theming concern, not part of this issue.
11. **Strings** in `res/values/strings.xml`, English only (French is out of scope).

## Testing

- JVM unit tests (`DurationPickerLogicTest`): minute/second split and join, minutes↔seconds independence, clamping, wheel value lists (including the off-step 47 s case), minimum / Done enablement, zero padding.
- `@Preview`s for light and dark (the dark one uses a 47 s off-step value).
- Gesture/snap behaviour, TalkBack, 200% font and rotation are **UI behaviour with no JVM seam**; the repo has no Compose UI test deps yet (ideas backlog). They are listed as device checks in the PR and are UNVERIFIED by the agent.

## Out of scope

Wiring into Home (#113), durations ≥ 1 h, French translation, app-wide theme/typography from the maquette, Compose UI tests.
