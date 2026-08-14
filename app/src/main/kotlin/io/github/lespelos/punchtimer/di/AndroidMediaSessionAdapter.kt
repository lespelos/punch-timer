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

        // @Volatile for visibility: written from requestDuck()/abandonDuck() (called from
        // @ApplicationScope's Dispatchers.Default coroutines, e.g. MediaKeyMusicController's
        // scheduleDuck(), including a detached scope.launch { delay(...); unduck() }) and from the
        // focus-change listener below, which runs on the main looper. Same defence-in-depth
        // precedent as MediaKeyMusicController.pausedByUs.
        @Volatile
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
            // build() attaches the listener before returning, so the request instance itself isn't
            // available to reference by identity inside the lambda yet; thisRequest is assigned right
            // after build() returns (synchronously, before any callback can fire) so the listener can
            // compare against it once it's set.
            lateinit var thisRequest: AudioFocusRequest
            val request =
                AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    // If something else (e.g. a call) preempts this request outright, null out our
                    // own reference so a later abandonDuck() is a safe no-op instead of operating on
                    // a request the OS already invalidated (#56). Transient variants don't revoke a
                    // MAY_DUCK request the same way, so only AUDIOFOCUS_LOSS is handled here. The
                    // identity check guards against a stale callback for a superseded request (e.g. an
                    // old AUDIOFOCUS_LOSS callback for request A firing after a newer requestDuck()
                    // call already installed request B) nulling out the field's live request.
                    .setOnAudioFocusChangeListener { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS && focusRequest === thisRequest) {
                            focusRequest = null
                        }
                    }.build()
            thisRequest = request
            focusRequest = request
            audioManager.requestAudioFocus(request)
        }

        override fun abandonDuck() {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }
