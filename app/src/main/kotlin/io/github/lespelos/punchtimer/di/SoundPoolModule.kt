package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.SoundPoolAdapter

@Module
@InstallIn(SingletonComponent::class)
abstract class SoundPoolModule {
    @Binds
    abstract fun bindSoundPoolAdapter(impl: AndroidSoundPoolAdapter): SoundPoolAdapter
}
