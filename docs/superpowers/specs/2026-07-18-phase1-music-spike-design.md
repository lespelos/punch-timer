# Phase 1 — Music-control spike: design

**Date:** 2026-07-18
**Epic:** [#1 — Music-control spike](https://github.com/lespelos/punch-timer/issues/1)
**Status:** approved, ready for implementation plan

## Goal

Build the throwaway one-screen spike app described in issue #1, so the biggest
technical risk of the product — reliably pausing/resuming/ducking third-party
music players — can be tested by hand against real players (Spotify, Deezer,
YouTube Music) on a physical device. This spec covers the app to be built in
this session. Running the actual test matrix on a physical device, and
recording the resulting decision in the master plan, happens afterward and is
explicitly out of scope for this session.

## Non-goals

- Production quality code, tests, or architecture conformance for the spike
  itself (the issue calls this out explicitly: "nothing here needs to be
  production quality").
- Implementing the real `MusicController` interface or any Phase 2+ code.
- Running the device test matrix or filling in results — that's a manual step
  performed by the developer after this session.
- Notification-based / lock-screen-reachable controls. The real product's
  notification actions are a Phase 2/3 concern; the spike only needs to prove
  out the underlying mechanisms.

## Architecture & file layout

All spike code lives in a single self-contained package so it can be deleted
in one pass once Phase 1 closes — no shared code with `core/`, `service/`,
`ui/`, or `di/`, and no Hilt DI.

```
app/src/main/kotlin/io/github/lespelos/punchtimer/spike/
├── MusicSpikeActivity.kt                 — Compose UI, own LAUNCHER entry
├── MusicSpikeViewModel.kt                — plain ViewModel; event log + session list state
└── SpikeNotificationListenerService.kt   — near-empty NotificationListenerService,
                                             needed only so MediaSessionManager can
                                             enumerate active sessions once notification
                                             access is granted
```

Manifest additions (`AndroidManifest.xml`):
- A second `<activity>` with its own `LAUNCHER`/`MAIN` intent-filter and a
  distinct label ("PunchTimer Spike") so it shows as its own icon, separate
  from `MainActivity`.
- A `<service>` entry for `SpikeNotificationListenerService`, requiring
  `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE` and declaring the
  `android.service.notification.NotificationListenerService` intent-filter.

Deleting the `spike/` package, the two manifest blocks, and the
`spike_app_name` string resource fully removes the spike with no residue in
the production app.

## UI & mechanisms

Single screen, three sections stacked vertically, plus a live event log at
the bottom.

### Section: Mechanism A — media key dispatch

- Buttons: "A: Send PLAY", "A: Send PAUSE".
- Each dispatches an `ACTION_DOWN` immediately followed by an `ACTION_UP`
  `KeyEvent` for `KEYCODE_MEDIA_PLAY` / `KEYCODE_MEDIA_PAUSE` via
  `AudioManager.dispatchMediaKeyEvent()`.
- Logs the dispatch call. This API returns `void`, so the log only confirms
  the call was made — the tester observes the actual effect on the player.

### Section: Mechanism B — MediaSessionManager + NotificationListenerService

- Button: "Grant notification access" — opens
  `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS` so the tester can enable
  the listener once per device (manual, one-time).
- Button: "B: Refresh sessions" — calls
  `mediaSessionManager.getActiveSessions(listenerComponent)` and populates a
  dropdown of active session package names (e.g. `com.spotify.music`).
  Multiple sessions (other players, system) can be active simultaneously, so
  the tester picks which one to target.
- Buttons: "B: Send PLAY", "B: Send PAUSE" — call
  `transportControls.play()` / `.pause()` on the selected session's
  `MediaController`.

### Section: Ducking

- Button: "Duck" — builds an `AudioFocusRequest` with
  `AudioAttributes(USAGE_MEDIA, CONTENT_TYPE_MUSIC)` and focus gain
  `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, then calls
  `audioManager.requestAudioFocus()`, logging the returned result code
  (`GRANTED` / `FAILED` / `DELAYED`).
- Button: "Unduck" — calls `abandonAudioFocusRequest()` on the same request.
- The focus-change listener logs every `onAudioFocusChange` callback
  received (e.g. `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`) — this is the real
  observable signal of whether ducking took effect.

### Event log

A scrollable, timestamped, newest-at-bottom text area under the buttons,
recording every action taken and every callback received. The tester
cross-references this against what they actually heard/saw on the player
when filling in the compatibility table.

## Test protocol (manual, post-session)

Kept low-tech, matching the issue's "bare one-screen app" scope:

1. Start playback in the target player (Spotify / Deezer / YouTube Music).
2. Exercise mechanism A and B buttons, and duck/unduck, noting results.
3. Background the target player (open spike app on top) and repeat.
4. Force-kill the target player and repeat.
5. Lock the screen, wait, unlock, open the spike app, repeat (screen-locked
   condition).
6. Lock the screen for ~10 minutes to let the device enter Doze, unlock,
   open the spike app, repeat (Doze condition).

No notification-reachable controls are provided — reaching the buttons
always requires unlocking and opening the spike app first. This is a known
simplification; the real product's notification-based control is designed
in Phase 2/3.

## Deliverables of this session

1. The spike app (code above), building cleanly (`assembleDebug`,
   `ktlintCheck`, `detekt`) — verified in this session but not runtime-tested
   on-device (no physical device available here).
2. `docs/phase1-music-spike-results.md` — a blank compatibility-table
   template (players × conditions × mechanism, plus a ducking sub-table and
   a free-text notes section) for the developer to fill in after running the
   protocol above.

## Deliverables explicitly deferred (not part of this session)

- Running the test matrix on a physical device.
- Filling in `docs/phase1-music-spike-results.md`.
- Recording the mechanism decision and spike outcome in
  `docs/MASTER_PLAN.md`'s decision log.
- Updating the risk register row for "media key events ignored by some
  players / OEMs" with actual findings.
- Closing issue #1 / checking its exit-criteria boxes.

These happen once real-device results exist, in a follow-up pass.
