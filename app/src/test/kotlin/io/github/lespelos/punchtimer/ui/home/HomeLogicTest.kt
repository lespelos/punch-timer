package io.github.lespelos.punchtimer.ui.home

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.timer.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeLogicTest {
    private fun total(p: HomePreset) = totalSeconds(p.rounds, p.prepSeconds, p.workSeconds, p.restSeconds)

    private fun music(
        rest: Boolean,
        work: Boolean,
    ) = MusicSettings(pauseDuringRest = rest, pauseDuringWork = work)

    @Test
    fun `totals of the three presets`() {
        assertEquals(47 * 60 + 10, total(HOME_PRESETS[0]))
        assertEquals(4 * 60, total(HOME_PRESETS[1]))
        assertEquals(9 * 60 + 50, total(HOME_PRESETS[2]))
    }

    @Test
    fun `total with one round has no rest`() {
        assertEquals(10 + 180, totalSeconds(1, 10, 180, 60))
    }

    @Test
    fun `preset list is boxing tabata hiit`() {
        assertEquals(listOf("boxing", "tabata", "hiit"), HOME_PRESETS.map { it.id })
    }

    @Test
    fun `preset matches only when all four values match`() {
        assertEquals(HOME_PRESETS[0], matchingPreset(12, 10, 180, 60))
        assertNull(matchingPreset(11, 10, 180, 60))
        assertNull(matchingPreset(12, 11, 180, 60))
        assertNull(matchingPreset(12, 10, 181, 60))
        assertNull(matchingPreset(12, 10, 180, 59))
    }

    @Test
    fun `rounds are limited to 1 to 99`() {
        assertEquals(1, decrementRounds(1))
        assertEquals(1, decrementRounds(2))
        assertEquals(99, incrementRounds(99))
        assertEquals(99, incrementRounds(98))
    }

    @Test
    fun `stored rounds above 99 are not pulled down by plus and step down by minus`() {
        assertEquals(120, incrementRounds(120))
        assertEquals(119, decrementRounds(120))
    }

    @Test
    fun `strip alternates work and rest without trailing rest`() {
        val blocks = stripBlocks(rounds = 3, workSeconds = 180, restSeconds = 60)
        assertEquals(
            listOf(Phase.WORK, Phase.REST, Phase.WORK, Phase.REST, Phase.WORK),
            blocks.map { it.phase },
        )
        assertEquals(listOf(180, 60, 180, 60, 180), blocks.map { it.seconds })
    }

    @Test
    fun `strip skips zero rest`() {
        assertEquals(List(3) { Phase.WORK }, stripBlocks(3, 30, 0).map { it.phase })
    }

    @Test
    fun `strip is capped at 30 rounds`() {
        val blocks = stripBlocks(rounds = 99, workSeconds = 20, restSeconds = 10)
        assertEquals(MAX_STRIP_ROUNDS, blocks.count { it.phase == Phase.WORK })
        assertEquals(Phase.REST, blocks.last().phase)
    }

    @Test
    fun `music choice maps the two booleans`() {
        assertEquals(MusicChoice.DURING_REST, musicChoiceOf(music(rest = true, work = false)))
        assertEquals(MusicChoice.DURING_WORK, musicChoiceOf(music(rest = false, work = true)))
        assertEquals(MusicChoice.NEVER, musicChoiceOf(music(rest = false, work = false)))
    }

    @Test
    fun `both booleans on selects nothing`() {
        assertNull(musicChoiceOf(music(rest = true, work = true)))
    }
}
