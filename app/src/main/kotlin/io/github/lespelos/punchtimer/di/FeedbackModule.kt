package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.feedback.HapticsAdapter
import io.github.lespelos.punchtimer.core.feedback.SpeechAdapter

@Module
@InstallIn(SingletonComponent::class)
abstract class FeedbackModule {
    @Binds
    abstract fun bindHapticsAdapter(impl: AndroidHapticsAdapter): HapticsAdapter

    @Binds
    abstract fun bindSpeechAdapter(impl: AndroidSpeechAdapter): SpeechAdapter
}
