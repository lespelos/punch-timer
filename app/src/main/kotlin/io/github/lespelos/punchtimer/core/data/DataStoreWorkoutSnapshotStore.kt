package io.github.lespelos.punchtimer.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutSnapshot
import io.github.lespelos.punchtimer.di.WorkoutSnapshotDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val roundsKey = intPreferencesKey("rounds")
private val prepDurationKey = longPreferencesKey("prep_duration_ms")
private val workDurationKey = longPreferencesKey("work_duration_ms")
private val restDurationKey = longPreferencesKey("rest_duration_ms")
private val warningOffsetKey = longPreferencesKey("warning_offset_ms")
private val phaseIndexKey = intPreferencesKey("phase_index")
private val phaseAnchorKey = longPreferencesKey("phase_anchor_ms")
private val pausedRemainingKey = longPreferencesKey("paused_remaining_ms")
private val savedAtKey = longPreferencesKey("saved_at_ms")
private val completedPrepKey = longPreferencesKey("completed_prep_ms")
private val completedWorkKey = longPreferencesKey("completed_work_ms")
private val completedRestKey = longPreferencesKey("completed_rest_ms")

/** Own DataStore file (not the user's workout-config one): the snapshot is a copy of the config
 *  *as the running workout was started with*, which must not follow later edits on the Home screen. */
@Singleton
class DataStoreWorkoutSnapshotStore
    @Inject
    constructor(
        @WorkoutSnapshotDataStore private val store: DataStore<Preferences>,
    ) : WorkoutSnapshotStore {
        // Unreadable or invalid persisted state must read as "nothing to restore", never crash a restart.
        @Suppress("TooGenericExceptionCaught", "SwallowedException", "ReturnCount")
        override suspend fun load(): WorkoutSnapshot? {
            return try {
                val prefs = store.data.first()
                WorkoutSnapshot(
                    config =
                        WorkoutConfig(
                            rounds = prefs[roundsKey] ?: return null,
                            prepDurationMs = prefs[prepDurationKey] ?: return null,
                            workDurationMs = prefs[workDurationKey] ?: return null,
                            restDurationMs = prefs[restDurationKey] ?: return null,
                            warningOffsetMs = prefs[warningOffsetKey] ?: return null,
                        ),
                    phaseIndex = prefs[phaseIndexKey] ?: return null,
                    phaseAnchorMs = prefs[phaseAnchorKey] ?: return null,
                    pausedRemainingMs = prefs[pausedRemainingKey],
                    savedAtMs = prefs[savedAtKey] ?: return null,
                    // Absent in snapshots saved before the totals were measured: read as nothing spent.
                    completedPrepMs = prefs[completedPrepKey] ?: 0,
                    completedWorkMs = prefs[completedWorkKey] ?: 0,
                    completedRestMs = prefs[completedRestKey] ?: 0,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // IOException from the file, IllegalArgumentException from WorkoutConfig's validation.
                null
            }
        }

        override suspend fun save(snapshot: WorkoutSnapshot) {
            store.edit { prefs ->
                prefs[roundsKey] = snapshot.config.rounds
                prefs[prepDurationKey] = snapshot.config.prepDurationMs
                prefs[workDurationKey] = snapshot.config.workDurationMs
                prefs[restDurationKey] = snapshot.config.restDurationMs
                prefs[warningOffsetKey] = snapshot.config.warningOffsetMs
                prefs[phaseIndexKey] = snapshot.phaseIndex
                prefs[phaseAnchorKey] = snapshot.phaseAnchorMs
                prefs[savedAtKey] = snapshot.savedAtMs
                prefs[completedPrepKey] = snapshot.completedPrepMs
                prefs[completedWorkKey] = snapshot.completedWorkMs
                prefs[completedRestKey] = snapshot.completedRestMs
                val paused = snapshot.pausedRemainingMs
                if (paused != null) prefs[pausedRemainingKey] = paused else prefs.remove(pausedRemainingKey)
            }
        }

        override suspend fun clear() {
            store.edit { it.clear() }
        }
    }
