package io.github.lespelos.punchtimer.core.audio

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeCallStateSource : CallStateSource {
    private val _isInCall = MutableStateFlow(false)
    override val isInCall: Flow<Boolean> = _isInCall

    fun setInCall(inCall: Boolean) {
        _isInCall.value = inCall
    }
}
