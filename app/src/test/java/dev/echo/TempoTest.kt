package dev.echo

import dev.echo.data.local.Excerpt
import dev.echo.data.local.Tempo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class TempoTest {
    /** A metronome: short decaying 1.5 kHz blips at [bpm], for [seconds] at [rate] Hz. */
    private fun clicks(bpm: Double, rate: Int = Tempo.RATE, seconds: Int = 12, level: Float = .8f) =
        FloatArray(rate * seconds).also { out ->
            val interval = rate * 60.0 / bpm
            val length = rate / 60
            var beat = 0.0
            while (beat < out.size) {
                val start = beat.roundToInt()
                for (i in 0 until length) {
                    if (start + i >= out.size) break
                    out[start + i] +=
                        level * exp(-i * 6f / length) * sin(2 * PI * 1500 * i / rate).toFloat()
                }
                beat += interval
            }
        }

    @Test
    fun clickTracksAreDetectedWithinTwoBpm() {
        for (bpm in listOf(90.0, 120.0, 128.0, 150.0)) {
            val found = Tempo.analyze(clicks(bpm), Tempo.RATE).bpm
            assertNotNull("no tempo for $bpm", found)
            assertEquals("tempo for $bpm", bpm, found!!.toDouble(), 2.0)
        }
    }

    @Test
    fun higherRatesAreDownsampledFirst() {
        val stereo = clicks(128.0, rate = 44100, seconds = 10)
        val interleaved = FloatArray(stereo.size * 2) { stereo[it / 2] }
        val mono = Tempo.mono(interleaved, 2)
        assertEquals(stereo.size, mono.size)
        assertEquals(128.0, Tempo.analyze(mono, 44100).bpm!!.toDouble(), 2.0)
    }

    @Test
    fun silenceHasNoTempo() {
        val pulse = Tempo.analyze(FloatArray(Tempo.RATE * 10), Tempo.RATE)
        assertNull(pulse.bpm)
        assertEquals(0f, pulse.energy)
    }

    @Test
    fun loudSignalsHaveMoreEnergy() {
        fun tone(level: Float) =
            FloatArray(Tempo.RATE * 2) { level * sin(2 * PI * 220 * it / Tempo.RATE).toFloat() }
        val loud = Tempo.analyze(tone(.5f), Tempo.RATE).energy
        val quiet = Tempo.analyze(tone(.03f), Tempo.RATE).energy
        assertTrue("loud $loud quiet $quiet", loud > quiet)
        assertTrue(loud in 0f..1f && quiet in 0f..1f)
    }

    @Test
    fun foldsIntoRange() {
        val fps = Tempo.frameRate(Tempo.RATE)
        // An envelope pulsing at 190 BPM folds down to 95.
        val period = 60f * fps / 190f
        val envelope = FloatArray(2000) { if ((it % period) < 1f) 1f else 0f }
        assertEquals(95.0, Tempo.bpm(envelope, fps)!!.toDouble(), 2.0)
    }

    @Test
    fun excerptKeepsTheWindowAsReducedMono() {
        // Two seconds of 16-bit stereo at 44.1 kHz: left 0.5, right -0.25. Keep 0.5 s .. 1.5 s.
        val rate = 44100
        val pcm = ByteBuffer.allocate(rate * 2 * 2 * 2).order(ByteOrder.nativeOrder())
        repeat(rate * 2) {
            pcm.putShort(16384)
            pcm.putShort(-8192)
        }
        pcm.flip()
        val excerpt = Excerpt(500_000, 1_500_000)
        excerpt.accept(pcm, 0, rate, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        assertEquals(11025, excerpt.rate)
        assertTrue(excerpt.full)
        val out = excerpt.pcm()
        assertEquals(11025, out.size)
        assertEquals(.125f, out[0], 1e-4f)
    }
}
