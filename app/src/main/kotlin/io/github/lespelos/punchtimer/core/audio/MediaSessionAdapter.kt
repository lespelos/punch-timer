package io.github.lespelos.punchtimer.core.audio

interface MediaSessionAdapter {
    fun dispatchMediaKey(keyCode: Int)

    fun requestDuck()

    fun abandonDuck()
}
