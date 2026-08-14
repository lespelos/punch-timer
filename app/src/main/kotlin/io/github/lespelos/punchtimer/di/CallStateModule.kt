package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.CallStateSource

@Module
@InstallIn(SingletonComponent::class)
abstract class CallStateModule {
    @Binds
    abstract fun bindCallStateSource(impl: AndroidCallStateSource): CallStateSource
}
