# Real cue sounds — implementation plan

Spec: `docs/superpowers/specs/2026-12-29-real-cue-sounds-design.md` · Issue #130

1. **Assets** — remove `gong.wav` / `bip.wav`; add the six WAVs to `res/raw/` (`round_start`, `round_end`, `work_warning`, `rest_warning`,
   `countdown_tick`, `workout_complete`).
2. **Tests first (red)** — `CueAssetsTest` (file per cue, format, length, no clipping, ducking-covered cues ≤ `DUCK_HOLD_MS`); rewrite `CueSoundPlayerTest`
   for the new mapping (phase start, warning per phase, finished, ticks, pause, failed load, toggle off, load race).
3. **Code** — `Cue` (six entries) + `cueForPhaseStart` / `warningCue`; `CueSoundPlayer` tracks the current phase from `state`, plays `WORKOUT_COMPLETE`
   on `Finished` and the countdown tick from the state.
4. **Docs** — `docs/audio-credits.md` (licence per file, alternatives), MASTER_PLAN (current phase line, Last updated, architecture line, decision-log
   row, backlog item removed).
5. **Build** on the build machine: `ktlintCheck detekt testDebugUnitTest assembleDebug`; open PR (`Closes #130`), device listening check pending.
