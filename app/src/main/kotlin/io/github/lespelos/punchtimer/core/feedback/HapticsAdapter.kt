package io.github.lespelos.punchtimer.core.feedback

enum class HapticEffect {
    /** Work/rest/prep boundary: a stronger double pulse. */
    PHASE_CHANGE,

    /** Warning offset reached: a single short tick. */
    WARNING,
}

interface HapticsAdapter {
    fun vibrate(effect: HapticEffect)
}
