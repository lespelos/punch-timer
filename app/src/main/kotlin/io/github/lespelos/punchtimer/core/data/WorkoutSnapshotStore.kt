package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.WorkoutSnapshot

/** Durable home of the single in-progress [WorkoutSnapshot], so it outlives the process. */
interface WorkoutSnapshotStore {
    /** The saved snapshot, or null if none exists or it is unreadable. Never throws. */
    suspend fun load(): WorkoutSnapshot?

    suspend fun save(snapshot: WorkoutSnapshot)

    suspend fun clear()
}

/** Persists nothing; the default for callers (mostly tests) that do not exercise process death. */
object NoOpWorkoutSnapshotStore : WorkoutSnapshotStore {
    override suspend fun load(): WorkoutSnapshot? = null

    override suspend fun save(snapshot: WorkoutSnapshot) = Unit

    override suspend fun clear() = Unit
}
