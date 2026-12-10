package com.resono.player.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalised biquad coefficients (a0 = 1), designed with the RBJ Audio EQ Cookbook
 * formulas. Pure Kotlin so the same maths drives both the audio thread and the
 * response curve drawn in the equaliser screen.
 */
class BiquadCoefficients(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    /** Magnitude response in dB at [frequency] Hz for a stream at [sampleRate] Hz. */
    fun magnitudeDb(frequency: Double, sampleRate: Double): Double {
        val w = 2.0 * PI * frequency / sampleRate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2.0 * w)
        val s2 = sin(2.0 * w)
        val numRe = b0 + b1 * c1 + b2 * c2
        val numIm = -(b1 * s1 + b2 * s2)
        val denRe = 1.0 + a1 * c1 + a2 * c2
        val denIm = -(a1 * s1 + a2 * s2)
        val mag2 = (numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm)
        return 10.0 * log10(mag2)
    }

    companion object {
        val IDENTITY = BiquadCoefficients(1.0, 0.0, 0.0, 0.0, 0.0)

        fun peaking(sampleRate: Double, frequency: Double, q: Double, gainDb: Double): BiquadCoefficients {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * frequency / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW = cos(w0)
            val a0 = 1.0 + alpha / a
            return BiquadCoefficients(
                b0 = (1.0 + alpha * a) / a0,
                b1 = (-2.0 * cosW) / a0,
                b2 = (1.0 - alpha * a) / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha / a) / a0,
            )
        }

        /** Shelf Q of 1/√2: the RBJ slope S = 1, the gentlest shelf without overshoot. */
        const val SHELF_Q = 0.7071067811865476

        /** Low shelf; [q] sets the slope (larger is steeper and adds a little overshoot). */
        fun lowShelf(sampleRate: Double, frequency: Double, gainDb: Double, q: Double = SHELF_Q): BiquadCoefficients {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val sqrtA2 = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1) + (a - 1) * cosW + sqrtA2
            return BiquadCoefficients(
                b0 = a * ((a + 1) - (a - 1) * cosW + sqrtA2) / a0,
                b1 = 2 * a * ((a - 1) - (a + 1) * cosW) / a0,
                b2 = a * ((a + 1) - (a - 1) * cosW - sqrtA2) / a0,
                a1 = -2 * ((a - 1) + (a + 1) * cosW) / a0,
                a2 = ((a + 1) + (a - 1) * cosW - sqrtA2) / a0,
            )
        }

        /** High shelf; [q] sets the slope. */
        fun highShelf(sampleRate: Double, frequency: Double, gainDb: Double, q: Double = SHELF_Q): BiquadCoefficients {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val sqrtA2 = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1) - (a - 1) * cosW + sqrtA2
            return BiquadCoefficients(
                b0 = a * ((a + 1) + (a - 1) * cosW + sqrtA2) / a0,
                b1 = -2 * a * ((a - 1) + (a + 1) * cosW) / a0,
                b2 = a * ((a + 1) + (a - 1) * cosW - sqrtA2) / a0,
                a1 = 2 * ((a - 1) - (a + 1) * cosW) / a0,
                a2 = ((a + 1) - (a - 1) * cosW - sqrtA2) / a0,
            )
        }

        /** Low cut (high-pass, 12 dB/octave). Q = 1/√2 is Butterworth: −3 dB at [frequency], no bump. */
        fun highPass(sampleRate: Double, frequency: Double, q: Double): BiquadCoefficients {
            val w0 = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            return BiquadCoefficients(
                b0 = (1.0 + cosW) / 2.0 / a0,
                b1 = -(1.0 + cosW) / a0,
                b2 = (1.0 + cosW) / 2.0 / a0,
                a1 = -2.0 * cosW / a0,
                a2 = (1.0 - alpha) / a0,
            )
        }

        /** High cut (low-pass, 12 dB/octave). */
        fun lowPass(sampleRate: Double, frequency: Double, q: Double): BiquadCoefficients {
            val w0 = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            return BiquadCoefficients(
                b0 = (1.0 - cosW) / 2.0 / a0,
                b1 = (1.0 - cosW) / a0,
                b2 = (1.0 - cosW) / 2.0 / a0,
                a1 = -2.0 * cosW / a0,
                a2 = (1.0 - alpha) / a0,
            )
        }
    }
}

