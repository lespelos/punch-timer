package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.timer.Phase

/** Whether the user's music should be paused right now. The one rule shared by
 *  [MediaKeyMusicController] (which sends the media keys) and the Timer screen (which says so).
 *
 *  - A running workout follows the per-phase toggles: WORK ↔ `pauseDuringWork`, REST ↔
 *    `pauseDuringRest`, PREP never.
 *  - A paused workout also pauses the music, in every phase, but only while music control is on
 *    (at least one toggle). With both toggles off the app never touches the player. */
fun shouldPauseMusic(
    phase: Phase,
    isWorkoutPaused: Boolean,
    settings: MusicSettings,
): Boolean {
    val phaseWantsPause =
        when (phase) {
            Phase.WORK -> settings.pauseDuringWork
            Phase.REST -> settings.pauseDuringRest
            Phase.PREP -> false
        }
    val controlsMusic = settings.pauseDuringWork || settings.pauseDuringRest
    return phaseWantsPause || (isWorkoutPaused && controlsMusic)
}
