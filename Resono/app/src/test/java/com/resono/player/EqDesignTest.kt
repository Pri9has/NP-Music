package com.resono.player

import com.resono.player.audio.dsp.BiquadCoefficients
import com.resono.player.audio.dsp.DspParams
import com.resono.player.audio.dsp.EqDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EqDesignTest {

    private fun params(
        gains: FloatArray = FloatArray(EqDesign.BAND_COUNT),
        preamp: Float = 0f,
        bass: Float = 0f,
        treble: Float = 0f,
        enabled: Boolean = true,
    ) = DspParams(enabled, gains, preamp, bass, treble, 0f, 1f, false)

    @Test
    fun peakingFilterHitsTargetGainAtCentre() {
        listOf(-12.0, -3.0, 4.5, 12.0).forEach { gain ->
            val f = BiquadCoefficients.peaking(48_000.0, 1_000.0, EqDesign.BAND_Q, gain)
            assertEquals(gain, f.magnitudeDb(1_000.0, 48_000.0), 1e-6)
        }
    }

    @Test
    fun shelvesReachFullGainAndAreHalfwayAtCorner() {
        val low = BiquadCoefficients.lowShelf(44_100.0, EqDesign.BASS_SHELF_HZ, 6.0)
        assertEquals(6.0, low.magnitudeDb(20.0, 44_100.0), 0.05)
        assertEquals(3.0, low.magnitudeDb(EqDesign.BASS_SHELF_HZ, 44_100.0), 1e-6)
        assertTrue(abs(low.magnitudeDb(5_000.0, 44_100.0)) < 0.01)

        val high = BiquadCoefficients.highShelf(44_100.0, EqDesign.TREBLE_SHELF_HZ, 6.0)
        assertEquals(3.0, high.magnitudeDb(EqDesign.TREBLE_SHELF_HZ, 44_100.0), 1e-6)
        assertTrue(abs(high.magnitudeDb(200.0, 44_100.0)) < 0.01)
    }

    @Test
    fun flatSettingsAreNeutralAndProduceNoFilters() {
        val flat = params()
        assertTrue(flat.isNeutral)
        assertTrue(EqDesign.design(flat, 44_100).isEmpty())
        EqDesign.response(flat, doubleArrayOf(31.0, 1_000.0, 16_000.0)).forEach { assertEquals(0.0, it, 1e-9) }
    }

    @Test
    fun disabledEqIsNeutralEvenWithGains() {
        val gains = FloatArray(EqDesign.BAND_COUNT) { 6f }
        assertTrue(params(gains = gains, enabled = false).isNeutral)
    }

    @Test
    fun slotsKeepFixedLayoutAndSkipBandsAboveNyquist() {
        val gains = FloatArray(EqDesign.BAND_COUNT) { 3f }
        val slots = EqDesign.designSlots(params(gains = gains), 22_050)
        assertEquals(EqDesign.SLOT_COUNT, slots.size)
        // 16 kHz is above 0.45 × 22.05 kHz, so that slot stays identity.
        assertTrue(slots[EqDesign.BAND_COUNT - 1] === BiquadCoefficients.IDENTITY)
        assertTrue(slots[0] !== BiquadCoefficients.IDENTITY)
    }

    @Test
    fun responseIncludesPreamp() {
        val r = EqDesign.response(params(preamp = -4f), doubleArrayOf(1_000.0))
        assertEquals(-4.0, r[0], 1e-9)
    }

    @Test
    fun allFiltersAreStableAcrossRatesAndGains() {
        listOf(44_100, 48_000, 96_000, 192_000).forEach { rate ->
            listOf(-12f, 12f).forEach { gain ->
                val p = params(gains = FloatArray(EqDesign.BAND_COUNT) { gain }, bass = gain, treble = gain)
                EqDesign.design(p, rate).forEach { c ->
                    // Biquad is stable when both poles lie inside the unit circle.
                    assertTrue(abs(c.a2) < 1.0)
                    assertTrue(abs(c.a1) < 1.0 + c.a2)
                }
            }
        }
    }
}