/** Immutable snapshot of every DSP control; swapped atomically into the audio thread. */
class DspParams(
    val enabled: Boolean,
    val bandGainsDb: FloatArray,
    val preampDb: Float,
    val bassDb: Float,
    val trebleDb: Float,
    /** -1 = full left, 0 = centre, +1 = full right. */
    val balance: Float,
    /** 0 = mono image, 1 = original, 2 = extra wide (mid/side processing). */
    val stereoWidth: Float,
    val mono: Boolean,
    /** Which equalizer shapes the sound: the 10 graphic bands or the parametric bands. */
    val eqMode: EqMode = EqMode.GRAPHIC,
    val parametric: List<ParametricBand> = emptyList(),
    val compressor: CompressorParams = CompressorParams(),
    val reverb: ReverbParams = ReverbParams(),
) {
    /** True when the active equalizer leaves the sound unchanged. */
    val eqIsFlat: Boolean
        get() = when (eqMode) {
            EqMode.GRAPHIC -> bandGainsDb.all { abs(it) < MIN_GAIN_DB }
            EqMode.PARAMETRIC -> parametric.none { it.isEffective }
        }

    val isNeutral: Boolean
        get() = !enabled || (
            eqIsFlat &&
                !compressor.enabled &&
                !reverb.isAudible &&
                abs(preampDb) < MIN_GAIN_DB &&
                abs(bassDb) < MIN_GAIN_DB &&
                abs(trebleDb) < MIN_GAIN_DB &&
                abs(balance) < 0.005f &&
                abs(stereoWidth - 1f) < 0.005f &&
                !mono
            )

    companion object {
        const val MIN_GAIN_DB = 0.05f
        val FLAT = DspParams(true, FloatArray(EqDesign.BAND_COUNT), 0f, 0f, 0f, 0f, 1f, false)
    }
}

object EqDesign {
    val BAND_FREQUENCIES = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    const val BAND_COUNT = 10

    /** Octave-wide bands (Q ≈ √2), the classic graphic-EQ shape. */
    const val BAND_Q = 1.41
    const val BASS_SHELF_HZ = 120.0
    const val TREBLE_SHELF_HZ = 6000.0
    const val MAX_GAIN_DB = 12f

    /** Index of the first parametric band's slot (after the graphic bands and the two tone shelves). */
    const val PARAMETRIC_SLOT = BAND_COUNT + 2

    /**
     * Number of filter slots: ten graphic bands, bass and treble shelves, then the
     * parametric bands. Only one equalizer is active at a time; the other's slots are
     * identity filters, which the audio thread skips.
     */
    const val SLOT_COUNT = PARAMETRIC_SLOT + ParametricEq.MAX_BANDS

    /**
     * One filter per slot, with [BiquadCoefficients.IDENTITY] for inactive slots.
     * A fixed slot layout lets the audio thread keep filter state across control
     * changes, so moving a slider never resets the filters (no clicks).
     * Bands above 0.45·fs are left as identity.
     */
    fun designSlots(params: DspParams, sampleRate: Int): Array<BiquadCoefficients> {
        val slots = Array(SLOT_COUNT) { BiquadCoefficients.IDENTITY }
        if (!params.enabled || sampleRate <= 0) return slots
        val fs = sampleRate.toDouble()
        val nyquistGuard = fs * 0.45
        if (params.eqMode == EqMode.GRAPHIC) {
            for (i in 0 until BAND_COUNT) {
                val gain = params.bandGainsDb.getOrNull(i) ?: 0f
                val f = BAND_FREQUENCIES[i]
                if (abs(gain) >= DspParams.MIN_GAIN_DB && f < nyquistGuard) {
                    slots[i] = BiquadCoefficients.peaking(fs, f, BAND_Q, gain.toDouble())
                }
            }
        } else {
            params.parametric.take(ParametricEq.MAX_BANDS).forEachIndexed { i, band ->
                ParametricEq.design(band, fs)?.let { slots[PARAMETRIC_SLOT + i] = it }
            }
        }
        if (abs(params.bassDb) >= DspParams.MIN_GAIN_DB) {
            slots[BAND_COUNT] = BiquadCoefficients.lowShelf(fs, BASS_SHELF_HZ, params.bassDb.toDouble())
        }
        if (abs(params.trebleDb) >= DspParams.MIN_GAIN_DB && TREBLE_SHELF_HZ < nyquistGuard) {
            slots[BAND_COUNT + 1] = BiquadCoefficients.highShelf(fs, TREBLE_SHELF_HZ, params.trebleDb.toDouble())
        }
        return slots
    }

    /** Only the active filters for [params] at [sampleRate]. */
    fun design(params: DspParams, sampleRate: Int): List<BiquadCoefficients> =
        designSlots(params, sampleRate).filter { it !== BiquadCoefficients.IDENTITY }

    /** Overall response (including preamp) at each of [frequencies], in dB. */
    fun response(params: DspParams, frequencies: DoubleArray, sampleRate: Int = 48_000): DoubleArray {
        if (!params.enabled) return DoubleArray(frequencies.size)
        val filters = design(params, sampleRate)
        val fs = sampleRate.toDouble()
        return DoubleArray(frequencies.size) { i ->
            params.preampDb + filters.sumOf { it.magnitudeDb(frequencies[i], fs) }
        }
    }
}
