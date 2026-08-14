# Audio focus loss handling (calls) — design spec

**Sub-issue:** [#56](https://github.com/lespelos/punch-timer/issues/56) (Phase 4.3 of epic [#4](https://github.com/lespelos/punch-timer/issues/4))
**Date:** 2026-08-13
**Depends on:** [#54](https://github.com/lespelos/punch-timer/issues/54) App-wide settings — merged (this issue extends `AppSettings`/`AppSettingsScreen`, both introduced there).

## Goal

Don't leave the workout in a broken state when a phone call interrupts it: optionally auto-pause
the workout timer for the duration of the call, and resume it correctly when the call ends —
without missing rounds or leaving state inconsistent.

## Scope change from the issue text (recorded here, not just the decision log)

The issue as filed frames this around `AudioFocusRequest`/`AUDIOFOCUS_LOSS*` generally, including
the case where another app deliberately takes over playback (not just a call). Design review with
the user established that detecting a call *at any point* during the workout — not only during the
app's existing brief ducking bursts — requires holding Android audio focus continuously while a
workout is running. Any focus-respecting music app (Spotify/Deezer, confirmed reliable in the
Phase 1 spike) would then keep its own volume ducked for the **entire workout**, not just around
cue sounds, since it never gets `AUDIOFOCUS_GAIN` back until we release. That conflicts directly
with the app's core ducking design (#41: brief bursts only, full volume between cues) and was
rejected.

Instead, this issue detects calls via `AudioManager.mode`, which needs no audio focus and no
permission, and is completely decoupled from `MusicController`/ducking. The narrower
"another app takes over playback" scenario (not a call) has no equivalent clean fix and is moved
to the ideas backlog.

## Package layout

```
core/
├── audio/
│   ├── CallStateSource.kt          — new: interface, isInCall: Flow<Boolean>
│   └── AndroidMediaSessionAdapter's focus listener — extend (see below), not a new file
└── data/
    ├── AppSettings.kt              — extend: pauseOnCallEnabled
    ├── SettingsRepository.kt       — extend: updatePauseOnCallEnabled
    └── CallPauseCoordinator.kt     — new: self-starting Hilt singleton, pause/resume decision logic

di/
├── AndroidCallStateSource.kt       — new: AudioManager.mode-backed CallStateSource impl
└── CallStateModule.kt              — new: @Binds CallStateSource

service/
└── WorkoutService.kt               — extend: inject CallPauseCoordinator (construction-only, same
                                       pattern as musicController/cuePlayer)

ui/settings/
├── AppSettingsUiState.kt           — extend: pauseOnCallEnabled
├── AppSettingsViewModel.kt         — extend: load + onPauseOnCallChanged
└── AppSettingsScreen.kt            — extend: new Switch row
```

No new dependencies, no new permission.

## Call detection: `CallStateSource`

```kotlin
// core/audio/CallStateSource.kt
interface CallStateSource {
    val isInCall: Flow<Boolean>
}
```

`true` while `AudioManager.mode` is `MODE_RINGTONE`, `MODE_IN_CALL`, `MODE_IN_COMMUNICATION`, or
`MODE_CALL_SCREENING`; `false` (`MODE_NORMAL`/`MODE_INVALID`) otherwise. Reading `AudioManager.mode`
requires no permission (unlike `TelephonyManager` call-state APIs).

```kotlin
// di/AndroidCallStateSource.kt
class AndroidCallStateSource @Inject constructor(
    @ApplicationContext context: Context,
) : CallStateSource {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    override val isInCall: Flow<Boolean> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            callbackFlow {
                val listener = AudioManager.OnModeChangedListener { mode -> trySend(mode.isCallMode()) }
                trySend(audioManager.mode.isCallMode())
                audioManager.addOnModeChangedListener(ContextCompat.getMainExecutor(context), listener)
                awaitClose { audioManager.removeOnModeChangedListener(listener) }
            }
        } else {
            // No push-based API below API 31 (Build.VERSION_CODES.S). Poll on a coroutine-friendly
            // interval instead — a plain getter read, not comparable in cost to a wake lock or a
            // continuous AudioFocusRequest.
            flow {
                while (currentCoroutineContext().isActive) {
                    emit(audioManager.mode.isCallMode())
                    delay(POLL_INTERVAL_MS)
                }
            }
        }.distinctUntilChanged()
}

private const val POLL_INTERVAL_MS = 1_000L

private fun Int.isCallMode() =
    this == AudioManager.MODE_RINGTONE ||
        this == AudioManager.MODE_IN_CALL ||
        this == AudioManager.MODE_IN_COMMUNICATION ||
        this == AudioManager.MODE_CALL_SCREENING
```

`distinctUntilChanged()` collapses sub-transitions that don't matter to us (e.g.
`RINGING → OFFHOOK` is `true → true`, no re-trigger) down to the two edges the coordinator cares
about. Not unit-tested directly — Android-glue with no fake seam, same standing precedent as
`AndroidMediaSessionAdapter`/`WorkoutWakeLock`; verified on-device instead (real incoming call,
both API-31+ path and the pre-31 polling path if a suitable test device is available).

## Pause/resume coordinator: `CallPauseCoordinator`

Self-starting Hilt `@Singleton`, constructed via injection into `WorkoutService` (never referenced
directly there — same "never referenced directly" pattern already documented on `cuePlayer`/
`musicController`), so the workout notification/service lifecycle isn't a dependency of this class.

```kotlin
// core/data/CallPauseCoordinator.kt
@Singleton
class CallPauseCoordinator
    @Inject
    constructor(
        callStateSource: CallStateSource,
        settingsRepository: SettingsRepository,
        private val repository: WorkoutStateRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val pauseOnCallEnabled =
            settingsRepository.appSettings.map { it.pauseOnCallEnabled }
                .stateIn(scope, SharingStarted.Eagerly, true)

        @Volatile
        private var pausedByCall = false

        init {
            scope.launch {
                callStateSource.isInCall.collect { inCall -> handleCallStateChange(inCall) }
            }
        }

        private suspend fun handleCallStateChange(inCall: Boolean) {
            val state = repository.state.value
            if (inCall) {
                if (pauseOnCallEnabled.value && state is WorkoutState.Running && !state.isPaused) {
                    repository.pause()
                    pausedByCall = true
                }
            } else if (pausedByCall) {
                pausedByCall = false
                if (state is WorkoutState.Running && state.isPaused) {
                    repository.resume()
                }
            }
        }
    }
```

Single collector (no merge needed here, unlike `MediaKeyMusicController` — only one flow drives
this class's writes to `pausedByCall`, so no cross-coroutine interleaving risk to guard against).

State machine, in words:
- Call starts while `Running` and not already paused, and the setting is on → pause, remember we
  did it.
- Call starts while already paused (user paused first, then a call came in) → do nothing; not our
  pause to track.
- Call starts while `Idle`/`Finished` → nothing to pause.
- Call ends and we were the one who paused → resume, **unless** the user has since stopped, skipped
  past it, or manually toggled pause state in a way that no longer matches `Running(isPaused=true)`
  — checked by re-reading `repository.state.value` at resume time rather than trusting the flag
  alone, so a call ending after the workout finished/was stopped mid-call is a no-op.
- Call ends and we weren't the one who paused (setting was off when the call started, or the user
  paused independently) → nothing to resume.

This never touches `MusicController`/`pausedByUs` or issues any `AudioFocusRequest` — the user's
music app reacts to the call's own focus request independently, exactly as it does today with no
PunchTimer involvement at all.

## Settings

New field on the existing `app_settings` DataStore (#54), default `true`:

```kotlin
// core/data/AppSettings.kt
data class AppSettings(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val pauseOnCallEnabled: Boolean = true,
)
```

```kotlin
// core/data/SettingsRepository.kt — additions, same shape as hapticsEnabled/keepScreenOnEnabled
suspend fun updatePauseOnCallEnabled(enabled: Boolean) =
    updatePreference(appSettingsStore, pauseOnCallEnabledKey, enabled)
```

New `Switch` row on `AppSettingsScreen`, grouped with the other workout-behavior toggles
(haptics, keep-screen-on) rather than on the Music & sound screen — this is workout robustness
during an interruption, not a music-behavior preference. `AppSettingsViewModel` follows the
existing one-shot `.first()` load + write-through update pattern used for the other three fields.

## Existing duck-focus listener fix

Unrelated to call detection, but still in scope per the issue's own exit criterion ("music not
left paused/ducked indefinitely"): `AndroidMediaSessionAdapter`'s duck `AudioFocusRequest` currently
registers an empty `OnAudioFocusChangeListener {}`. Replaced with:

```kotlin
.setOnAudioFocusChangeListener { focusChange ->
    if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
        focusRequest = null
    }
}
```

If a call (or anything else) preempts our duck request entirely (`AUDIOFOCUS_LOSS`, not the
transient variants — those don't revoke a `MAY_DUCK` request the same way), the stale reference is
cleared so a later `abandonDuck()` call is a safe no-op against a request Android already
invalidated, rather than silently doing nothing while `focusRequest` still points at a dead
object. `DUCK_HOLD_MS`'s own scheduled `unduck()` still fires regardless — this fix is about
correctness of the bookkeeping, not about un-ducking anything (the OS already handles that once
our request is invalidated).

## Testing

- **`CallPauseCoordinatorTest`** (new): the five state-machine cases above, driven by a
  `FakeCallStateSource` (new, mirrors `FakeMediaSessionAdapter`), a real `WorkoutStateRepository`,
  and a real `SettingsRepository` backed by a `TemporaryFolder` DataStore — same pattern as
  `MediaKeyMusicControllerTest`, including the shared-`TestDispatcher` care documented in the
  2026-08-02/2026-08-03 decision log entries.
- **`SettingsRepositoryTest`** (existing, extended): default-`true`/persist/update round-trip for
  `pauseOnCallEnabled`.
- **`AppSettingsViewModelTest`** (existing, extended): loaded state includes `pauseOnCallEnabled`;
  `onPauseOnCallChanged` writes through.
- No unit test for `AndroidCallStateSource` (see above) or the `AndroidMediaSessionAdapter` listener
  fix (Android-glue, same standing precedent as the rest of that class) — both verified on-device.

## Error handling

No new error classes. `AudioManager.mode` and `addOnModeChangedListener`/`removeOnModeChangedListener`
don't throw for a normal `Context`. `pauseOnCallEnabled` is a plain boolean with a safe `true`
default on a missing DataStore key, same pattern as every other `AppSettings` field.

## Out of scope (deferred)

- General "another app takes over playback" (non-call `AUDIOFOCUS_LOSS`) — added to the ideas
  backlog; no fix compatible with the ducking design without the continuous-focus/continuous-duck
  trade-off rejected above.
- In-workout experience (haptics/screen-on/TTS reacting live) — #57.
- Process-death restore + instrumented tests — #58.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> Audio focus loss handling / calls design (#56, `docs/superpowers/specs/2026-08-13-audio-focus-call-handling-design.md`): pivoted away from the issue's original `AudioFocusRequest`-based framing after design review found that detecting a call at any point in the workout (not just during existing duck bursts) requires holding audio focus continuously, which would keep any focus-respecting music app ducked for the whole workout rather than just around cues — rejected as incompatible with #41's ducking design. Calls are instead detected via `AudioManager.mode` (`CallStateSource`/`AndroidCallStateSource`), which needs no permission and no audio focus, decoupled entirely from `MusicController`. A new `CallPauseCoordinator` singleton auto-pauses/resumes the workout timer around a call, gated by a new `pauseOnCallEnabled` toggle (default on) in #54's `AppSettingsScreen`; music itself is left to the user's player, which already reacts to the call's own focus request independently. The general "another app takes over playback" (non-call) scenario has no equivalent fix and moved to the ideas backlog. Separately, `AndroidMediaSessionAdapter`'s duck-focus listener (previously a no-op) now clears its stale request reference on `AUDIOFOCUS_LOSS`, closing the issue's "music not left ducked indefinitely" exit criterion.
