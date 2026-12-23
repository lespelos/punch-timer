# Duration picker bottom sheet — Implementation Plan

**Goal:** A reusable `DurationPickerSheet` (M3 `ModalBottomSheet`, min/s wheels, quick picks, Cancel/Done), not wired into Home.

**Spec:** `docs/superpowers/specs/2026-12-23-duration-picker-sheet-design.md`

## Global Constraints

- English everywhere; Conventional Commits; TDD for the conversion logic.
- No new dependency (in-house wheel). Strings in `strings.xml`.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass (run on the build machine).
- Update `docs/MASTER_PLAN.md` in the same PR. Do not check exit criteria needing a device.

## Tasks

- [x] **1. Pure logic (TDD)** — `DurationPickerLogicTest` (red) → `DurationPickerLogic.kt` (green): split/join, clamp, wheel values incl. off-step, min check, padding.
- [x] **2. `DurationWheel`** — snapping `LazyColumn`, spacer items, live-centre sizing, tap-to-select, a11y node with increase/decrease actions.
- [x] **3. `DurationPickerSheet` + `DurationPickerContent`** — `ModalBottomSheet`, `rememberSaveable` selection, quick picks (2×2 at large font), Cancel/Done, hide-then-callback.
- [x] **4. Strings + previews** — `duration_picker_*` strings/plurals; light and dark `@Preview`.
- [x] **5. Docs** — spec, this plan, `docs/design/Maquette_PunchTimer.html` copy, `MASTER_PLAN.md`.
- [ ] **6. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine.
- [ ] **7. Device verification** (user, PR debug build; not wired into Home, so it needs a temporary host or waits for #113 — see PR): snap/tap behaviour, off-step 47 s kept, Cancel/back/swipe/outside discard, Done disabled at 0:00 for work, rotation keeps selection, TalkBack, 200% font on a small screen.
