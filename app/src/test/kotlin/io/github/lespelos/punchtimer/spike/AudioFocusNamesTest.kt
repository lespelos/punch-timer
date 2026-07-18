package io.github.lespelos.punchtimer.spike

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFocusNamesTest {
    @Test
    fun `known request results are named`() {
        assertEquals("GRANTED", audioFocusRequestResultName(AudioManager.AUDIOFOCUS_REQUEST_GRANTED))
        assertEquals("FAILED", audioFocusRequestResultName(AudioManager.AUDIOFOCUS_REQUEST_FAILED))
        assertEquals("DELAYED", audioFocusRequestResultName(AudioManager.AUDIOFOCUS_REQUEST_DELAYED))
    }

    @Test
    fun `unknown request result falls back to its numeric value`() {
        assertEquals("UNKNOWN(99)", audioFocusRequestResultName(99))
    }

    @Test
    fun `known focus changes are named`() {
        assertEquals("AUDIOFOCUS_GAIN", audioFocusChangeName(AudioManager.AUDIOFOCUS_GAIN))
        assertEquals("AUDIOFOCUS_LOSS", audioFocusChangeName(AudioManager.AUDIOFOCUS_LOSS))
        assertEquals("AUDIOFOCUS_LOSS_TRANSIENT", audioFocusChangeName(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
        assertEquals(
            "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK",
            audioFocusChangeName(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK),
        )
    }

    @Test
    fun `unknown focus change falls back to its numeric value`() {
        assertEquals("UNKNOWN(-99)", audioFocusChangeName(-99))
    }
}
