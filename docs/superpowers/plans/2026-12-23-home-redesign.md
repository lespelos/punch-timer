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
- [ ] **6. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine.
- [ ] **7. Device verification (user, PR debug build)** — see PR checklist.
