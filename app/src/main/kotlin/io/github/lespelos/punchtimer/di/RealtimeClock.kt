package io.github.lespelos.punchtimer.di

import android.os.SystemClock
import io.github.lespelos.punchtimer.core.timer.Clock
import javax.inject.Inject

class RealtimeClock
    @Inject
    constructor() : Clock {
        override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    }
