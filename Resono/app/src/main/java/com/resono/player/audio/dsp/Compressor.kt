package com.resono.player.audio.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Compressor controls. */
data class CompressorParams(
    val enabled: Boolean = false,
    /** Level (dBFS) above which the compressor starts to turn the sound down. */
    val thresholdDb: Float = -18f,
    /** How strongly: 4 means 4 dB over the threshold comes out as 1 dB over. */
    val ratio: Float = 3f,
    /** How fast it reacts to loud sounds. */
    val attackMs: Float = 10f,
    /** How fast it lets go afterwards. */
    val releaseMs: Float = 150f,
    /** Width of the soft knee around the threshold (0 = hard knee). */
    val kneeDb: Float = 6f,
    val makeupDb: Float = 0f,
    /** Set the makeup gain from threshold and ratio, so switching on keeps a similar loudness. */
    val autoMakeup: Boolean = true,
) {
    val effectiveMakeupDb: Float
        get() = if (autoMakeup) autoMakeupDb(thresholdDb, ratio) else makeupDb

    companion object {
        const val MIN_THRESHOLD = -60f
        const val MAX_THRESHOLD = 0f
        const val MIN_RATIO = 1f
        const val MAX_RATIO = 20f
        const val MIN_ATTACK = 0.1f
        const val MAX_ATTACK = 100f
        const val MIN_RELEASE = 10f
        const val MAX_RELEASE = 1_000f
        const val MAX_KNEE = 12f
        const val MAX_MAKEUP = 24f

        /**
         * The static curve: how many dB (≤ 0) the compressor turns a steady input of
         * [inputDb] dBFS down by. Below the knee nothing happens, above it the ratio
         * applies, and inside the knee the two blend along a parabola so the curve and
         * its slope stay continuous.
         */
        fun gainChangeDb(inputDb: Double, thresholdDb: Double, ratio: Double, kneeDb: Double): Double {
            val slope = 1.0 / max(ratio, 1.0) - 1.0
            val over = inputDb - thresholdDb
            val halfKnee = kneeDb / 2.0
            return when {
                kneeDb > 0.0 && abs(over) <= halfKnee -> slope * (over + halfKnee) * (over + halfKnee) / (2.0 * kneeDb)
                over > halfKnee -> slope * over
                else -> 0.0
            }
        }

        /**
         * Half the gain reduction a full-scale signal would get: it brings typical music
         * back to about its original loudness without pushing peaks into the limiter.
         */
        fun autoMakeupDb(thresholdDb: Float, ratio: Float): Float =
            (-thresholdDb * (1f - 1f / max(ratio, 1f)) * 0.5f).coerceIn(0f, MAX_MAKEUP)

        fun clamp(p: CompressorParams) = p.copy(
            thresholdDb = p.thresholdDb.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD),
            ratio = p.ratio.coerceIn(MIN_RATIO, MAX_RATIO),
            attackMs = p.attackMs.coerceIn(MIN_ATTACK, MAX_ATTACK),
            releaseMs = p.releaseMs.coerceIn(MIN_RELEASE, MAX_RELEASE),
            kneeDb = p.kneeDb.coerceIn(0f, MAX_KNEE),
            makeupDb = p.makeupDb.coerceIn(0f, MAX_MAKEUP),
        )
    }
}

data class CompressorPreset(val name: String, val params: CompressorParams)

object CompressorPresets {
    const val CUSTOM = "Custom"

    val all = listOf(
        // Glue: barely noticeable, evens out a mix.
        CompressorPreset("Gentle", CompressorParams(true, -18f, 2f, 20f, 250f, 8f)),
        // Slow attack lets drum hits through, then holds the body together.
        CompressorPreset("Punchy", CompressorParams(true, -20f, 4f, 30f, 120f, 4f)),
        // Strong and smooth: quiet passages stay audible at low volume, loud ones don't jump out.
        CompressorPreset("Night mode", CompressorParams(true, -34f, 6f, 3f, 300f, 10f)),
        // Speech: steady level for podcasts and audiobooks.
        CompressorPreset("Voice", CompressorParams(true, -24f, 3.5f, 5f, 150f, 6f)),
        // Dense and loud.
        CompressorPreset("Loudness", CompressorParams(true, -26f, 10f, 1f, 80f, 6f)),
    )

