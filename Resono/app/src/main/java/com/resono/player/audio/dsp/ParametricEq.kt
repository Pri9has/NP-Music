package com.resono.player.audio.dsp

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Which equalizer shapes the sound. */
enum class EqMode { GRAPHIC, PARAMETRIC }

/** Filter shapes a parametric band can take. */
enum class FilterType(val label: String, val hasGain: Boolean) {
    BELL("Bell", hasGain = true),
    LOW_SHELF("Low shelf", hasGain = true),
    HIGH_SHELF("High shelf", hasGain = true),
    LOW_CUT("Low cut", hasGain = false),
    HIGH_CUT("High cut", hasGain = false),
}

/** One parametric EQ band. Values are clamped to [ParametricEq]'s limits when designed. */
data class ParametricBand(
    val type: FilterType = FilterType.BELL,
    val frequency: Float = 1_000f,
    val gainDb: Float = 0f,
    val q: Float = 1f,
    val enabled: Boolean = true,
) {
    /** True when the band changes the sound (cuts always do; bells and shelves need some gain). */
    val isEffective: Boolean
        get() = enabled && (!type.hasGain || abs(gainDb) >= DspParams.MIN_GAIN_DB)
}

/** A named set of parametric bands with the preamp that keeps it clear of clipping. */
data class ParametricPreset(
    val name: String,
    val bands: List<ParametricBand>,
    val preampDb: Float = 0f,
)

/**
 * The parametric equalizer: limits, filter design, a compact text form for storage,
 * and built-in presets. Pure Kotlin, so the audio thread, the curve on screen and the
 * unit tests all use the same maths.
 */
object ParametricEq {
    const val MAX_BANDS = 8
    const val MIN_FREQ = 20f
    const val MAX_FREQ = 20_000f
    const val MAX_GAIN_DB = 15f
    const val MIN_Q = 0.3f
    const val MAX_Q = 12f
    const val CUSTOM = "Custom"

    /** Five neutral bands spread across the spectrum: a starting point for shaping. */
    val DEFAULT_BANDS = listOf(
        ParametricBand(FilterType.LOW_SHELF, 80f, 0f, 0.71f),
        ParametricBand(FilterType.BELL, 250f, 0f, 1f),
        ParametricBand(FilterType.BELL, 1_000f, 0f, 1f),
        ParametricBand(FilterType.BELL, 4_000f, 0f, 1f),
        ParametricBand(FilterType.HIGH_SHELF, 10_000f, 0f, 0.71f),
    )

    fun clamp(band: ParametricBand) = band.copy(
        frequency = band.frequency.coerceIn(MIN_FREQ, MAX_FREQ),
        gainDb = band.gainDb.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
        q = band.q.coerceIn(MIN_Q, MAX_Q),
    )

    /**
     * Coefficients for [band] at [sampleRate], or null when it leaves the sound
     * unchanged. Frequencies are kept below 0.45 × the sample rate so filters stay
     * well-behaved on 44.1 kHz streams.
     */
    fun design(band: ParametricBand, sampleRate: Double): BiquadCoefficients? {
        if (!band.isEffective || sampleRate <= 0) return null
        val b = clamp(band)
        val f = b.frequency.toDouble().coerceAtMost(sampleRate * 0.45)
        val q = b.q.toDouble()
        val gain = b.gainDb.toDouble()
        return when (b.type) {
            FilterType.BELL -> BiquadCoefficients.peaking(sampleRate, f, q, gain)
            // Shelves sound natural between Q 0.4 and 2; past that they ring.
            FilterType.LOW_SHELF -> BiquadCoefficients.lowShelf(sampleRate, f, gain, q.coerceIn(0.4, 2.0))
            FilterType.HIGH_SHELF -> BiquadCoefficients.highShelf(sampleRate, f, gain, q.coerceIn(0.4, 2.0))
            // Cuts: Q 0.5 (soft) to 4 (resonant); 0.71 is the classic Butterworth shape.
            FilterType.LOW_CUT -> BiquadCoefficients.highPass(sampleRate, f, q.coerceIn(0.5, 4.0))
            FilterType.HIGH_CUT -> {
                // A high cut at (or above) the top of the band does nothing audible.
                if (b.frequency >= sampleRate * 0.45) null else BiquadCoefficients.lowPass(sampleRate, f, q.coerceIn(0.5, 4.0))
            }
        }
    }

    /** One band's response in dB at each frequency (for drawing its own curve). */
    fun response(band: ParametricBand, frequencies: DoubleArray, sampleRate: Int = 48_000): DoubleArray {
        val c = design(band, sampleRate.toDouble()) ?: return DoubleArray(frequencies.size)
        val fs = sampleRate.toDouble()
        return DoubleArray(frequencies.size) { c.magnitudeDb(frequencies[it], fs) }
    }

    /** Bandwidth in octaves of a bell with this Q (the inverse of the usual Q formula). */
    fun octavesForQ(q: Float): Float {
        val qq = q.toDouble()
        val x = 1.0 / (2.0 * qq) + sqrt(1.0 / (4.0 * qq * qq) + 1.0)
        return (2.0 * ln(x) / ln(2.0)).toFloat()
    }

