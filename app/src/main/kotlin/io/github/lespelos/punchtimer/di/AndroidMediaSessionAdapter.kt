package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.audio.MediaSessionAdapter
import javax.inject.Inject

class AndroidMediaSessionAdapter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : MediaSessionAdapter {
        private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        private var focusRequest: AudioFocusRequest? = null

        override fun dispatchMediaKey(keyCode: Int) {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }

        override fun requestDuck() {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            val attributes =
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            val request =
                AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    // Required by AudioFocusRequest.Builder even though we don't react to focus
                    // changes ourselves - reacting to transient loss (e.g. calls) is Phase 4 scope
                    // (risk register: "Audio-focus loss (calls)").
                    .setOnAudioFocusChangeListener { }
                    .build()
            focusRequest = request
            audioManager.requestAudioFocus(request)
        }

        override fun abandonDuck() {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }
