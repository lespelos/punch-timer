# Home screen redesign — Implementation Plan

**Goal:** Presets, rounds stepper, duration rows (picker from #112), music segmented button and a bottom bar with total + Start on Home.

**Spec:** `docs/superpowers/specs/2026-12-23-home-redesign-design.md`

## Global Constraints

- English everywhere; Conventional Commits; TDD for logic and ViewModel.
- Colours via `phaseColor()`; strings in `strings.xml`; no new dependency.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass (build machine, JDK 21).
- Update `docs/MASTER_PLAN.md` in the same PR. Do not check exit criteria needing a device.

## Tasks

- [x] **1. Pure logic (TDD)** — `HomeLogicTest` → `HomeLogic.kt`: presets, total, matching, rounds, strip, music mapping.
- [x] **2. Repository** — `updateWorkoutSetup` and `updateMusicPauseMode` (single `edit` each).
- [x] **3. ViewModel (TDD)** — rewrite `HomeViewModelTest` → typed `HomeUiState` derived from DataStore flows; actions.
- [x] **4. UI** — `HomeScreen` (scaffold, sheet host), `HomeComponents` (chips, stepper, rows, selector, bottom bar/strip), light/dark previews, strings (old text-field strings removed).
- [x] **5. Docs** — spec, this plan, `MASTER_PLAN.md`.
- [x] **6. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine. Passed 2026-12-23: 212 unit tests (HomeLogicTest 11, HomeViewModelTest 14), 0 failures.
- [ ] **7. Device verification (user, PR debug build)** — see PR checklist.

## Test-first steps per UI element

Each step: write the failing test (RED), implement (GREEN), refactor. Logic lives in `HomeLogic.kt` / `HomeViewModel`, so every element is covered by JVM tests; composables stay thin. Layout-level checks are device-verified (no Compose UI test deps yet).

| # | Element | RED test first | Then implement |
|---|---|---|---|
| A | Preset chips (Boxing/Tabata/HIIT) | `HomeLogicTest`: preset list is Boxing, Tabata, HIIT with the issue's values; `matchingPreset` matches only when all four values match. `HomeViewModelTest`: `applyPreset` stores all four values via one `updateWorkoutSetup`; changing one value deselects, restoring it reselects | `HOME_PRESETS`, `matchingPreset`, `HomeViewModel.applyPreset`, preset chips |
| B | Rounds stepper | `HomeLogicTest`: limits 1..99; a stored value > 99 is not pulled down by `+` and steps down by `−`. `HomeViewModelTest`: `−` at 1 and `+` at 99 are no-ops; a stored value > 99 displays unchanged until a button is pressed | rounds limit helpers, `HomeViewModel` rounds actions, `RoundsStepper` (72dp buttons, 84sp number, live region, content descriptions) |
| C | Duration rows (Prep/Work/Rest) + picker | `HomeViewModelTest`: prep/work/rest setters persist through `updateWorkoutSetup`; work below 1 s is coerced; prep and rest may be 0. `DurationPickerLogicTest` from #112 is reused | `DurationRow` (80dp, `phaseColor()` marker, M:SS 42sp, chevron, merged semantics "Work, 3 minutes"), sheet host in `HomeScreen` |
| D | Music segmented button | `HomeLogicTest`: choice ↔ booleans mapping; both on selects nothing. `HomeViewModelTest`: the setter writes both booleans in one edit; both-on data is untouched until a choice; persistence round-trip | `MusicChoice`, `musicChoiceOf`, `updateMusicPauseMode`, music selector |
| E | Bottom bar: total | `HomeLogicTest`: total = prep + rounds × work + (rounds − 1) × rest; 47:10 / 4:00 / 9:50; 1 round has no rest. `HomeViewModelTest`: state total follows stored values | `totalSeconds`, `M:SS total` text |
| F | Bottom bar: strip | `HomeLogicTest`: alternating WORK/REST, no trailing rest, zero rest skipped, capped at 30 rounds | `stripBlocks`, weighted-box strip (hidden from TalkBack) |
| G | Bottom bar: Start | `HomeViewModelTest`: `canStart` false before the first DataStore emission, true after; existing "running workout forwards to Timer" tests keep passing | Start button (76dp, play icon), `ACTION_START` + navigate unchanged |
| H | State management | `HomeViewModelTest`: `uiState` is `combine(workoutConfig, musicSettings)`; initial `loaded = false`; restore on launch from stored values | typed `HomeUiState`; remove text fields, `*Error` flags and their strings |
| I | Previews / a11y | none (visual/device) | Light and dark `@Preview`; 200% font, 360 × 640dp and TalkBack checked on device |

## Open decision (flagged for confirmation in the PR)

**Assumption:** the `Pause music` selector lives on the Home screen (issue default if unanswered). If the maintainer prefers a lighter Home, remove only the music selector UI (step D) and keep music in Settings; the mapping logic, repository function and tests are independent. The PR description asks for confirmation.
