package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.feedback.Announcement
import io.github.lespelos.punchtimer.core.feedback.SpeechAdapter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private const val UTTERANCE_ID = "punchtimer-announcement"

/** Wraps [TextToSpeech], created lazily on the first announcement so users who never enable TTS
 *  never bind to a TTS engine. Initialization is asynchronous: an announcement requested before the
 *  engine is ready is held (only the latest - an older one is stale by the time it could be spoken)
 *  and spoken as soon as it is. Android glue with no fake seam: verified on-device, not unit-tested. */
@Singleton
class AndroidSpeechAdapter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SpeechAdapter {
        private val lock = Any()
        private var tts: TextToSpeech? = null
        private var isReady = false
        private var pending: String? = null

        override fun speak(announcement: Announcement) {
            val text = announcement.toText()
            synchronized(lock) {
                val engine = tts ?: createEngine().also { tts = it }
                if (isReady) {
                    engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
                } else {
                    pending = text
                }
            }
        }

        private fun createEngine(): TextToSpeech =
            TextToSpeech(context) { status ->
                synchronized(lock) {
                    val engine = tts ?: return@synchronized
                    if (status != TextToSpeech.SUCCESS) {
                        // No usable engine: drop it so a later announcement retries from scratch.
                        engine.shutdown()
                        tts = null
                        pending = null
                        return@synchronized
                    }
                    // Strings are English-only for now; switch to the resolved resource locale once
                    // translated string resources exist, so voice and text stay in the same language.
                    engine.setLanguage(Locale.ENGLISH)
                    engine.setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    isReady = true
                    pending?.let { engine.speak(it, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID) }
                    pending = null
                }
            }

        private fun Announcement.toText(): String =
            when (this) {
                is Announcement.Round -> context.getString(R.string.tts_announce_round, round)
                Announcement.Rest -> context.getString(R.string.tts_announce_rest)
            }
    }
