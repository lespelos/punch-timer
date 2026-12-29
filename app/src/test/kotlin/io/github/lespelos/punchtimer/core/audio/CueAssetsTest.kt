package io.github.lespelos.punchtimer.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Guards the cue assets in `res/raw`: every cue has a file, in the format `SoundPool` expects, short
 *  enough to preload, and not clipped. What they sound like is checked by ear on a device. */
class CueAssetsTest {
    private class Wav(
        val channels: Int,
        val sampleRate: Int,
        val bitsPerSample: Int,
        val peak: Int,
        val durationMs: Long,
    )

    // Gradle runs unit tests with the module directory (`app/`) as the working directory.
    private val rawDir = File("src/main/res/raw")

    private val expectedFiles =
        mapOf(
            Cue.ROUND_START to "round_start.wav",
            Cue.ROUND_END to "round_end.wav",
            Cue.WORK_WARNING to "work_warning.wav",
            Cue.REST_WARNING to "rest_warning.wav",
            Cue.COUNTDOWN_TICK to "countdown_tick.wav",
            Cue.WORKOUT_COMPLETE to "workout_complete.wav",
        )

    private fun parse(file: File): Wav {
        val buf = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(ByteArray(4).also { buf.get(it) }))
        buf.getInt()
        assertEquals("WAVE", String(ByteArray(4).also { buf.get(it) }))
        var channels = 0
        var rate = 0
        var bits = 0
        while (buf.remaining() >= 8) {
            val id = String(ByteArray(4).also { buf.get(it) })
            val size = buf.getInt()
            when (id) {
                "fmt " -> {
                    assertEquals("PCM only", 1, buf.getShort().toInt())
                    channels = buf.getShort().toInt()
                    rate = buf.getInt()
                    buf.position(buf.position() + 6)
                    bits = buf.getShort().toInt()
                    buf.position(buf.position() + size - 16)
                }
                "data" -> {
                    val samples = buf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    var peak = 0
                    val count = size / 2
                    for (i in 0 until count) peak = maxOf(peak, abs(samples.get(i).toInt()))
                    return Wav(channels, rate, bits, peak, count.toLong() / channels * 1_000 / rate)
                }
                else -> buf.position(buf.position() + size)
            }
        }
        error("no data chunk in ${file.name}")
    }

    @Test
    fun `every cue has exactly one wav file and nothing else is left in res raw`() {
        assertEquals(Cue.entries.toSet(), expectedFiles.keys)
        assertEquals(
            expectedFiles.values.sorted(),
            rawDir
                .listFiles()
                .orEmpty()
                .map { it.name }
                .sorted(),
        )
    }

    @Test
    fun `cue assets are mono 16 bit 44_1 kHz, under 3 seconds and not clipped`() {
        expectedFiles.values.forEach { name ->
            val wav = parse(File(rawDir, name))
            assertEquals("$name channels", 1, wav.channels)
            assertEquals("$name bits", 16, wav.bitsPerSample)
            assertEquals("$name rate", 44_100, wav.sampleRate)
            assertTrue("$name too long: ${wav.durationMs} ms", wav.durationMs in 1..MAX_CUE_MS)
            assertTrue("$name clipped (peak ${wav.peak})", wav.peak in 1..MAX_PEAK)
        }
    }

    @Test
    fun `no cue is longer than the longest ducking hold the music controller can cover`() {
        // Round and warning cues duck for DUCK_HOLD_MS; the workout complete cue is the one allowed to be
        // longer (it plays when the workout is over and does not duck).
        expectedFiles
            .filterKeys { it != Cue.WORKOUT_COMPLETE }
            .forEach { (_, name) ->
                val wav = parse(File(rawDir, name))
                assertTrue("$name ${wav.durationMs} ms exceeds the duck hold", wav.durationMs <= DUCK_HOLD_MS)
            }
    }

    private companion object {
        const val MAX_CUE_MS = 3_000L

        // -0.5 dBFS = 32768 * 10^(-0.5/20)
        const val MAX_PEAK = 30_900
    }
}
