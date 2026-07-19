package io.github.lespelos.punchtimer.core.audio

interface SoundPoolAdapter {
    fun load(rawResId: Int): Int

    fun play(soundId: Int)

    fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit)
}
