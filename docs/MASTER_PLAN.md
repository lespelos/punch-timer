# PunchTimer — Master Plan

> **Single source of truth** for product scope, architecture, roadmap, risks, and decisions.
> Maintenance rules: see [Update protocol](#9-update-protocol). Original product brief: [`brief.md`](../brief.md) (in French); where they differ, this plan supersedes it.

**Current phase: Phase 3R — Internal distribution** _(Phase 3 epic #3 paused with #44 remaining; resumes after Phase 3R)_
_Last updated: 2026-08-04_

---

## 1. Vision & USP

An Android interval timer (boxing / HIIT / Tabata) built for athletes who train with music.

**The differentiator:** PunchTimer intelligently controls the phone's music player (Spotify, Deezer, YouTube Music, …):

- **Auto pause/resume** — music pauses during rest and resumes on work phases (or the inverse, per user preference).
- **Ducking** — music volume politely lowers during audio cues (T-10s warning, gong, transition bips) via `AudioFocusRequest`.
- Later: deep player integrations (Deezer, then Spotify) — pick playlists in-app, different music for work vs rest, skip track at round change.

**Business model:** freemium — free with ads (banner + end-of-workout interstitial), one-time Premium unlock (~€2.99) removes them.

## 2. Product scope — screen inventory

| Screen | Phase | Purpose |
|---|---|---|
| Home / workout setup | 3 (MVP) | Rounds, work/rest durations, prep countdown; start button |
| Timer (active workout) | 3 (MVP) | Big countdown, round X/Y, phase colors (work=red, rest=green, prep=amber), pause/skip/stop, music-status indicator |
| Music & sound settings | 3 (MVP) | Music behavior (pause-on-rest / pause-on-work / duck-only / off), cue sounds, warning offset |
| Workout complete / summary | 3 basic, 7–8 full | Session stats; later hosts interstitial ad + In-App Review trigger |
| Onboarding (first run) | 4 | Explain music USP, request notification permission |
| Settings (app-wide) | 4 | Theme, language, keep-screen-on, haptics, TTS announcements |
| Presets library | 5 | Built-in templates (Boxing, Tabata, HIIT) + user presets |
| Preset editor | 5 | Create/edit presets; stretch: per-round durations |
| History / stats | 5 | Workout log, totals, streaks |
| Premium / paywall | 7 | One-time purchase, restore |
| About / licenses / privacy | 8 | Play Store requirements |

## 3. Architecture

Kotlin · Jetpack Compose (Material 3) · Hilt · DataStore (MVP) → Room (Phase 5) · minSdk 26 / targetSdk latest · version catalog · Detekt + ktlint.

Single Gradle module to start, package-per-feature (extract modules later only if needed):

```
app/
├── core/
│   ├── timer/        TimerEngine: pure-Kotlin coroutine state machine
│   │                 (Prep → Work → Rest → … → Done) — zero Android deps, fully unit-tested
│   ├── audio/        CueSoundPlayer (SoundPool, res/raw gong/bips)
│   │                 MusicController interface + MediaKeyMusicController impl
│   └── data/         SettingsRepository (DataStore): workout config + music behavior
├── service/          WorkoutService: Foreground Service (mediaPlayback type), START_STICKY,
│                     owns TimerEngine, live notification, writes WorkoutStateRepository
├── ui/               Compose screens + MVVM ViewModels observing StateFlows
└── di/               Hilt modules
```

**Key decisions:**

- **`TimerEngine` is pure Kotlin.** All timing logic (transitions, warning triggers, round counting, pause/resume/skip) is JVM-unit-testable; the service is a thin host.
- **Doze-proof timing:** remaining time computed from `elapsedRealtime` deltas, never tick counting.
- **`MusicController` is an interface from day 1** — `onPhaseChange(phase)`, `duck()`, `unduck()`. MVP ships `MediaKeyMusicController` (`AudioManager.dispatchMediaKeyEvent`); known fallback if key events prove unreliable: `MediaSessionManager` + notification-listener permission (decided by Phase 1 spike). Deezer/Spotify controllers implement the same contract later.
- **Single source of truth:** `WorkoutStateRepository` singleton with `StateFlow<WorkoutState>`; service writes, UI + notification render. Process-death safe.
- **Notification:** persistent, lock-screen visible, `PendingIntent` with `FLAG_SINGLE_TOP` to reopen the app.

## 4. Roadmap

Status legend: ⬜ not started · 🟡 in progress · ✅ done. One epic issue per phase; task breakdown happens inside the issue when the phase starts.

### Phase 0 — Scaffolding & CI ✅ _(tracked in this plan, no issue)_
Android project (Kotlin, Compose, Hilt, version catalog), Detekt + ktlint, GitHub Actions (build + unit tests + lint on PR, debug APK artifact), README with build instructions.
**Exit:** CI green on a hello-world Compose app.

### Phase 1 — Music-control spike ✅ — [#1](https://github.com/lespelos/punch-timer/issues/1)
Throwaway prototype sending play/pause/duck to real players (Spotify, Deezer, YouTube Music) on a physical device. Tests media key events vs `MediaSessionManager` fallback, ducking, locked-screen behavior.
**Exit:** per-player compatibility table + mechanism decision recorded in the decision log.

### Phase 2 — Timer engine & foreground service ✅ — [#2](https://github.com/lespelos/punch-timer/issues/2)
`TimerEngine` with exhaustive unit tests, `WorkoutService` + live notification with actions, `SoundPool` cues, `WorkoutStateRepository`. Decomposed into sub-issues (see decision log, 2026-07-18): [#13](https://github.com/lespelos/punch-timer/issues/13) TimerEngine · [#14](https://github.com/lespelos/punch-timer/issues/14) WorkoutStateRepository + CueSoundPlayer · [#15](https://github.com/lespelos/punch-timer/issues/15) WorkoutService + notification · [#16](https://github.com/lespelos/punch-timer/issues/16) device verification.
**Exit:** accurate full workout with screen locked; engine test suite green in CI.

### Phase 3 — MVP UI & integration → **v0.1** 🎯 ⬜ — [#3](https://github.com/lespelos/punch-timer/issues/3)
Home/config (DataStore), Timer screen, music & sound settings, basic completion screen; `MusicController` wired to phase changes. Decomposed into 5 sub-issues (see decision log, 2026-07-30): [#40](https://github.com/lespelos/punch-timer/issues/40) SettingsRepository (DataStore) · [#41](https://github.com/lespelos/punch-timer/issues/41) MusicController + MediaKeyMusicController · [#42](https://github.com/lespelos/punch-timer/issues/42) Home/config screen · [#43](https://github.com/lespelos/punch-timer/issues/43) Timer screen · [#44](https://github.com/lespelos/punch-timer/issues/44) Music & sound settings + completion screen.
**Exit:** sideloaded APK used for a real training session; music pauses/resumes/ducks per settings.

### Phase 3R — Internal distribution ⬜ — [#51](https://github.com/lespelos/punch-timer/issues/51)
Signing config (Play App Signing upload key), Play Console app entry, Gradle Play Publisher plugin, CI release pipeline (`release.yml`, tag push → signed AAB → Play internal testing track). No store listing, privacy policy, ASO, or monetization — those stay in Phase 8.
**Exit:** build installable on a device via Play Store internal testing; release reproducible from a git tag via CI.

### Phase 4 — Robustness & polish → **v0.2** ⬜ — [#4](https://github.com/lespelos/punch-timer/issues/4)
Audio-focus loss (calls), Android 13+ notification permission flow, process-death restore, keep-screen-on, haptics, optional TTS announcements, onboarding, app-wide settings, instrumented service-lifecycle tests.
**Exit:** workout survives lock/call/swipe-away/low-memory kill; clean fresh-install flow.

### Phase 5 — Presets & history → **v0.3** ⬜ — [#5](https://github.com/lespelos/punch-timer/issues/5)
Room; presets library + editor with built-in templates (Boxing 3/1×12, Tabata 20/10×8, HIIT 40/20×10); history & stats screen.
**Exit:** workout from any preset in ≤2 taps; history records sessions.

### Phase 6 — Monitoring (Datadog) ⬜ — [#6](https://github.com/lespelos/punch-timer/issues/6)
Datadog Android SDK: RUM (screens + custom actions `workout_started` / `workout_completed` / `music_control_failed`), crash reporting, service logs; dashboard + crash-free-rate monitor; debug/release env split; no PII.
**Exit:** release-build crashes and sessions visible in Datadog; dashboard + monitor live.

### Phase 7 — Monetization ⬜ — [#7](https://github.com/lespelos/punch-timer/issues/7)
AdMob (banner on home; interstitial only on completion screen), Play Billing one-time Premium unlock with `acknowledgePurchase` + restore, paywall screen, GDPR/UMP consent, premium state as global StateFlow gating ad composables.
**Exit:** test purchase removes ads instantly and survives reinstall; no ad ever interrupts a workout.

### Phase 8 — Play Store launch → **v1.0** 🚀 ⬜ — [#8](https://github.com/lespelos/punch-timer/issues/8)
Extends Phase 3R's (#51) signing + release pipeline to closed/production tracks and staged rollout; privacy policy + data-safety form (Datadog/AdMob disclosures), ASO listing (FR + EN, then top-10 languages; screenshot #2 shows music control), In-App Review API (after 3rd/15th/50th completed workout).
**Exit:** live on production track; release reproducible from a git tag.

### Phase 9 — Deezer integration ⬜ — [#9](https://github.com/lespelos/punch-timer/issues/9)
**Feasibility gate first** (SDK deprecated, API access tightened — see risk register). If viable: OAuth, in-app playlist selection, per-phase playlists, track skip; `DeezerMusicController`. If closed: record decision, swap with Phase 10.

### Phase 10 — Spotify integration ⬜ — [#10](https://github.com/lespelos/punch-timer/issues/10)
App Remote SDK: OAuth, in-app playlist selection, per-phase work/rest playlists, skip on round change; `SpotifyMusicController`; graceful degradation for non-Premium Spotify users.

## 5. Ideas backlog (unscheduled)

- Combo caller: audio callouts of punch combinations during work phases
- Wear OS companion (glanceable timer + haptic cues on the wrist)
- Home-screen widget (quick-start last preset)
- Health Connect: record workouts as exercise sessions
- Bluetooth heart-rate monitor support (zones on the timer screen)
- TV cast / big-screen gym mode
- Tablet / landscape layout
- Interval voice coaching packs (sold as IAP?)
- Shareable workout summary image (social)
- Configurable trailing rest after the final round (TimerEngine currently always omits it — see Phase 2 decision log, 2026-07-18)
- Bump `compileSdk` to 37 (needs SDK platform 37 installed) to unblock `core-ktx` 1.19.0 and `lifecycle-runtime-ktx` 2.11.0, both currently capped at 1.18.0/2.10.0 by their `minCompileSdk=37` AAR metadata; see 2026-07-25 decision log entry.
- detekt 1.23.8 uses a deprecated Gradle API (ReportingExtension.file, called from within the detekt plugin itself, not this project's scripts) that is incompatible with Gradle 10 -- must upgrade detekt before any future Gradle 10 migration.
- Replace `WorkoutWakeLock`'s continuous poll-tick model with `AlarmManager.setExactAndAllowWhileIdle` scheduled to the next phase boundary, so the CPU only wakes at meaningful events instead of every tick while screen-off — more battery-efficient than holding a wake lock for the whole screen-off span, but needs an alarm-driven mode alongside the current polling mode (still needed for live UI while foregrounded); see 2026-07-27 decision log entry.
- Coarsen `TimerEngine`'s tick interval while backgrounded/screen-off (no live UI to update at 200ms granularity) to reduce wake-lock-held CPU wakeups; deferred alongside the item above rather than risking the heavily-unit-tested tick loop for a fix already covered by the wake lock itself — see 2026-07-27 decision log entry.
- Self-correct `TimerEngine` phase transitions against an absolute ideal schedule (workout-start-time + cumulative nominal durations) instead of re-anchoring `phaseAnchorMs` to actual `elapsedRealtime()` at each transition, so per-transition scheduling jitter stops being additive across a workout (~1s measured over a 47min/~24-transition session post-wake-lock — see 2026-07-28 decision log entry). Deferred for the same reason as the two items above: touches the same heavily-unit-tested tick mechanics for a gain already below what's perceptible during a workout.
- Instrumented Compose UI test infra (`androidTest` + `createComposeRule`), deferred from #42: no CI emulator step exists and this dev machine's 4GB RAM isn't a comfortable emulator host alongside Gradle/Kotlin daemons — revisit if/when either constraint changes.

## 6. Risk register

| Risk | Impact | Mitigation |
|---|---|---|
| Media key events ignored by some players / OEMs (esp. when player was killed) | USP broken | Phase 1 spike (2026-07-18, Pixel 10 Pro/Android 17) confirmed both media-key dispatch and `MediaSessionManager` reliable for Spotify/Deezer in foreground/backgrounded/killed states — see `docs/phase1-music-spike-results.md`. Screen-locked/Doze and other OEMs/devices not yet verified — residual risk; `MediaSessionManager` fallback confirmed viable if issues surface later |
| YouTube Music (free tier) stops playback entirely when backgrounded, independent of our control mechanism | USP diminished for YouTube Music free-tier users | Discovered in the Phase 1 spike (`docs/phase1-music-spike-results.md`); not fixable from our side. Document the limitation; full verification needs a YouTube Premium test account; consider deprioritizing YouTube Music or messaging the limitation clearly in-app |
| Deezer API/SDK effectively closed to new apps | Phase 9 dead | Time-boxed feasibility gate before any build work; swap order with Spotify |
| Doze / OEM battery killers (Xiaomi, Samsung) throttle the service | Timer drifts or dies mid-round | Foreground service + `elapsedRealtime` math + `WorkoutWakeLock` partial wake lock while screen off (2026-07-27, see decision log); test on aggressive OEMs; dontkillmyapp guidance in onboarding if needed |
| Spotify App Remote requires Spotify Premium for on-demand playback | Phase 10 degraded for free users | Graceful fallback to control-only mode + clear messaging |
| Google Play new-account testing requirements (12 testers / 14 days) delay launch | v1.0 slips | Check account status early in Phase 8; recruit testers ahead of time |
| AdMob policy: ads near "accidental click" surfaces / interstitial timing | Account warnings | Interstitial only on completion screen; banner only on home |
| Billing edge cases (`acknowledgePurchase` missed → auto-refund) | Lost revenue | Acknowledge in purchase flow + reconciliation on app start |
| `WorkoutService` declares `foregroundServiceType="mediaPlayback"` but plays only short `SoundPool` cues, not a `MediaSession`-backed media stream | Possible Play Store policy mismatch for the FGS type at launch | Flagged in #15's final whole-branch review (2026-07-19); deferred to Phase 8 store-readiness review (2026-07-28, see decision log) |
| Exact Play Console "App content" checklist gating internal-testing rollout is unconfirmed (may require more than expected, e.g. a privacy policy URL even for internal-only) | Could block Phase 3R's exit criteria until resolved | Discover during implementation by following Play Console's own guided checklist; record the actual requirements found as a decision-log entry so Phase 8 doesn't rediscover them |
| `versionCode` derived from `git rev-list --count HEAD` breaks non-monotonically if `main`'s history is ever rewritten (rebase/squash-merge changing commit count) | Release upload rejected by Play (non-increasing versionCode) | Accepted for now given this repo's linear-history convention; revisit if that convention ever changes |

## 7. Decision log

| Date | Decision |
|---|---|
| 2026-07-16 | MVP (v0.1) = timer + music control, sideloaded, no ads/billing. Store-ready features deferred to later phases. |
| 2026-07-16 | English everywhere (docs, code, issues); Play Store listing localized separately. |
| 2026-07-16 | v0.1 = single configurable workout persisted with DataStore; named presets deferred to Phase 5 (Room). |
| 2026-07-16 | Monitoring stack = Datadog RUM + Logs (not Firebase). |
| 2026-07-16 | Music-control risk addressed by a throwaway spike (Phase 1) before building the timer. |
| 2026-07-16 | Music selection: MVP is control-only and player-agnostic; deep integrations later — Deezer first (feasibility-gated), then Spotify. `MusicController` abstraction from day 1. |
| 2026-07-16 | Issue tracking = one epic issue per phase (#1–#10); task breakdown inside the issue when the phase starts. Phase 0 tracked in this plan only. |
| 2026-07-17 | Application ID = `io.github.lespelos.punchtimer` (GitHub-based reverse domain; no owned domain needed). |
| 2026-07-17 | Toolchain pinned: Kotlin 2.0.21, AGP 8.7.3, Gradle 8.10.2, Compose BOM 2024.12.01, Hilt 2.52 (KSP), JUnit 4, Detekt + ktlint. Versions managed in `gradle/libs.versions.toml`. |
| 2026-07-18 | Phase 1 spike result: MVP ships `MediaKeyMusicController` using media-key dispatch (`AudioManager.dispatchMediaKeyEvent`) as originally planned — confirmed reliable for Spotify and Deezer in foreground/backgrounded/killed states on a Pixel 10 Pro (Android 17). `MediaSessionManager` + notification-listener permission is a confirmed-viable fallback (equally reliable in this round, plus generalizes to any active media session, not just music players) if a future device/player proves media-key dispatch unreliable. Full results: `docs/phase1-music-spike-results.md`. |
| 2026-07-18 | Phase 1 spike found YouTube Music (free tier) pauses playback whenever the app is backgrounded, regardless of our control mechanism — a player-side limitation, not a mechanism failure. Full testing needs a YouTube Premium account. Tracked in the risk register; not blocking Phase 2. |
| 2026-07-18 | Phase 1 spike did not cover screen-locked or post-Doze conditions (only foreground/backgrounded/killed were tested). Accepted as a residual, tracked risk rather than re-blocking the phase — re-verify opportunistically once the real `WorkoutService` exists in Phase 2/3, where locked-screen behavior matters most anyway. |
| 2026-07-18 | Phase 2 epic decomposed into 4 sub-issues (TimerEngine #13, WorkoutStateRepository+CueSoundPlayer #14, WorkoutService+notification #15, device verification #16) — too many independent subsystems with TDD-heavy scope for a single implementation session. Each gets its own design spec + plan + PR; epic #2 stays open until all four and its exit criteria are done. |
| 2026-07-18 | TimerEngine design (#13, `docs/superpowers/specs/2026-07-18-timer-engine-design.md`): two separate flows — continuous `StateFlow<WorkoutState>` for live countdown, one-shot `SharedFlow<TimerEvent>` for warning/phase-change/finish triggers. No trailing Rest after the final round (any 0-duration phase, incl. Prep/Rest, is skipped entirely) — trailing-rest configurability deferred to the ideas backlog. Warning re-fires on resume if its threshold was crossed while paused. `skip()` reuses the natural phase-end transition path. |
| 2026-07-18 | Renovate configured (`docs/superpowers/specs/2026-07-18-renovate-configure-design.md`): conservative throttling (2 concurrent PRs, 1/hour); minor/patch updates automerge once CI is green, major bumps always stay manual. `platformAutomerge: false` — Renovate polls CI itself rather than using GitHub-native auto-merge, since this private repo's free plan has no branch protection / required status checks. CI artifact retention shortened to 3 days on PR runs (30 on `main` pushes) so PR volume doesn't burn Actions storage quota. |
| 2026-07-19 | `WorkoutStateRepository` + `CueSoundPlayer` design (#14, `docs/superpowers/specs/2026-07-19-workout-state-repository-cue-player-design.md`): repository owns/creates `TimerEngine` internally (consumers, incl. the future `WorkoutService`, never hold an engine reference) and relays its `state`/`events` into its own flows. Both classes are Hilt `@Singleton`s in a new `@ApplicationScope` `CoroutineScope` (`SupervisorJob` + `Dispatchers.Default`), independent of the service lifecycle — this is the literal scope of "process-death-safe" for this sub-issue: survives the foreground service being killed/recreated while the process is alive, not a full process-kill restore (that stays Phase 4's "process-death restore" item, unchanged). `CueSoundPlayer` self-starts (collects `repository.events` from an `init` block, no explicit wiring needed from #15) and handles the `SoundPool` load race via a single suspend-until-ready gate (`CompletableDeferred`) rather than a queue. |
| 2026-07-19 | Renovate PR #22 (`com.google.devtools.ksp` → `2.3.10`) closed unmerged: KSP moved to a standalone versioning scheme (dropping the `<kotlin>-<ksp>` compound format) as part of migrating off AGP's legacy Variant API, and this release calls `AndroidComponentsExtension.addKspConfigurations()`, only available from AGP 9.0+. We deliberately pin AGP 8.7.3 and a toolchain upgrade is out of scope mid-Phase-2. Added a Renovate `packageRule` restricting `ksp` updates to the compound-version format so this class of incompatible bump won't be proposed again until we upgrade AGP on purpose (tracked as an idea in the backlog). |
| 2026-07-19 | WorkoutService design (#15, `docs/superpowers/specs/2026-07-19-workout-service-design.md`): scope narrowed to exclude process-death state restore, which is explicitly Phase 4's deliverable — #15 ships `START_STICKY` only (OS-restarted service comes up idle after a process kill, no crash). `WorkoutService` is the sole caller of `WorkoutStateRepository` control methods (UI and notification actions both go through it via `Intent`s). Notification is a plain custom `NotificationCompat` layout (no `MediaSession`/`MediaStyle`), updated at most once per second via a pure `WorkoutState → NotificationContent` mapping whose equality check doubles as the throttle. Also fixes the `TimerEngine` concurrency risk flagged in #14's risk register entry: `pause`/`resume`/`skip`/`stop` become `suspend` functions serialized against the tick loop via a `Mutex` (not the register's literal `limitedParallelism(1)` suggestion — a hardcoded real dispatcher would break `TimerEngineTest`/`WorkoutStateRepositoryTest`'s virtual-time determinism; `Mutex` is dispatcher-agnostic and needs no test changes beyond `suspend` call sites). |
| 2026-07-19 | WorkoutService implementation (#15) landed: `WorkoutService` foreground service + throttled notification, `TimerEngine`/`WorkoutStateRepository` Mutex fix, debug `MainActivity` screen — 6 commits, built task-by-task with per-task review plus a final whole-branch review, all approved with no Critical/Important code-blocking findings. The `TimerEngine` concurrency risk (risk register, added during #14) is resolved and removed from the register. Final review surfaced two residual risks, added to the register: async `startForeground()` timing (not yet device-verified) and the `mediaPlayback` foreground-service-type fit for cue-only audio — both deferred to #16. |
| 2026-07-25 | Toolchain upgraded: AGP 9.3.1, Gradle 9.6.1, Kotlin 2.4.10, KSP 2.3.10 (standalone versioning), Hilt 2.60.1, ktlint plugin 14.2.0, Compose BOM 2026.06.01, `compileSdk` 36 — reversing the 2026-07-19 deferral ("out of scope mid-Phase-2"). Done now by explicit request rather than staying pinned to increasingly old versions; clears the entire Renovate dependency-dashboard backlog (issue #20) in one coordinated bump instead of piecemeal, since almost every pending update (`activity-compose`, `core-ktx`, KSP) required `compileSdk >= 36` or a matching Kotlin/KSP pair. `targetSdk` intentionally stays 35 (Phase 8 store-readiness scope, not touched here); `minSdk` unchanged at 26. Also bumped `activity-compose` to 1.13.0 and `kotlinx-coroutines` to 1.11.0 as part of the same coordinated pass; the ktlint plugin 14 upgrade reformatted 7 existing source files to its updated default style. |
| 2026-07-25 | Spike outcome mid-upgrade: AGP 9 and the Hilt Gradle plugin are mutually coupled, not just AGP/Gradle/compileSdk — Hilt's plugin only gained (buggy) AGP 9 support at 2.59, cleaned up at 2.60.1 (google/dagger#4944, #4979, #5083, #5098, #5099); Hilt 2.52 cannot register its per-variant transform under AGP 9 regardless of `gradle.properties` flags. Plan's original task split (AGP in one task, Hilt four tasks later) was reordered mid-execution to bump AGP+Kotlin+KSP+Hilt together as one atomic task. |
| 2026-07-25 | `core-ktx` and `lifecycle-runtime-ktx` landed one minor version below this upgrade's original target (1.18.0/2.10.0 instead of 1.19.0/2.11.0): the exact target versions' AAR metadata requires `compileSdk >= 37`, one level above this upgrade's approved ceiling of 36. User explicitly chose to stay at `compileSdk` 36 rather than push to 37, given the toolchain-compat risk already hit twice this branch (AGP/Gradle coupling, AGP/Hilt coupling). Reaching `core-ktx` 1.19.0 / `lifecycle-runtime-ktx` 2.11.0 is deferred to a future compileSdk-37 bump (see ideas backlog). |
| 2026-07-25 | Explicit `org.jetbrains.kotlin.android` (KGP) plugin application dropped from both `app/build.gradle.kts` and root `build.gradle.kts` in favor of AGP 9's built-in Kotlin support — AGP's own diagnostic reported the plugin is no longer required since AGP 9.0. The `kotlin { compilerOptions { jvmTarget } }` block continues to work unchanged, now resolving against AGP's own `kotlin` extension rather than the standalone KGP one; effective Kotlin is still genuinely 2.4.10 (bytecode major version 61 confirmed). The fallback opt-out flags (`android.builtInKotlin=false` / `android.newDsl=false`) were not needed. The `core-ktx`/`lifecycle-runtime-ktx` Renovate version caps added alongside this entry (`.github/renovate.json`), plus the `hilt-navigation-compose`/`lifecycle-viewmodel-compose` caps added later for the same `minCompileSdk=37` reason (#42), all exist only until the compileSdk-37 bump above lands — remove all four together at that time. |
| 2026-07-26 | #16 device verification found the workout notification never appears and `adb shell pm grant ... POST_NOTIFICATIONS` fails, because the manifest never declared the permission — with `targetSdk` 35 (Android 13+), an undeclared runtime permission can't be granted at all, not even manually, so the Settings toggle is grayed out too. Added `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` to `AndroidManifest.xml` to make the permission grantable for testing. This is declaration only — no runtime request prompt/UX; that stays Phase 4 onboarding scope per the roadmap (§2) and the Phase 2 decision log (2026-07-18 risk-register entries). |
| 2026-07-27 | #16 device verification found real timing drift with the screen off (a few seconds up to >60s over a 21–47min session), while screen-on runs stayed accurate. Root cause: `TimerEngine`'s tick loop is driven by `delay()` (a `Handler.postDelayed` under `Dispatchers.Main`), and a foreground service does not keep the CPU awake by itself — without a wake lock, the CPU can sleep once the screen is off, stalling the tick loop (and therefore phase-change audio cues, notification updates, and the terminal `Finished` event) until something else wakes it. The existing `elapsedRealtime`-based math (§3, "Doze-proof timing") prevents drift *accumulating* once a tick runs, but can't compensate for the loop not running at all — that mitigation alone was insufficient, contrary to the original risk-register assumption. Fix: `WorkoutWakeLock` (`service/WorkoutWakeLock.kt`) holds a non-reference-counted `PARTIAL_WAKE_LOCK`, continuously re-acquired (60s safety timeout) only while a workout is `Running` and unpaused AND the screen is off (tracked via an `ACTION_SCREEN_ON`/`OFF` receiver), released otherwise. Two cheaper/more battery-efficient alternatives (`AlarmManager` exact-alarm scheduling instead of continuous ticking; coarsening the tick interval while backgrounded) were discussed and deliberately deferred to the ideas backlog rather than bundled into this fix — the wake lock alone already fixes the correctness bug, and both alternatives add complexity/risk (the alarm approach is a real architecture change; the tick-interval change touches `TimerEngine`'s heavily-unit-tested tick mechanics) for a marginal additional battery gain. Re-verification of #16's screen-locked exit criterion with this fix is pending the user's next device test. |
| 2026-07-28 | #16 re-verification with the `WorkoutWakeLock` fix: a 21:15 workout with the screen off almost the whole time was exact; a 47:10 workout toggling screen on/off and plugging/unplugging measured 47:11 (~1s over ~24 phase transitions, vs. 3s pre-fix on the same 47:10 profile and >60s with the screen off entirely pre-fix). Traced the residual to `TimerEngine.advanceToNextPhase` re-anchoring `phaseAnchorMs` to actual `elapsedRealtime()` at each transition (`TimerEngine.kt`) rather than to an absolute ideal schedule, so the small `Handler`/`Looper` scheduling jitter on each transition's tick check is additive across the workout instead of self-correcting — a narrower gap than, and not a violation of, the "doze-proof timing" principle (§3), which covers within-phase remaining-time math and is unaffected. Given the magnitude (~0.035% error, comparable to the user's own stopwatch-start reaction time) and no impact on the music-control USP (phase-change events used for pause/resume/ducking drift by the same imperceptible amount), accepted as-is rather than treated as a blocker for #16; a self-correcting absolute-schedule anchor was added to the ideas backlog instead of bundled in, deferred for the same reason as the two tick-loop items already there. |
| 2026-07-28 | #16 lock-screen notification check: the workout notification didn't appear on the lock screen at all until the device's own "hide silent notifications on lock screen" setting was adjusted — `IMPORTANCE_LOW` channels (`WorkoutNotification.kt`, chosen deliberately since cues play via `SoundPool`, not the notification) are categorized as "silent" and can be filtered from the lock screen by that OS setting independent of anything the app controls. Once visible there, the pause/stop action buttons still require unlocking to press — expected platform behavior: only `MediaStyle` notifications get direct interaction on a secure lock screen without unlocking, and #15 deliberately used a plain `NotificationCompat` layout instead (2026-07-19 decision log). No code change made; documented as expected behavior rather than a bug. |
| 2026-07-28 | #16's `startForeground()` async-timing risk (added 2026-07-19, "not yet verified on-device") accepted without a dedicated cold-start/under-load stress test and removed from the risk register: real usage starts a workout well after the app/process has already warmed up, not in the same instant as a cold process launch, so the worst-case coroutine-hop latency this risk describes doesn't match how the app is actually used. The `mediaPlayback` foreground-service-type policy-fit risk (added the same day) is left in the register but its mitigation narrowed to "deferred to Phase 8 store-readiness review" — the ambiguous "#16 or Phase 8" option resolved in favor of Phase 8, closer to when the app's real audio behavior is settled and actually matters for store submission. With both resolved, #16's exit criteria and epic #2's are fully satisfied; #16 and epic #2 closed, Phase 2 marked done, current phase moves to Phase 3. |
| 2026-07-30 | Phase 3 epic decomposed into 5 sub-issues ([#40](https://github.com/lespelos/punch-timer/issues/40) SettingsRepository/DataStore, [#41](https://github.com/lespelos/punch-timer/issues/41) MusicController + MediaKeyMusicController, [#42](https://github.com/lespelos/punch-timer/issues/42) Home/config screen, [#43](https://github.com/lespelos/punch-timer/issues/43) Timer screen, [#44](https://github.com/lespelos/punch-timer/issues/44) Music & sound settings + completion screen) — persistence, the production `MusicController` mechanism, and four Compose screens are independent-enough subsystems to exceed a single design/plan/PR cycle, same reasoning as Phase 2's decomposition (2026-07-18). Ordered by dependency: settings persistence first (both the music controller's behavior mode and two of the screens read it), then `MusicController` (the Timer screen's music-status indicator depends on it), then the three screen issues. Each gets its own design spec + plan + PR; epic #3 stays open until all five and its exit criteria are done. |
| 2026-07-31 | `SettingsRepository` design (#40, `docs/superpowers/specs/2026-07-31-settings-repository-design.md`): music behavior modeled as three independent booleans (`pauseDuringRest`, `pauseDuringWork`, `duckingEnabled`) plus `cueSoundsEnabled`, replacing the single 4-value mode (`pause-on-rest` / `pause-on-work` / `duck-only` / `off`) originally named in #40's scope — simpler to back with independent toggle switches in the future music & sound settings screen (#44) than a single-choice control; the repository persists whatever combination is set without normalizing it (e.g. both pause toggles enabled is representable, unlike the original mutually-exclusive mode list). Two separate DataStore files (`workout_config.preferences_pb`, `music_settings.preferences_pb`) rather than one shared file, for schema isolation between the two settings groups. Update API is one suspend function per field (9 total) rather than whole-object updates, matching #40's "suspend update functions for each setting" scope text. This issue ships `SettingsRepository` standalone with its own tests only — wiring `WorkoutService`/`MainActivity` to consume it is deferred to #42 (Home/config screen), per #40's own "no UI dependency" framing. |
| 2026-08-01 | `MusicController` design (#41, `docs/superpowers/specs/2026-08-01-music-controller-design.md`): pause/resume modeled as a per-phase desired-state comparison against an internally tracked `pausedByUs` flag (handles `MusicSettings`' independent `pauseDuringRest`/`pauseDuringWork` booleans, including both-on/both-off, without special-casing). Ducking uses a fixed ~1500ms hold after `duck()` rather than a real cue-completion signal, since `SoundPool` (via `CueSoundPlayer`) has no completion callback — accepted as simple and sufficient for MVP over extending `CueSoundPlayer`'s already-shipped, tested API. `AudioManager` access goes through a new `MediaSessionAdapter` interface (mirrors `SoundPoolAdapter`) so `MediaKeyMusicController` stays JVM-testable with a fake, consistent with the rest of `core/` avoiding Robolectric. Controller resumes music on workout end (`Finished`/`Idle`) if it left playback paused, beyond the issue's literal phase-change scope, to match the "auto pause/resume" USP framing rather than leaving music stuck paused after a workout. |
| 2026-08-01 | #41 final review: pausing the *workout itself* (`WorkoutState.Running(isPaused = true)`) while music is paused by us (e.g. mid-REST with `pauseDuringRest = true`) does not auto-resume music — it stays paused for the whole break, with no event to resume it, until the next phase change or workout end. Treated as a workout-level pause being an extension of whatever phase-level music state was already in effect, not a distinct music state of its own, rather than an oversight — `MediaKeyMusicController` deliberately does not special-case `isPaused`. No one has asked for the reverse (auto-resuming music while the workout itself is paused); revisit if dogfooding (epic #3) surfaces it as confusing. |
| 2026-08-02 | Home/config screen design (#42, `docs/superpowers/specs/2026-08-02-home-config-screen-design.md`): first Compose screen/ViewModel/nav graph in the codebase — adds `navigation-compose`, `hilt-navigation-compose`, `lifecycle-viewmodel-compose`. Nav graph has a single Home destination for this issue only (no placeholder Timer route); debug harness deleted outright rather than kept as a stopgap. `WorkoutService.handleStart()` switched from raw Intent-extra config passing to reading `SettingsRepository.workoutConfig` directly, since the ViewModel now write-throughs every field edit — incidentally fixes `warningOffsetMs` silently never reaching the service. Instrumented Compose UI tests deferred (no CI emulator step, dev machine RAM corrected 2GB→4GB but still not a comfortable emulator host); ViewModel gets JVM unit tests only, mirroring `SettingsRepositoryTest`'s real-DataStore-in-`TemporaryFolder` pattern. Durations entered as raw seconds, not `mm:ss`. |
| 2026-08-02 | `HomeViewModelTest` (#42) initially deadlocked intermittently when pairing a `TestDispatcher`-backed `Dispatchers.Main` (for `viewModelScope`) with a real `Dispatchers.IO`-backed `CoroutineScope` for the `SettingsRepository`'s DataStore, mirroring `SettingsRepositoryTest`'s pattern — fine there since that test has no `Main` indirection, but here `runTest`'s scheduler only observes coroutines dispatched through its own `TestCoroutineScheduler`, so DataStore actor work on a genuinely different real dispatcher was invisible to it and could race. Fix: build the repository's `CoroutineScope` on the *same* shared `TestDispatcher` instance used for `Dispatchers.Main`, so `runTest` observes everything. Future ViewModel tests against `SettingsRepository`/`WorkoutStateRepository` (#43, #44) should follow the same pattern. |
| 2026-08-03 | Timer screen implementation (#43, `docs/superpowers/plans/2026-08-02-timer-screen.md`): `TimerViewModel` controls (pause/resume/skip/stop) call `WorkoutStateRepository` directly rather than going through `WorkoutService` via `Intent`, reversing #15's 2026-07-19 decision that `WorkoutService` is the sole caller of the repository's control methods — the Timer screen's ViewModel injects the repository singleton directly (Start remains `Intent`-based, since only the service reads `SettingsRepository.workoutConfig` and constructs a fresh engine at that point in the flow). `WorkoutService` reacts to `WorkoutState.Idle`/`Finished` reactively (tearing down its own foreground state, and on `Finished` also resetting the repository to `Idle`) rather than relying solely on its own `ACTION_STOP` intent handler — guarded with an `isForeground` check so it doesn't fire on the initial `StateFlow` replay at service creation (a real bug caught in code review before merge) and, separately, guarded in `onStartCommand`'s `ACTION_START` handling against restarting while a workout is already `Running` (also caught in code review, once the nav wiring made a Start-while-`Running` path reachable via back-navigation during the pre-start race, and via relaunching after the app was swiped from Recents mid-workout). Music-status/ducking indicators on the Timer screen are derived client-side from `WorkoutStateRepository.state` + `SettingsRepository.musicSettings` rather than exposing new observable state from `MusicController`, to avoid expanding #41's already-shipped interface. |
| 2026-08-03 | `TimerViewModelTest` (#43) needed the same shared-`TestDispatcher` pattern as #42's `HomeViewModelTest` (2026-08-02 decision log entry above) plus one refinement: cancel the settings repository's job *before* calling `Dispatchers.resetMain()` in `tearDown()`, not after — a ViewModel with a continuous collector (unlike `HomeViewModel`'s one-shot `.first()` read) leaves that collector's cancellation-driven resumption with nowhere to dispatch to if `Main` is already reset, throwing `CompletionHandlerException`. Future continuously-collecting ViewModel tests (#44) should follow this refined ordering. |
| 2026-08-04 | Inserted Phase 3R — Internal distribution between Phase 3 and Phase 4 (design: `docs/superpowers/specs/2026-08-04-internal-distribution-design.md`): pulls forward a minimal slice of Phase 8's scope (signing, Play Console app, CI release pipeline) so real builds can be installed via Play Store internal testing instead of sideloading, without Phase 8's full public-launch scope (store listing, privacy policy, ASO, monetization). Named "3R" rather than "3.5" to avoid colliding with Phase 3's own sub-issue decimal numbering (#40–#44, "Phase 3.1"–"Phase 3.5"). Phase 3 epic #3 stays open (#44 remaining) and resumes after this phase. Phase 8 (#8) reuses this phase's signing/CI infrastructure later. |
| 2026-08-04 | Spike outcome mid-Phase-3R: Task 3's `gradle-play-publisher` plugin pinned to 4.0.0 instead of the plan's originally-specified 3.12.1 — the entire GPP 3.x line (tried 3.12.1 and the latest 3.x, 3.13.0) fails to *apply* (not just resolve) under this repo's AGP 9.3.1: `Extension of type 'BaseAppModuleExtension' does not exist`, a documented upstream incompatibility (Triple-T/gradle-play-publisher#1182) since AGP 9 removed that extension in favor of `ApplicationExtension`. GPP's own 4.0.0 release explicitly adds AGP 9 support and requires it ("stay on GPP 3.x if you don't wish to upgrade"). The `play {}` DSL used (`serviceAccountCredentials`/`track`/`defaultToAppBundles`) applied unchanged under 4.0.0 — no other build changes were needed. |

## 8. Monetization & ASO summary

From the brief (authoritative details there; listed here for roadmap traceability):

- **Free tier:** AdMob banner (home screen, bottom) + interstitial strictly on the completion screen.
- **Premium:** one-time unlock ~€2.99 via Play Billing; hides all ads; status checked at launch, exposed as global StateFlow.
- **ASO:** store name "PunchTimer - Minuteur Boxe & Musique" (per-locale variants), display name "PunchTimer"; short description leads with the music-control USP; screenshot #2 demonstrates music control; listing localized in top 10 languages.
- **Ratings:** In-App Review API on the completion screen after the 3rd, 15th and 50th completed workout — never at startup.
- **Package:** `io.github.lespelos.punchtimer` (finalized in Phase 0 — see decision log).

## 9. Update protocol

This plan must stay current. In the **same PR/commit** as the work itself:

1. **Phase transitions** — update the status marker and the "Current phase" line; close the epic issue when its exit criteria are checked.
2. **Decisions** — any choice that changes scope, architecture, or ordering gets a dated row in the decision log (including spike outcomes and feasibility findings).
3. **New ideas** — go to the ideas backlog, never into the current phase. Promoting a backlog item = new phase or epic issue + decision-log entry.
4. **Risks** — add newly discovered risks; note mitigations that proved out or failed.
5. **Dogfooding feedback** (Phase 3+) — record findings that change the roadmap as decisions or backlog items.
