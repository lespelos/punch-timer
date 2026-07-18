# Phase 1 — Music-control spike: test results

> Filled in after running the manual test protocol from
> `docs/superpowers/specs/2026-07-18-phase1-music-spike-design.md` on a
> physical device using the `MusicSpikeActivity` ("PunchTimer Spike") app.
> Once complete, feed the findings into `docs/MASTER_PLAN.md`'s decision log
> and risk register, then close issue #1.

**Device:** Pixel 10 Pro, Android 17
**Date tested:** 2026-07-18

## Play/pause compatibility

For each cell, record `OK`, `no effect`, `wrong player affected`, or `crash`,
plus a short note where useful. `A` = media key dispatch, `B` = MediaSessionManager.

| Player | Foreground | Backgrounded | Killed | Screen-locked | After ~10 min Doze |
|---|---|---|---|---|---|
| Spotify | A: OK / B: OK | A: OK / B: OK | A: OK / B: OK | A: Not tested / B: Not tested | A: Not tested / B: Not tested |
| Deezer | A: OK / B: OK | A: OK / B: OK | A: OK / B: OK | A: Not tested / B: Not tested | A: Not tested / B: Not tested |
| YouTube Music | A: / B: | A: / B: | A: / B: | A: / B: | A: / B: |

Not testable for youtube musoc without a premium account, the music stops if the app looses focus.

## Ducking

| Player | Duck lowers volume | Unduck restores volume | Notes |
|---|---|---|---|
| Spotify | OK | OK | |
| Deezer | OK | OK | |
| YouTube Music | N/A | N/A | |

## Edge cases

- Nothing playing when a command is sent: resumes the last player, if this player was running not so long ago
- Multiple players active at once (Mechanism B session list): list of possible players, can select the one to resume, even the podcast app, which is great.

## Free-text notes

Needed to allow restricted permission access, but maybe because this is a development version.
