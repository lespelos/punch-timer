# Home screen redesign — design spec

**Issue:** [#113](https://github.com/lespelos/punch-timer/issues/113) (second of three UX issues; depends on #112, merged in PR #118)
**Date:** 2026-12-23
**Design reference:** `docs/design/Maquette_PunchTimer.html` (Home screen)

## Goal

Start a workout in seconds without a keyboard: pick a preset or adjust a few large controls, see the total, press Start. The music setting (the app's differentiator) moves onto Home.

## Layout (top to bottom)

1. Top bar (`PunchTimer` + Settings icon, unchanged).
2. Three equal-width 48dp pill preset chips (custom, selected = ink fill): Boxing 12 × 0:10/3:00/1:00, Tabata 8 × 0:10/0:20/0:10, HIIT 10 × 0:10/0:40/0:20.
3. Rounds stepper card: 72dp round `−` / `+`, 84sp bold number with a plural `round(s)` label.
4. Three duration rows (Prep, Work, Rest), 80dp, tappable across the width: phase colour marker (`phaseColor()`), label, `M:SS` at 42sp, chevron. Tap opens `DurationPickerSheet` (#112).
5. `Pause music` `SingleChoiceSegmentedButtonRow`: During rest / During work / Never.
6. `Scaffold` `bottomBar`: decorative sequence strip (hidden from TalkBack), `M:SS total`, full-width 76dp `Start` button with play icon. The middle scrolls; the bottom bar stays.

## State and behaviour

- **Single source of truth is DataStore.** `HomeViewModel.uiState` is `combine(workoutConfig, musicSettings)` mapped to a typed `HomeUiState` (`stateIn` Eagerly). Every action writes to `SettingsRepository`; the UI follows the stored value, so persistence and restore-on-launch need no extra code. `loaded = false` until the first emission and `canStart == loaded`, so Start is disabled before the config is read. Text fields and `*Error` flags (and their strings) are removed.
- **Single transaction writes.** New `SettingsRepository.updateWorkoutSetup(rounds, prepMs, workMs, restMs)` (one `edit`) is used for presets *and* single-field changes (the unchanged fields are re-written with their current value). New `updateMusicPauseMode(rest, work)` writes both booleans in one `edit`. The existing per-field functions stay (Settings screens use them).
- **Presets:** constants in `HOME_PRESETS` (`HomeLogic.kt`), one place, so Phase 5 (#5) can replace the list; no Room, no editor. A chip is selected iff all four values match (`matchingPreset`), so changing a value deselects and restoring it reselects.
- **Rounds:** 1–99. `−` disabled at 1, `+` at ≥ 99. A stored value above 99 displays and works; `+` never lowers it, `−` steps down from it (that is the first rewrite). Not clamped at load.
- **Durations:** prep ≥ 0, work ≥ 1, rest ≥ 0 (the picker already enforces the minimum; the VM coerces as a second guard so `WorkoutConfig`'s `require` can never fail).
- **Total:** `prep + rounds × work + (rounds − 1) × rest` (47:10 / 4:00 / 9:50 for the presets).
- **Strip:** `stripBlocks()` returns alternating WORK/REST blocks, at most 30 rounds, no trailing rest after the final round (only when all rounds are drawn), zero rests skipped; drawn as weighted boxes in `phaseColor()`.
- **Music selector:** `MusicChoice` enum maps to the booleans (rest = true/false, work = false/true, never = false/false). When both are on (reachable from Settings) `musicChoiceOf` returns null: no option selected and nothing is rewritten until the user picks one.
- **Start:** unchanged (`WorkoutService.ACTION_START`, then navigate). The existing "running workout → forward to Timer" effect stays.
- **Decision / assumption (flagged for confirmation in the PR):** the music selector is on Home (the issue's default if unanswered). If the maintainer prefers a lighter Home, only the selector UI is removed; the mapping and repository function stay independent.

## Accessibility

- `−`/`+` have content descriptions ("Fewer rounds"/"More rounds"); the rounds block is one polite live region announcing "12 rounds" when it changes.
- Each duration row is one merged button node: "Work, 3 minutes". Labels are always shown (colour never alone).
- Number sizes are fixed `sp` in cards with flexible height; the content scrolls, so 200% font scale works. 360 × 640dp keeps Start visible via the bottom bar. Both light and dark `@Preview`s.

## Testing

- JVM (`HomeLogicTest`): totals, preset matching, rounds limits incl. > 99, strip rules, music mapping incl. both-on.
- JVM (`HomeViewModelTest`, shared-TestDispatcher pattern from the decision log): load, presets in one write, deselect/reselect, rounds limits and > 99, durations, work minimum, music mapping and persistence, both-on untouched, existing `isWorkoutRunning` tests.
- Layout, 200% font, 360 × 640, TalkBack, keyboard-never-shown and restart persistence on device: **UNVERIFIED** by the agent (no Compose UI test deps yet).

## Open points for the user (carried over from #112)

Wheel wrap-around (maquette wraps, ours does not) is not applied. Palette and typography (Barlow / Barlow Condensed) were applied after the first review, app-wide via `PunchTimerTheme`; chips, cards, rows, selector, strip and Start follow the maquette.

## Out of scope

User presets, history, Room (#5); settings redesign; French; new typeface; app icon.
