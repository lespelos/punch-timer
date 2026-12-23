package io.github.lespelos.punchtimer.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.data.DataStoreWorkoutSnapshotStore
import io.github.lespelos.punchtimer.core.data.WorkoutSnapshotStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class WorkoutSnapshotModule {
    @Binds
    abstract fun bindWorkoutSnapshotStore(impl: DataStoreWorkoutSnapshotStore): WorkoutSnapshotStore

    companion object {
        @Provides
        @Singleton
        @WorkoutSnapshotDataStore
        fun provideWorkoutSnapshotDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                produceFile = { context.preferencesDataStoreFile("workout_snapshot") },
            )
    }
}
