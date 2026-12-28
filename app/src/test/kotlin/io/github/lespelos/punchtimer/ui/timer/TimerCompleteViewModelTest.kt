package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.advancePastEnd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerCompleteViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    // The issue's example: 12 rounds of 3:00, 1:00 rest, 0:10 prep.
    private val config =
        WorkoutConfig(rounds = 12, prepDurationMs = 10_000, workDurationMs = 180_000, restDurationMs = 60_000)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.repository() = WorkoutStateRepository(TestClock(this), backgroundScope)

    @Test
    fun `shows nothing until a workout has finished`() =
        runTest(testDispatcher) {
            val viewModel = TimerCompleteViewModel(repository())

            assertFalse(viewModel.uiState.value.hasSummary)
        }

    @Test
    fun `a workout run to the end shows 12 rounds, 47 10, 36 00 and 11 00`() =
        runTest(testDispatcher) {
            val repository = repository()
            repository.start(config)
            advancePastEnd()
            repository.stop() // what the Timer screen and the service do right after Finished

            val state = TimerCompleteViewModel(repository).uiState.value

            assertEquals(12, state.rounds)
            assertEquals(2_830, state.durationSeconds)
            assertEquals(2_160, state.workSeconds)
            assertEquals(660, state.restSeconds)
            assertTrue(state.showRest)
        }

    @Test
    fun `a rest skipped after 20 seconds shows 46 30 and 10 20`() =
        runTest(testDispatcher) {
            val repository = repository()
            repository.start(config)
            runCurrent()
            advanceTimeBy(10_000 + 180_000 + 20_000)
            runCurrent()
            repository.skip()
            advancePastEnd()

            val state = TimerCompleteViewModel(repository).uiState.value

            assertEquals(2_790, state.durationSeconds)
            assertEquals(2_160, state.workSeconds)
            assertEquals(620, state.restSeconds)
        }

    @Test
    fun `five minutes paused do not count`() =
        runTest(testDispatcher) {
            val repository = repository()
            repository.start(config)
            runCurrent()
            advanceTimeBy(10_000 + 90_000)
            runCurrent()
            repository.pause()
            advanceTimeBy(300_000)
            runCurrent()
            repository.resume()
            advancePastEnd()

            val state = TimerCompleteViewModel(repository).uiState.value

            assertEquals(2_830, state.durationSeconds)
            assertEquals(2_160, state.workSeconds)
            assertEquals(660, state.restSeconds)
        }

    @Test
    fun `the screen follows a workout that finishes while it is open`() =
        runTest(testDispatcher) {
            val repository = repository()
            val viewModel = TimerCompleteViewModel(repository)
            repository.start(config.copy(rounds = 1, prepDurationMs = 0))
            advancePastEnd()

            assertEquals(1, viewModel.uiState.value.rounds)
            assertEquals(180, viewModel.uiState.value.workSeconds)
        }
}
