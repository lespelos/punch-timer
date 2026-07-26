package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.audio.SoundPoolAdapter
import javax.inject.Inject

private const val MAX_STREAMS = 2
private const val NORMAL_PRIORITY = 1
private const val NO_LOOP = 0
private const val NORMAL_RATE = 1f
private const val FULL_VOLUME = 1f

class AndroidSoundPoolAdapter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SoundPoolAdapter {
        private val soundPool =
            SoundPool
                .Builder()
                .setMaxStreams(MAX_STREAMS)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                ).build()

        override fun load(rawResId: Int): Int = soundPool.load(context, rawResId, NORMAL_PRIORITY)

        override fun play(soundId: Int) {
            soundPool.play(soundId, FULL_VOLUME, FULL_VOLUME, NORMAL_PRIORITY, NO_LOOP, NORMAL_RATE)
        }

        override fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit) {
            soundPool.setOnLoadCompleteListener { _, sampleId, status -> listener(sampleId, status) }
        }
    }
