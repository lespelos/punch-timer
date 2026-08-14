package io.github.lespelos.punchtimer.core.audio

import kotlinx.coroutines.flow.Flow

interface CallStateSource {
    val isInCall: Flow<Boolean>
}