    /** A frequency moved by [octaves] (negative moves down), kept in range. */
    fun shift(frequency: Float, octaves: Float): Float =
        (frequency * 2.0.pow(octaves.toDouble()).toFloat()).coerceIn(MIN_FREQ, MAX_FREQ)

    fun formatFrequency(hz: Float): String = when {
        hz >= 10_000f -> trimmed(hz / 1000f, 1) + " kHz"
        hz >= 1_000f -> trimmed(hz / 1000f, 2) + " kHz"
        else -> "${hz.roundToInt()} Hz"
    }

    /** Short label for chips and nodes: "80", "1.2k", "10k". */
    fun shortFrequency(hz: Float): String = when {
        hz >= 10_000f -> trimmed(hz / 1000f, 0) + "k"
        hz >= 1_000f -> trimmed(hz / 1000f, 1) + "k"
        else -> hz.roundToInt().toString()
    }

    private fun trimmed(value: Float, decimals: Int): String {
        val text = String.format(Locale.US, "%.${decimals}f", value)
        return if ('.' in text) text.trimEnd('0').trimEnd('.') else text
    }

    // region Storage

    /** "TYPE,frequency,gain,q,enabled;…" — stable, readable and tolerant of bad input. */
    fun encode(bands: List<ParametricBand>): String = bands.joinToString(";") { b ->
        String.format(Locale.US, "%s,%.2f,%.2f,%.3f,%d", b.type.name, b.frequency, b.gainDb, b.q, if (b.enabled) 1 else 0)
    }

    fun decode(text: String?): List<ParametricBand>? {
        if (text == null) return null
        if (text.isBlank()) return emptyList()
        val bands = text.split(';').mapNotNull { part ->
            val f = part.split(',')
            if (f.size < 4) return@mapNotNull null
            val type = FilterType.entries.firstOrNull { it.name == f[0].trim() } ?: return@mapNotNull null
            val freq = f[1].trim().toFloatOrNull() ?: return@mapNotNull null
            val gain = f[2].trim().toFloatOrNull() ?: return@mapNotNull null
            val q = f[3].trim().toFloatOrNull() ?: return@mapNotNull null
            val enabled = f.getOrNull(4)?.trim() != "0"
            clamp(ParametricBand(type, freq, gain, q, enabled))
        }
        return bands.take(MAX_BANDS)
    }

    // endregion

    /**
     * Built-in presets, each a small, musical change rather than a dramatic one, with
     * a preamp that keeps its loudest boost clear of the limiter.
     */
    val presets: List<ParametricPreset> = listOf(
        ParametricPreset("Flat", DEFAULT_BANDS),
        ParametricPreset(
            "Warm",
            listOf(
                ParametricBand(FilterType.LOW_SHELF, 120f, 3f, 0.71f),
                ParametricBand(FilterType.BELL, 300f, 1.5f, 1f),
                ParametricBand(FilterType.BELL, 3_000f, -1.5f, 1.2f),
                ParametricBand(FilterType.HIGH_SHELF, 9_000f, -2f, 0.71f),
            ),
            preampDb = -3f,
        ),
        ParametricPreset(
            "Clarity",
            listOf(
                ParametricBand(FilterType.LOW_CUT, 30f, 0f, 0.71f),
                ParametricBand(FilterType.BELL, 250f, -2.5f, 1.2f),
                ParametricBand(FilterType.BELL, 3_200f, 2f, 1f),
                ParametricBand(FilterType.HIGH_SHELF, 10_000f, 2.5f, 0.71f),
            ),
            preampDb = -2.5f,
        ),
        ParametricPreset(
            "Vocal presence",
            listOf(
                ParametricBand(FilterType.LOW_CUT, 60f, 0f, 0.71f),
                ParametricBand(FilterType.BELL, 200f, -2f, 1f),
                ParametricBand(FilterType.BELL, 1_200f, 1.5f, 1.2f),
                ParametricBand(FilterType.BELL, 3_000f, 3f, 1.4f),
                ParametricBand(FilterType.BELL, 6_500f, -1.5f, 3f),
            ),
            preampDb = -3f,
        ),
        ParametricPreset(
            "Bass punch",
            listOf(
                ParametricBand(FilterType.LOW_CUT, 25f, 0f, 0.71f),
                ParametricBand(FilterType.BELL, 60f, 4f, 1.1f),
                ParametricBand(FilterType.BELL, 220f, -1.5f, 1.4f),
                ParametricBand(FilterType.BELL, 2_500f, 1f, 1f),
            ),
            preampDb = -4f,
        ),
        ParametricPreset(
            "Air",
            listOf(
                ParametricBand(FilterType.BELL, 5_000f, 1f, 1f),
                ParametricBand(FilterType.HIGH_SHELF, 12_000f, 4f, 0.71f),
            ),
            preampDb = -3.5f,
        ),
        ParametricPreset(
            "Late night",
            listOf(
                ParametricBand(FilterType.LOW_SHELF, 90f, -3f, 0.71f),
                ParametricBand(FilterType.BELL, 2_500f, 1.5f, 0.9f),
                ParametricBand(FilterType.HIGH_CUT, 14_000f, 0f, 0.71f),
            ),
            preampDb = -1f,
        ),
    )

    fun preset(name: String): ParametricPreset? = presets.firstOrNull { it.name == name }
}