    fun byName(name: String): CompressorPreset? = all.firstOrNull { it.name == name }
}

/**
 * A stereo-linked feed-forward compressor. The level is the louder channel, so the
 * stereo image never shifts. The gain change is smoothed in dB with separate attack
 * and release times (a "smooth branching" detector), then applied with the makeup
 * gain. Switching off lets the gain recover at the release speed and ramps the makeup
 * out, so there is never a jump in level.
 *
 * Runs on the audio thread; it allocates nothing while processing.
 */
class Compressor {
    private var sampleRate = 48_000
    private var params = CompressorParams()
    private var attackCoef = 0.0
    private var releaseCoef = 0.0
    private var makeupCoef = 0.0

    /** Smoothed gain change in dB (≤ 0). */
    private var envelopeDb = 0.0
    private var makeupDb = 0.0
    private var targetMakeupDb = 0.0

    /** Most gain reduction and loudest input since [resetMeters], for the meter on screen. */
    var meterReductionDb = 0.0
        private set
    var meterInputDb = SILENT_DB
        private set

    /** True while switched on, or while the gain is still recovering after switching off. */
    val isActive: Boolean
        get() = params.enabled || envelopeDb < -0.01 || makeupDb > 0.01

    fun configure(sampleRate: Int) {
        if (sampleRate > 0) this.sampleRate = sampleRate
        updateCoefficients()
        reset()
    }

    fun reset() {
        envelopeDb = 0.0
        makeupDb = targetMakeupDb
        resetMeters()
    }

    fun setParams(p: CompressorParams) {
        params = CompressorParams.clamp(p)
        targetMakeupDb = if (params.enabled) params.effectiveMakeupDb.toDouble() else 0.0
        updateCoefficients()
    }

    fun resetMeters() {
        meterReductionDb = 0.0
        meterInputDb = SILENT_DB
    }

    private fun updateCoefficients() {
        attackCoef = coefficient(params.attackMs)
        releaseCoef = coefficient(params.releaseMs)
        makeupCoef = coefficient(MAKEUP_RAMP_MS)
    }

    /** One-pole smoothing coefficient that covers 63 % of a step in [ms]. */
    private fun coefficient(ms: Float): Double = exp(-1.0 / (max(ms, 0.01f) / 1000.0 * sampleRate))

    /** Compresses one frame in place; the first two channels set the level. */
    fun process(x: DoubleArray, channels: Int) {
        var level = 0.0
        for (c in 0 until min(min(channels, x.size), 2)) level = max(level, abs(x[c]))
        val inputDb = if (level > 1e-6) LN_TO_DB * ln(level) else SILENT_DB

        val target = if (params.enabled) {
            CompressorParams.gainChangeDb(inputDb, params.thresholdDb.toDouble(), params.ratio.toDouble(), params.kneeDb.toDouble())
        } else {
            0.0
        }
        envelopeDb = if (target < envelopeDb) {
            attackCoef * envelopeDb + (1.0 - attackCoef) * target
        } else {
            releaseCoef * envelopeDb + (1.0 - releaseCoef) * target
        }
        if (envelopeDb > -1e-9) envelopeDb = 0.0
        makeupDb = makeupCoef * makeupDb + (1.0 - makeupCoef) * targetMakeupDb
        if (abs(makeupDb - targetMakeupDb) < 1e-6) makeupDb = targetMakeupDb

        val gainDb = envelopeDb + makeupDb
        if (gainDb != 0.0) {
            val g = exp(gainDb * DB_TO_LN)
            for (c in 0 until min(channels, x.size)) x[c] *= g
        }
        if (envelopeDb < meterReductionDb) meterReductionDb = envelopeDb
        if (inputDb > meterInputDb) meterInputDb = inputDb
    }

    /** Current smoothed gain change in dB, for tests. */
    internal val currentGainChangeDb: Double get() = envelopeDb

    companion object {
        const val SILENT_DB = -120.0
        private const val LN_TO_DB = 8.685889638065035 // 20 / ln(10)
        private const val DB_TO_LN = 0.11512925464970229 // ln(10) / 20
        private const val MAKEUP_RAMP_MS = 60f
    }
}
