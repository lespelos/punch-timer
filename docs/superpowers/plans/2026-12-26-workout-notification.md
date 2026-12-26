# Workout notification redesign + open app on tap — Implementation Plan

**Goal:** Readable notification (time, phase, round, next step, progress) that opens the running workout on tap.

**Spec:** `docs/superpowers/specs/2026-12-26-workout-notification-design.md`

## Global Constraints

- English everywhere; Conventional Commits; strings in `strings.xml`; no `RemoteViews`, no new dependency.
- Reuse `activeConfig`, `phaseDurationMs`, `nextStep` (#114).
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass on the build machine (JDK 21).
- Update `docs/MASTER_PLAN.md` in the same PR. Do not check exit criteria needing a device.

## Tasks

- [x] **1. Tests (RED)** — texts for prep / work / last round / rest / zero rest / paused / unknown config, content fields, accent colours.
- [x] **2. Logic (GREEN)** — `NotificationContent` fields, `toNotificationContent(config)`, `NotificationStrings`, `toText`, `accentColor`.
- [x] **3. Notification** — progress, colour, content intent, public visibility, strings, service passes `activeConfig`.
- [x] **4. Docs** — spec, this plan, `MASTER_PLAN.md`.
- [x] **4b. Live Update scope addition (review)** — tests (segment colour, chip, throttle, dismissal flag) then `ProgressStyle`, promotion, chip, delete intent, `ACTION_NOTIFICATION_DISMISSED`, manifest permission, `chip_paused` string.
- [ ] **5. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine.
- [ ] **6. Device verification (user, PR debug build)** — see PR checklist.
