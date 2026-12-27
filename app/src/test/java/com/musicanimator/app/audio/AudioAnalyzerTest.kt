package com.musicanimator.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class AudioAnalyzerTest {
    private val rate = 48000

    /** Passa um sinal pelo analisador a 60 fotogramas por segundo. */
    private fun run(seconds: Float, eightBit: Boolean = false, signal: (Double) -> Double): List<AudioFrame> {
        val analyzer = AudioAnalyzer(rate)
        return List((seconds * 60).toInt()) { f ->
            val start = f / 60.0
            val window = FloatArray(AudioAnalyzer.WINDOW) {
                val v = signal(start + it / rate.toDouble()).coerceIn(-1.0, 1.0)
                if (eightBit) (v * 127).roundToInt() / 128f else v.toFloat()
            }
            analyzer.process(window, 1_000_000_000L + (start * 1e9).toLong())
        }
    }

    private fun sine(hz: Double, t: Double) = sin(2 * PI * hz * t)

    @Test
    fun fftFindsSineWithUnitGain() {
        val mags = FloatArray(512)
        Fft(1024).magnitudes(FloatArray(1024) { sin(2 * PI * 64 * it / 1024).toFloat() }, mags)
        assertEquals(64, mags.indices.maxBy { mags[it] })
        assertEquals(1f, mags[64], 0.01f)
        assertEquals(0f, mags[200], 0.001f)
    }

    @Test
    fun lowAndHighTonesLightDifferentBands() {
        val low = run(1f) { sine(80.0, it) * 0.5 }.last()
        val high = run(1f) { sine(8000.0, it) * 0.5 }.last()
        val lowBand = low.bands.indices.maxBy { low.bands[it] }
        val highBand = high.bands.indices.maxBy { high.bands[it] }
        assertTrue("80 Hz na banda $lowBand", lowBand in 3..8)
        assertTrue("8 kHz na banda $highBand", highBand in 41..43)
        assertTrue("grave: ${low.bass} / ${low.treble}", low.bass > 0.5f && low.treble < 0.1f)
        assertTrue("agudo: ${high.bass} / ${high.treble}", high.treble > 0.05f && high.bass < 0.01f)
    }

    @Test
    fun silenceIsFlatAndHasNoBeats() {
        val last = run(2f) { 0.0 }.last()
        assertTrue(last.silent)
        assertEquals(0, last.beats)
        assertEquals(0f, last.bands.max(), 0f)
    }

    @Test
    fun quietAndLoudMusicReachSimilarHeight() {
        val loud = run(6f) { sine(440.0, it) * 0.8 }.last().bands.max()
        val quiet = run(6f) { sine(440.0, it) * 0.03 }.last().bands.max()
        assertEquals(loud, quiet, 0.1f)
    }

    @Test
    fun countsKicksInAMix() {
        for (bpm in listOf(90, 120, 150)) {
            for (eightBit in listOf(false, true)) {
                val period = 60.0 / bpm
                val noise = Random(1)
                val beats = run(10f, eightBit) { t ->
                    val since = t % period
                    0.7 * exp(-since * 14) * sine(60.0, since) +
                        0.12 * sine(330.0, t) + 0.1 * sine(110.0, t) + 0.05 * (noise.nextDouble() - 0.5)
                }.last().beats
                val expected = 10 / period
                assertEquals("bpm=$bpm 8bit=$eightBit", expected, beats.toDouble(), 2.0)
            }
        }
    }

    @Test
    fun steadyBassIsNotABeat() {
        assertTrue(run(5f) { sine(70.0, it) * 0.6 }.last().beats <= 1)
    }
}
