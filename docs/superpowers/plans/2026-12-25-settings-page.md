# One settings page instead of three — Implementation Plan

**Goal:** All settings on one scrollable page, each with a short explanation, nothing needing the keyboard.

**Spec:** `docs/superpowers/specs/2026-12-25-settings-page-design.md`

## Global Constraints

- English everywhere; Conventional Commits; colours only via the theme (`MaterialTheme.colorScheme`, `ComponentColors.kt`).
- No new dependency, no new setting, stored values unchanged (including `pauseDuring*`).
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass on the build machine (JDK 21).
- Update `docs/MASTER_PLAN.md` in the same PR. Do not check exit criteria needing a device.

## Tasks

- [x] **1. Logic tests (RED)** — `SettingsLogicTest`.
- [x] **2. Logic (GREEN)** — `SettingsLogic.kt`.
- [x] **3. ViewModel tests (RED)** — `SettingsViewModelTest`.
- [x] **4. ViewModel (GREEN)** — `SettingsUiState`, `SettingsViewModel`.
- [x] **5. UI** — `SettingsComponents.kt`, `SettingsOptionSheet.kt`, `SettingsScreen.kt`, strings.
- [x] **6. Navigation** — one `SETTINGS_ROUTE`; Home gear opens it.
- [x] **7. Cleanup** — delete hub, music and app screens, ViewModels, UiStates, tests, unused strings.
- [x] **8. Previews** — light and dark page, warning sheet.
- [x] **9. Docs** — spec, this plan, `MASTER_PLAN.md`.
- [x] **10. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine. Passed 2026-12-25: 256 unit tests, 0 failures.
- [ ] **11. Device verification (user, PR debug build)** — see PR checklist.
