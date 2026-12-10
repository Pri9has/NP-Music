package com.resono.player

import com.resono.player.audio.dsp.BiquadCoefficients
import com.resono.player.audio.dsp.DspParams
import com.resono.player.audio.dsp.EqDesign
import com.resono.player.audio.dsp.EqMode
import com.resono.player.audio.dsp.FilterType
import com.resono.player.audio.dsp.ParametricBand
import com.resono.player.audio.dsp.ParametricEq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ParametricEqTest {

    private val fs = 48_000.0

    private fun params(bands: List<ParametricBand>, graphic: FloatArray = FloatArray(EqDesign.BAND_COUNT)) =
        DspParams(true, graphic, 0f, 0f, 0f, 0f, 1f, false, eqMode = EqMode.PARAMETRIC, parametric = bands)

    @Test
    fun bellHitsItsGainAtTheCentreFrequency() {
        listOf(-15f, -4f, 6f, 15f).forEach { gain ->
            val c = ParametricEq.design(ParametricBand(FilterType.BELL, 2_500f, gain, 2f), fs)!!
            assertEquals(gain.toDouble(), c.magnitudeDb(2_500.0, fs), 1e-6)
        }
    }

    @Test
    fun narrowerQAffectsLessOfTheSpectrum() {
        val wide = ParametricEq.design(ParametricBand(FilterType.BELL, 1_000f, 6f, 0.5f), fs)!!
        val narrow = ParametricEq.design(ParametricBand(FilterType.BELL, 1_000f, 6f, 6f), fs)!!
        assertTrue(wide.magnitudeDb(500.0, fs) > narrow.magnitudeDb(500.0, fs) + 2.0)
    }

    @Test
    fun lowCutIsButterworthAtDefaultQ() {
        val c = ParametricEq.design(ParametricBand(FilterType.LOW_CUT, 100f, 0f, 0.7071f), fs)!!
        assertEquals(-3.01, c.magnitudeDb(100.0, fs), 0.05)
        // Butterworth: |H|² = r⁴ / (1 + r⁴) with r = f / fc, so −12.3 dB an octave down and
        // −24.1 dB two octaves down (the 12 dB/octave slope).
        assertEquals(-12.30, c.magnitudeDb(50.0, fs), 0.1)
        assertEquals(-24.10, c.magnitudeDb(25.0, fs), 0.1)
        assertTrue(abs(c.magnitudeDb(5_000.0, fs)) < 0.01)
    }

    @Test
    fun highCutRollsOffTheTop() {
        val c = ParametricEq.design(ParametricBand(FilterType.HIGH_CUT, 8_000f, 0f, 0.7071f), fs)!!
        assertEquals(-3.01, c.magnitudeDb(8_000.0, fs), 0.05)
        assertTrue(c.magnitudeDb(16_000.0, fs) < -10.0)
        assertTrue(abs(c.magnitudeDb(200.0, fs)) < 0.01)
    }

    @Test
    fun shelvesReachTheirGainAndUseQ() {
        val low = ParametricEq.design(ParametricBand(FilterType.LOW_SHELF, 150f, 6f, 0.7071f), fs)!!
        assertEquals(6.0, low.magnitudeDb(20.0, fs), 0.1)
        assertEquals(3.0, low.magnitudeDb(150.0, fs), 1e-6)
        val default = BiquadCoefficients.lowShelf(fs, 150.0, 6.0)
        assertEquals(default.magnitudeDb(400.0, fs), low.magnitudeDb(400.0, fs), 1e-3)
    }

    @Test
    fun flatOrDisabledBandsDoNothingButCutsAlwaysDo() {
        assertNull(ParametricEq.design(ParametricBand(FilterType.BELL, 1_000f, 0f, 1f), fs))
        assertNull(ParametricEq.design(ParametricBand(FilterType.BELL, 1_000f, 6f, 1f, enabled = false), fs))
        assertTrue(ParametricBand(FilterType.LOW_CUT, 40f, 0f, 0.71f).isEffective)
        assertTrue(params(ParametricEq.DEFAULT_BANDS).eqIsFlat)
        assertFalse(params(listOf(ParametricBand(FilterType.LOW_CUT, 40f, 0f, 0.71f))).eqIsFlat)
    }

    @Test
    fun parametricModeIgnoresTheGraphicFadersAndViceVersa() {
        val graphic = FloatArray(EqDesign.BAND_COUNT) { 6f }
        val p = params(listOf(ParametricBand(FilterType.BELL, 1_000f, 3f, 1f)), graphic)
        val slots = EqDesign.designSlots(p, 48_000)
        assertEquals(EqDesign.SLOT_COUNT, slots.size)
        for (i in 0 until EqDesign.BAND_COUNT) assertTrue(slots[i] === BiquadCoefficients.IDENTITY)
        assertTrue(slots[EqDesign.PARAMETRIC_SLOT] !== BiquadCoefficients.IDENTITY)
        assertEquals(3.0, EqDesign.response(p, doubleArrayOf(1_000.0))[0], 1e-6)

        val asGraphic = DspParams(true, graphic, 0f, 0f, 0f, 0f, 1f, false, parametric = p.parametric)
        val graphicSlots = EqDesign.designSlots(asGraphic, 48_000)
        assertTrue(graphicSlots[EqDesign.PARAMETRIC_SLOT] === BiquadCoefficients.IDENTITY)
        assertTrue(graphicSlots[0] !== BiquadCoefficients.IDENTITY)
    }

    @Test
    fun bandsBeyondTheLimitAreIgnored() {
        val many = List(12) { ParametricBand(FilterType.BELL, 100f + it * 500f, 2f, 1f) }
        val slots = EqDesign.designSlots(params(many), 48_000)
        assertEquals(ParametricEq.MAX_BANDS, slots.count { it !== BiquadCoefficients.IDENTITY })
    }

    @Test
    fun everyDesignIsStableAcrossRatesAndExtremes() {
        val types = FilterType.entries
        listOf(44_100, 48_000, 96_000, 192_000).forEach { rate ->
            types.forEach { type ->
                listOf(20f, 1_000f, 20_000f).forEach { f ->
                    listOf(ParametricEq.MIN_Q, 1f, ParametricEq.MAX_Q).forEach { q ->
                        listOf(-15f, 15f).forEach { g ->
                            val c = ParametricEq.design(ParametricBand(type, f, g, q), rate.toDouble()) ?: return@forEach
                            assertTrue("$type $f $q $g @ $rate", abs(c.a2) < 1.0 && abs(c.a1) < 1.0 + c.a2)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun encodingRoundTripsAndToleratesBadInput() {
        val bands = listOf(
            ParametricBand(FilterType.LOW_CUT, 32.5f, 0f, 0.71f),
            ParametricBand(FilterType.BELL, 2_000f, -3.5f, 2.4f, enabled = false),
            ParametricBand(FilterType.HIGH_SHELF, 12_000f, 4f, 0.71f),
        )
        val decoded = ParametricEq.decode(ParametricEq.encode(bands))!!
        assertEquals(bands.size, decoded.size)
        bands.zip(decoded).forEach { (a, b) ->
            assertEquals(a.type, b.type)
            assertEquals(a.frequency, b.frequency, 0.01f)
            assertEquals(a.gainDb, b.gainDb, 0.01f)
            assertEquals(a.q, b.q, 0.001f)
            assertEquals(a.enabled, b.enabled)
        }
        assertNull(ParametricEq.decode(null))
        assertEquals(emptyList<ParametricBand>(), ParametricEq.decode(""))
        // Garbage parts are skipped, out-of-range values clamped.
        val messy = ParametricEq.decode("BELL,1000,3,1,1;nonsense;HIGH_CUT,99999,0,50,1")!!
        assertEquals(2, messy.size)
        assertEquals(ParametricEq.MAX_FREQ, messy[1].frequency)
        assertEquals(ParametricEq.MAX_Q, messy[1].q)
    }

    @Test
    fun presetsKeepTheirBoostsAwayFromClipping() {
        val freqs = DoubleArray(200) { 20.0 * Math.pow(1000.0, it / 199.0) }
        ParametricEq.presets.forEach { preset ->
            val p = DspParams(true, FloatArray(EqDesign.BAND_COUNT), preset.preampDb, 0f, 0f, 0f, 1f, false, EqMode.PARAMETRIC, preset.bands)
            val peak = EqDesign.response(p, freqs).max()
            assertTrue("${preset.name} peaks at $peak dB", peak <= 1.0)
            assertTrue(preset.bands.size <= ParametricEq.MAX_BANDS)
        }
    }

    @Test
    fun bandwidthAndFormatting() {
        assertEquals(1f, ParametricEq.octavesForQ(1.414f), 0.01f)
        assertEquals("80 Hz", ParametricEq.formatFrequency(80f))
        assertEquals("1.25 kHz", ParametricEq.formatFrequency(1_250f))
        assertEquals("2 kHz", ParametricEq.formatFrequency(2_000f))
        assertEquals("12.5 kHz", ParametricEq.formatFrequency(12_500f))
        assertEquals("1.2k", ParametricEq.shortFrequency(1_200f))
        assertEquals("10k", ParametricEq.shortFrequency(10_000f))
        assertEquals(2_000f, ParametricEq.shift(1_000f, 1f), 0.01f)
    }
}
