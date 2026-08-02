package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.timer.Phase

interface MusicController {
    fun onPhaseChange(phase: Phase)

    fun duck()

    fun unduck()
}
