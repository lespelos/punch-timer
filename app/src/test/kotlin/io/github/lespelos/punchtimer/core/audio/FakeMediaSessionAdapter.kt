package io.github.lespelos.punchtimer.core.audio

class FakeMediaSessionAdapter : MediaSessionAdapter {
    val dispatchedKeyCodes = mutableListOf<Int>()
    var duckRequestCount = 0
    var duckAbandonCount = 0

    override fun dispatchMediaKey(keyCode: Int) {
        dispatchedKeyCodes += keyCode
    }

    override fun requestDuck() {
        duckRequestCount++
    }

    override fun abandonDuck() {
        duckAbandonCount++
    }
}
