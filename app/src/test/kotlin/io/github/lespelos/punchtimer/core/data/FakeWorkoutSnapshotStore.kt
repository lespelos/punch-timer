package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.WorkoutSnapshot

/** In-memory stand-in for the DataStore-backed store; survives "process death" in tests because a
 *  test simply hands the same instance to a second [WorkoutStateRepository]. */
class FakeWorkoutSnapshotStore(
    var snapshot: WorkoutSnapshot? = null,
) : WorkoutSnapshotStore {
    var saveCount = 0
        private set

    override suspend fun load(): WorkoutSnapshot? = snapshot

    override suspend fun save(snapshot: WorkoutSnapshot) {
        saveCount++
        this.snapshot = snapshot
    }

    override suspend fun clear() {
        snapshot = null
    }
}
