# SettingsRepository — design spec

**Sub-issue:** [#40](https://github.com/lespelos/punch-timer/issues/40) (Phase 3.1 of epic [#3](https://github.com/lespelos/punch-timer/issues/3))
**Date:** 2026-07-31
**Depends on:** none (first sub-issue of Phase 3, ordered before #41–#44 per the 2026-07-30 decision log entry)

## Goal

Persist workout configuration and music/sound preferences across app restarts via a DataStore-backed `SettingsRepository`, replacing the in-memory defaults currently hardcoded in `WorkoutService`/`MainActivity`'s debug screen. No consumer wiring in this issue — `WorkoutService`/`MainActivity` keep reading their current hardcoded/intent-extra values; `SettingsRepository` ships standalone with its own tests, to be wired in by #42 (Home/config screen) and later issues.

## Package layout

```
core/data/
├── MusicSettings.kt            — new: data class, no Android deps
├── SettingsRepository.kt       — new: DataStore-backed repository
└── WorkoutStateRepository.kt   — existing, untouched

di/
└── SettingsDataStoreModule.kt  — new: provides the two qualified DataStore<Preferences> instances
```

**New dependency:** `androidx.datastore:datastore-preferences` (latest stable compatible with the pinned toolchain — exact version pinned during implementation) added to `gradle/libs.versions.toml` and `app/build.gradle.kts`.

`WorkoutConfig` is the **existing** `core.timer.WorkoutConfig` (`core/timer/WorkoutConfig.kt`) — no new type is introduced for it. Its `init {}` validation (rounds ≥ 1, durations ≥ 0/> 0, warning offset ≥ 0) applies automatically whenever a `Flow<WorkoutConfig>` emits a value reconstructed from preferences.

## Data model

```kotlin
// core/data/MusicSettings.kt
data class MusicSettings(
    val pauseDuringRest: Boolean = true,
    val pauseDuringWork: Boolean = false,
    val duckingEnabled: Boolean = true,
    val cueSoundsEnabled: Boolean = true,
)
```

Three independent pause/duck toggles plus a cue-sounds toggle, rather than the single 4-value mode (`pause-on-rest` / `pause-on-work` / `duck-only` / `off`) named in the issue text — a deliberate scope change made during this design, see the decision-log entry below. `pauseDuringRest` and `pauseDuringWork` are independent booleans, not mutually exclusive: a user could in principle enable both (pause during every phase) or neither (never pause). `SettingsRepository` does not prevent or normalize unusual combinations — it persists whatever is set; a settings-screen UI (later issue) chooses how to present the controls.

## Public API

```kotlin
@Singleton
class SettingsRepository
    @Inject
    constructor(
        @WorkoutConfigStore private val workoutConfigStore: DataStore<Preferences>,
        @MusicSettingsStore private val musicSettingsStore: DataStore<Preferences>,
    ) {
        val workoutConfig: Flow<WorkoutConfig>
        val musicSettings: Flow<MusicSettings>

        // WorkoutConfig — one suspend fun per field
        suspend fun updateRounds(rounds: Int)
        suspend fun updatePrepDuration(durationMs: Long)
        suspend fun updateWorkDuration(durationMs: Long)
        suspend fun updateRestDuration(durationMs: Long)
        suspend fun updateWarningOffset(offsetMs: Long)

        // MusicSettings — one suspend fun per field
        suspend fun updatePauseDuringRest(enabled: Boolean)
        suspend fun updatePauseDuringWork(enabled: Boolean)
        suspend fun updateDuckingEnabled(enabled: Boolean)
        suspend fun updateCueSoundsEnabled(enabled: Boolean)
    }
```

Each `updateX` is a one-line `store.edit { it[KEY] = value }`. No validation happens inside `SettingsRepository` itself — `workoutConfig`'s mapping into `WorkoutConfig` relies on that type's own `init {}` block to reject bad state the same way an in-memory construction would (e.g. a corrupted on-disk value surfaces as a thrown exception on the next collection, not a silently-accepted invalid config).

## Storage layout

Two separate DataStore files, each with its own qualifier annotation and Hilt binding in `di/SettingsDataStoreModule.kt` (following the existing `SoundPoolModule`/`ClockModule` pattern of one small `@Module` per bound type):

- `workout_config.preferences_pb` ← `@WorkoutConfigStore` — backs `workoutConfig`
- `music_settings.preferences_pb` ← `@MusicSettingsStore` — backs `musicSettings`

Chosen over a single shared file to keep the two settings groups fully isolated: a schema issue in one file can't affect the other, at the cost of one extra DI binding and file. Both are provided via `PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile(name) })`, `@Singleton`-scoped like every other cross-cutting dependency in `di/`.

## Defaults (first launch / empty file)

| Field | Default | Rationale |
|---|---|---|
| `rounds` | 1 | Matches `WorkoutService`'s current hardcoded `DEFAULT_ROUNDS` |
| `prepDurationMs` | 10_000 | Matches `WorkoutService`'s current hardcoded `DEFAULT_PREP_SECONDS` |
| `workDurationMs` | 180_000 | Matches `WorkoutService`'s current hardcoded `DEFAULT_WORK_SECONDS` |
| `restDurationMs` | 60_000 | Matches `WorkoutService`'s current hardcoded `DEFAULT_REST_SECONDS` |
| `warningOffsetMs` | 10_000 | Matches `WorkoutConfig.DEFAULT_WARNING_OFFSET_MS` |
| `pauseDuringRest` | `true` | Primary USP scenario from the master plan: music pauses during rest, resumes on work |
| `pauseDuringWork` | `false` | The "inverse" preference is opt-in, not default |
| `duckingEnabled` | `true` | Ducking during cues is core to the USP |
| `cueSoundsEnabled` | `true` | Cues are on today (`CueSoundPlayer` always plays); this setting is new but shouldn't silently change existing behavior |

## Testing

Plain JVM unit tests, no Robolectric — `DataStore<Preferences>`'s core read/write path has no Android dependency; only the `Context.dataStore` convenience delegate (unused here) does. Each test builds a `DataStore<Preferences>` directly via `PreferenceDataStoreFactory.create(produceFile = { tempFile })` against a JUnit `TemporaryFolder` rule.

`SettingsRepositoryTest`:
- **Default values:** a fresh, empty-file repository's first emitted `workoutConfig`/`musicSettings` match the table above.
- **Persistence round-trip:** call an `updateX` on one `SettingsRepository` instance, then construct a *second* `DataStore`/`SettingsRepository` pointed at the same file and confirm it reads back the updated value — this exercises real (de)serialization, not just an in-memory cache. Covered per settings group (a representative field or two from `WorkoutConfig`, one or two from `MusicSettings`) plus one test that round-trips every field of both groups together — not a 1:1 test per field, which would be repetitive without added confidence.
- **Independent toggles:** `pauseDuringRest` and `pauseDuringWork` can be set to any combination (including both `true` or both `false`) and round-trip independently — confirms the repository doesn't normalize or couple them.

## Out of scope (deferred to later sub-issues / phases)

- Wiring `WorkoutService`/`MainActivity` to read from `SettingsRepository` instead of hardcoded defaults/intent extras — #42 (Home/config screen) and later.
- Enforcing `MusicSettings` (actually pausing/ducking/muting cues based on these values) — #41 (`MusicController`) and #44 (music & sound settings screen).
- Any settings UI — #42, #44.
- Validating unusual `MusicSettings` combinations (e.g. both pause toggles on) at the repository layer — left to whatever UI/UX the settings screen (#44) presents; not this issue's concern.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> Issue #40 originally described music behavior as one 4-value mode (`pause-on-rest` / `pause-on-work` / `duck-only` / `off`). During design, changed to three independent booleans (`pauseDuringRest`, `pauseDuringWork`, `duckingEnabled`) plus `cueSoundsEnabled`, rather than a mutually-exclusive enum — simpler to back with independent toggle switches in the music & sound settings screen (#44) than a single-choice control, at the cost of allowing combinations (e.g. both pause toggles on) the original mode list didn't represent. `SettingsRepository` persists whatever combination is set without normalizing it.
