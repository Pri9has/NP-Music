package com.resono.player

import com.resono.player.audio.dsp.AudioClock
import com.resono.player.audio.dsp.SpectrumAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumAnalyzerTest {
    private val rate = 44_100

    private fun analyzerFed(freq: Double, seconds: Double, amplitude: Double = 0.5): SpectrumAnalyzer {
        val a = SpectrumAnalyzer()
        a.configure(rate)
        a.anchor(0L)
        val n = (rate * seconds).toInt()
        for (i in 0 until n) a.feed(amplitude * sin(2 * PI * freq * i / rate))
        return a
    }

    private fun levelsAtEnd(a: SpectrumAnalyzer, seconds: Double): FloatArray {
        val out = FloatArray(SpectrumAnalyzer.BANDS + 1)
        assertTrue(a.levelsAt((seconds * 1_000_000).toLong(), out))
        return out
    }

    @Test
    fun bassToneLightsOnlyTheBassBand() {
        val levels = levelsAtEnd(analyzerFed(60.0, 1.0), 1.0)
        assertTrue("bass ${levels[0]}", levels[0] > 0.8f)
        for (b in 2 until SpectrumAnalyzer.BANDS) assertTrue("band $b ${levels[b]}", levels[b] < 0.1f)
        assertTrue("loudness ${levels[5]}", levels[5] > 0.5f)
    }

    @Test
    fun eachToneLandsInItsBand() {
        val tones = doubleArrayOf(70.0, 250.0, 900.0, 3_000.0, 9_000.0)
        tones.forEachIndexed { band, freq ->
            val levels = levelsAtEnd(analyzerFed(freq, 1.0), 1.0)
            val loudest = (0 until SpectrumAnalyzer.BANDS).maxBy { levels[it] }
            assertEquals("$freq Hz", band, loudest)
        }
    }

    @Test
    fun silenceIsZero() {
        val levels = levelsAtEnd(analyzerFed(1_000.0, 1.0, amplitude = 0.0), 1.0)
        levels.forEach { assertEquals(0f, it, 0f) }
    }

    @Test
    fun framesAreStampedWithPresentationTime() {
        val a = SpectrumAnalyzer()
        a.configure(rate)
        a.anchor(5_000_000L) // stream starts at 5 s
        repeat(rate) { a.feed(0.5 * sin(2 * PI * 440.0 * it / rate)) }
        val out = FloatArray(SpectrumAnalyzer.BANDS + 1)
        assertFalse("nothing before the stream", a.levelsAt(4_900_000L, out))
        assertTrue(a.levelsAt(5_900_000L, out))
        // Too far past the newest frame counts as stale (e.g. paused / buffering).
        assertFalse(a.levelsAt(7_000_000L, out))
    }

    @Test
    fun resetDropsOldFrames() {
        val a = analyzerFed(440.0, 0.5)
        a.reset()
        assertFalse(a.levelsAt(400_000L, FloatArray(SpectrumAnalyzer.BANDS + 1)))
    }

    @Test
    fun clockExtrapolatesBrieflyAndScalesWithSpeed() {
        val clock = AudioClock()
        assertEquals(AudioClock.UNSET, clock.estimatePlayingUs(0L, 1f))
        clock.positionUs = 1_000_000L
        clock.positionNanos = 0L
        assertEquals(1_100_000L, clock.estimatePlayingUs(100_000_000L, 1f))
        assertEquals(1_200_000L, clock.estimatePlayingUs(100_000_000L, 2f))
        assertEquals(1_250_000L, clock.estimatePlayingUs(5_000_000_000L, 1f)) // capped
    }

    @Test
    fun fftFindsTheRightBin() {
        val n = 1024
        val re = DoubleArray(n) { sin(2 * PI * 37 * it / n) }
        val im = DoubleArray(n)
        SpectrumAnalyzer.fft(re, im)
        val peak = (1 until n / 2).maxBy { re[it] * re[it] + im[it] * im[it] }
        assertEquals(37, peak)
    }
}
