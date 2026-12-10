package com.resono.player

import com.resono.player.audio.dsp.Compressor
import com.resono.player.audio.dsp.CompressorParams
import com.resono.player.audio.dsp.CompressorPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class CompressorTest {

    @Test
    fun staticCurveFollowsThresholdAndRatio() {
        // Hard knee: nothing below the threshold, 1/ratio of the overshoot above it.
        assertEquals(0.0, CompressorParams.gainChangeDb(-30.0, -20.0, 4.0, 0.0), 1e-9)
        assertEquals(-7.5, CompressorParams.gainChangeDb(-10.0, -20.0, 4.0, 0.0), 1e-9)
        assertEquals(0.0, CompressorParams.gainChangeDb(-10.0, -20.0, 1.0, 6.0), 1e-9)
    }

    @Test
    fun softKneeIsContinuousAndMonotonic() {
        val t = -20.0
        val k = 8.0
        var previousOut = Double.NEGATIVE_INFINITY
        var x = -40.0
        while (x <= 0.0) {
            val out = x + CompressorParams.gainChangeDb(x, t, 5.0, k)
            assertTrue("output must rise with input at $x", out >= previousOut - 1e-9)
            previousOut = out
            x += 0.05
        }
        // Joins the straight parts at the knee edges.
        assertEquals(0.0, CompressorParams.gainChangeDb(t - k / 2, t, 5.0, k), 1e-9)
        assertEquals((1.0 / 5 - 1) * (k / 2), CompressorParams.gainChangeDb(t + k / 2, t, 5.0, k), 1e-9)
        // At the threshold a soft knee already compresses a little.
        assertTrue(CompressorParams.gainChangeDb(t, t, 5.0, k) < 0.0)
    }

    @Test
    fun autoMakeupIsHalfTheFullScaleReduction() {
        assertEquals(6f, CompressorParams.autoMakeupDb(-18f, 3f), 1e-4f)
        assertEquals(0f, CompressorParams.autoMakeupDb(-18f, 1f), 1e-6f)
        assertEquals(0f, CompressorParams.autoMakeupDb(0f, 10f), 1e-6f)
    }

    private fun rmsDb(samples: DoubleArray): Double = 20 * log10(sqrt(samples.sumOf { it * it } / samples.size))

    /** A sine of [amplitude] through the compressor for [seconds]; returns the output. */
    private fun run(c: Compressor, amplitude: Double, seconds: Double, rate: Int = 48_000): DoubleArray {
        val n = (seconds * rate).toInt()
        val frame = DoubleArray(2)
        return DoubleArray(n) { i ->
            val v = amplitude * sin(2 * PI * 440 * i / rate)
            frame[0] = v
            frame[1] = v
            c.process(frame, 2)
            frame[0]
        }
    }

    @Test
    fun loudSignalsSettleToTheStaticCurve() {
        val c = Compressor()
        c.configure(48_000)
        c.setParams(CompressorParams(true, thresholdDb = -20f, ratio = 4f, attackMs = 5f, releaseMs = 100f, kneeDb = 0f, autoMakeup = false))
        val out = run(c, 10.0.pow(-6.0 / 20.0) * sqrt(2.0), 1.0) // −6 dBFS RMS sine, peaks at −3 dBFS
        val settled = out.copyOfRange(out.size - 9_600, out.size)
        val reduction = rmsDb(settled) - (-6.0)
        // Peaks at −3 dBFS are 17 dB over: −12.75 dB; the detector sees peaks, so the RMS drop matches.
        assertEquals(-12.75, reduction, 1.0)
    }

    @Test
    fun attackAndReleaseTimesAreHonoured() {
        val c = Compressor()
        c.configure(48_000)
        c.setParams(CompressorParams(true, thresholdDb = -30f, ratio = 10f, attackMs = 10f, releaseMs = 200f, kneeDb = 0f, autoMakeup = false))
        run(c, 0.9, 0.0105) // ~one attack time
        val afterAttack = c.currentGainChangeDb
        run(c, 0.9, 0.3)
        val settled = c.currentGainChangeDb
        // After one time constant, roughly 63 % of the way (the detector sees a sine, so allow room).
        assertTrue("attack too slow: $afterAttack vs $settled", afterAttack < settled * 0.45)
        assertTrue("attack too fast: $afterAttack vs $settled", afterAttack > settled * 0.9)

        run(c, 0.0001, 0.2) // one release time of near silence
        val afterRelease = c.currentGainChangeDb
        assertTrue(afterRelease > settled * 0.5 && afterRelease < settled * 0.25)
    }

    @Test
    fun switchingOffRecoversSmoothlyAndThenStops() {
        val c = Compressor()
        c.configure(48_000)
        val settings = CompressorParams(true, thresholdDb = -30f, ratio = 8f, attackMs = 1f, releaseMs = 50f)
        c.setParams(settings)
        run(c, 0.8, 0.2)
        assertTrue(c.isActive)
        // The switch keeps the other settings, so the gain recovers at the 50 ms release.
        c.setParams(settings.copy(enabled = false))
        val out = run(c, 0.8, 0.02)
        // No step: neighbouring samples never jump by more than a sine's own change plus a little.
        var maxStep = 0.0
        for (i in 1 until out.size) maxStep = maxOf(maxStep, abs(out[i] - out[i - 1]))
        assertTrue(maxStep < 0.08)
        run(c, 0.8, 1.0)
        assertFalse(c.isActive)
    }

    @Test
    fun quietSignalsPassUntouchedWithoutMakeup() {
        val c = Compressor()
        c.configure(44_100)
        c.setParams(CompressorParams(true, thresholdDb = -10f, ratio = 4f, kneeDb = 2f, autoMakeup = false))
        val frame = doubleArrayOf(0.05, -0.04)
        c.process(frame, 2)
        assertEquals(0.05, frame[0], 1e-12)
        assertEquals(-0.04, frame[1], 1e-12)
    }

    @Test
    fun presetsAreWithinRange() {
        CompressorPresets.all.forEach { preset ->
            assertEquals(preset.params, CompressorParams.clamp(preset.params))
            assertTrue(preset.params.enabled)
        }
    }
}
