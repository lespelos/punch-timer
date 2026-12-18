package io.github.lespelos.punchtimer.core.feedback

class FakeHapticsAdapter : HapticsAdapter {
    val effects = mutableListOf<HapticEffect>()

    override fun vibrate(effect: HapticEffect) {
        effects += effect
    }
}
