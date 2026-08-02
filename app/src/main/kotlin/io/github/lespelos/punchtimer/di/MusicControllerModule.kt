package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.MediaKeyMusicController
import io.github.lespelos.punchtimer.core.audio.MediaSessionAdapter
import io.github.lespelos.punchtimer.core.audio.MusicController

@Module
@InstallIn(SingletonComponent::class)
abstract class MusicControllerModule {
    @Binds
    abstract fun bindMediaSessionAdapter(impl: AndroidMediaSessionAdapter): MediaSessionAdapter

    @Binds
    abstract fun bindMusicController(impl: MediaKeyMusicController): MusicController
}
