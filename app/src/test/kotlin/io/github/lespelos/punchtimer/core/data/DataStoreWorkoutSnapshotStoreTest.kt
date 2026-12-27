package io.github.lespelos.punchtimer.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreWorkoutSnapshotStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: DataStoreWorkoutSnapshotStore

    private val running =
        WorkoutSnapshot(
            config =
                WorkoutConfig(
                    rounds = 8,
                    prepDurationMs = 10_000,
                    workDurationMs = 180_000,
                    restDurationMs = 60_000,
                    warningOffsetMs = 7_000,
                ),
            phaseIndex = 5,
            phaseAnchorMs = 123_456L,
            pausedRemainingMs = null,
            savedAtMs = 123_999L,
        )

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + Job())
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.root, "workout_snapshot.preferences_pb") },
            )
        store = DataStoreWorkoutSnapshotStore(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `load returns null when nothing was saved`() =
        runBlocking {
            assertNull(store.load())
        }

    @Test
    fun `a running snapshot round-trips`() =
        runBlocking {
            store.save(running)

            assertEquals(running, store.load())
        }

    @Test
    fun `the measured totals round-trip`() =
        runBlocking {
            val measured = running.copy(completedPrepMs = 10_000, completedWorkMs = 360_000, completedRestMs = 120_000)

            store.save(measured)

            assertEquals(measured, store.load())
        }

    @Test
    fun `a snapshot saved before the totals existed still loads, with zero totals`() =
        runBlocking {
            store.save(running.copy(completedPrepMs = 10_000, completedWorkMs = 360_000, completedRestMs = 120_000))
            dataStore.edit {
                it.remove(longPreferencesKey("completed_prep_ms"))
                it.remove(longPreferencesKey("completed_work_ms"))
                it.remove(longPreferencesKey("completed_rest_ms"))
            }

            assertEquals(running, store.load())
        }

    @Test
    fun `a paused snapshot round-trips`() =
        runBlocking {
            val paused = running.copy(pausedRemainingMs = 42_000L)

            store.save(paused)

            assertEquals(paused, store.load())
        }

    @Test
    fun `resaving as running drops the paused remaining time`() =
        runBlocking {
            store.save(running.copy(pausedRemainingMs = 42_000L))

            store.save(running)

            assertNull(store.load()!!.pausedRemainingMs)
        }

    @Test
    fun `clear removes the snapshot`() =
        runBlocking {
            store.save(running)

            store.clear()

            assertNull(store.load())
        }

    @Test
    fun `a partially written snapshot loads as null`() =
        runBlocking {
            store.save(running)
            dataStore.edit { it.remove(longPreferencesKey("phase_anchor_ms")) }

            assertNull(store.load())
        }

    @Test
    fun `a snapshot with an invalid config loads as null instead of throwing`() =
        runBlocking {
            store.save(running)
            dataStore.edit { it[intPreferencesKey("rounds")] = 0 }

            assertNull(store.load())
        }
}
