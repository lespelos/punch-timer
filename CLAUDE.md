# PunchTimer

Android boxing/HIIT interval timer whose USP is controlling the user's music player (auto pause/resume between phases, ducking during audio cues). Kotlin · Jetpack Compose · Hilt.

## Start here — every session

1. Read [`docs/MASTER_PLAN.md`](docs/MASTER_PLAN.md). It is the single source of truth: roadmap phases with status, architecture, risk register, decision log.
2. Identify the current phase and open its epic issue (`gh issue view <n>`). Phases 1–10 map to issues #1–#10; inserted phases have their own epic issue (e.g. Phase 3R → #51).
3. Work within the current phase's scope. New ideas → plan's ideas backlog, not the current phase.

## Master-plan update protocol (mandatory)

Update `docs/MASTER_PLAN.md` **in the same PR/commit** as the work:

- Phase started/finished → update status markers and the "Current phase" line; close the epic issue when its exit criteria are checked.
- Any scope/architecture/ordering decision (incl. spike outcomes) → dated entry in the decision log.
- New ideas → ideas backlog section. New risks → risk register.
- Break epics into task checklists **inside their GitHub issue**, not into new issues.

## Conventions

- English everywhere: code, comments, docs, commits, issues.
- Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`, …).
- Architecture rules (details in the plan): `TimerEngine` stays pure Kotlin (no Android imports); timing math uses `elapsedRealtime` deltas, never tick counting; music players are only touched through the `MusicController` interface; UI observes `WorkoutStateRepository` StateFlows.
- TDD for engine/logic code. CI must pass before merge.
- Don't commit the specs and plan on main without approval. They should be on their branch, the same as the one that will be used for implementation (and pushed via pull request).

## Build & test

- `./gradlew assembleDebug` — debug APK (`app/build/outputs/apk/debug/`)
- `./gradlew testDebugUnitTest` — JVM unit tests
- `./gradlew ktlintCheck detekt` — static analysis; `./gradlew ktlintFormat` auto-fixes style
- Needs `local.properties` with `sdk.dir` (on this machine: `/opt/android-sdk`). Never commit it.
- This machine has 4 GB RAM — do not raise Gradle heap settings in `gradle.properties`; give first builds a 600000 ms timeout.
