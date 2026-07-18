package io.github.lespelos.punchtimer.spike

import android.media.AudioManager

fun audioFocusRequestResultName(result: Int): String =
    when (result) {
        AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "GRANTED"
        AudioManager.AUDIOFOCUS_REQUEST_FAILED -> "FAILED"
        AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> "DELAYED"
        else -> "UNKNOWN($result)"
    }

fun audioFocusChangeName(change: Int): String =
    when (change) {
        AudioManager.AUDIOFOCUS_GAIN -> "AUDIOFOCUS_GAIN"
        AudioManager.AUDIOFOCUS_LOSS -> "AUDIOFOCUS_LOSS"
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> "AUDIOFOCUS_LOSS_TRANSIENT"
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK"
        else -> "UNKNOWN($change)"
    }
