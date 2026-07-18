package io.github.lespelos.punchtimer.core.timer

fun interface Clock {
    fun elapsedRealtimeMs(): Long
}
