package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStateRepositoryActiveConfigTest {
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 2_000,
            workDurationMs = 10_000,
            restDurationMs = 4_000,
        )

    private fun TestScope.repository(store: FakeWorkoutSnapshotStore = FakeWorkoutSnapshotStore()) =
        WorkoutStateRepository(TestClock(this), backgroundScope, store)

    @Test
    fun `activeConfig is null while idle`() =
        runTest {
            assertNull(repository().activeConfig.value)
        }

    @Test
    fun `activeConfig is the config the workout was started with, until it is stopped`() =
        runTest {
            val repository = repository()

            repository.start(config)
            runCurrent()
            assertEquals(config, repository.activeConfig.value)

            repository.stop()
            assertNull(repository.activeConfig.value)
        }

    @Test
    fun `starting a new workout replaces the active config`() =
        runTest {
            val repository = repository()
            val other = config.copy(rounds = 5)

            repository.start(config)
            repository.start(other)

            assertEquals(other, repository.activeConfig.value)
        }

    @Test
    fun `a restored workout exposes the config stored in its snapshot`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = repository(store)
            first.start(config)
            runCurrent()

            val restored = repository(store)
            assertTrue(restored.restore())

            assertEquals(config, restored.activeConfig.value)
        }
}
