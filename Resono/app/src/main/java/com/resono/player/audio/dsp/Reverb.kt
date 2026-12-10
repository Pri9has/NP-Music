package com.resono.player.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt

/** Reverb controls. */
data class ReverbParams(
    val enabled: Boolean = false,
    /** How much reverb is mixed in (0 = none, 1 = a lot). */
    val mix: Float = 0.22f,
    /** Size of the space: sets how long the sound takes to die away. */
    val roomSize: Float = 0.55f,
    /** How quickly high frequencies fade (0 = bright, 1 = warm and soft). */
    val damping: Float = 0.5f,
    /** Gap before the reverb starts; a little keeps vocals clear. */
    val preDelayMs: Float = 20f,
    /** Stereo spread of the reverb (0 = centred, 1 = full width). */
    val width: Float = 1f,
) {
    val isAudible: Boolean get() = enabled && mix > 0.001f

    /** Approximate time for the reverb to fall by 60 dB. */
    val decaySeconds: Float get() = Reverb.decaySeconds(roomSize)

    companion object {
        const val MAX_PREDELAY_MS = 120f

        fun clamp(p: ReverbParams) = p.copy(
            mix = p.mix.coerceIn(0f, 1f),
            roomSize = p.roomSize.coerceIn(0f, 1f),
            damping = p.damping.coerceIn(0f, 1f),
            preDelayMs = p.preDelayMs.coerceIn(0f, MAX_PREDELAY_MS),
            width = p.width.coerceIn(0f, 1f),
        )
    }
}

data class ReverbPreset(val name: String, val params: ReverbParams)

object ReverbPresets {
    const val CUSTOM = "Custom"

    val all = listOf(
        ReverbPreset("Small room", ReverbParams(true, mix = 0.16f, roomSize = 0.25f, damping = 0.6f, preDelayMs = 6f, width = 0.8f)),
        ReverbPreset("Studio", ReverbParams(true, mix = 0.18f, roomSize = 0.45f, damping = 0.5f, preDelayMs = 12f, width = 0.9f)),
        ReverbPreset("Hall", ReverbParams(true, mix = 0.24f, roomSize = 0.72f, damping = 0.4f, preDelayMs = 25f, width = 1f)),
        ReverbPreset("Plate", ReverbParams(true, mix = 0.2f, roomSize = 0.6f, damping = 0.15f, preDelayMs = 4f, width = 1f)),
        ReverbPreset("Cathedral", ReverbParams(true, mix = 0.3f, roomSize = 0.93f, damping = 0.35f, preDelayMs = 45f, width = 1f)),
    )

    fun byName(name: String): ReverbPreset? = all.firstOrNull { it.name == name }
}

/**
 * Stereo algorithmic reverb in the Freeverb design (Jezar at Dreampoint): eight
 * parallel low-pass-feedback comb filters and four series all-pass filters per side,
 * the right side tuned slightly longer for width. Delay lengths scale with the sample
 * rate, so it sounds the same at 44.1, 48 or 96 kHz.
 *
 * Additions for music playback: a pre-delay, a gentle low cut on the reverb's input
 * (bass stays tight instead of booming), and smoothed mix changes, so switching on and
 * off fades rather than clicks. Buffers are allocated in [configure], never while
 * processing.
 */
class Reverb {
    private var sampleRate = 0
    private var params = ReverbParams()

    private var combL = emptyArray<DoubleArray>()
    private var combR = emptyArray<DoubleArray>()
    private val combPosL = IntArray(COMBS)
    private val combPosR = IntArray(COMBS)
    private val storeL = DoubleArray(COMBS)
    private val storeR = DoubleArray(COMBS)
    private var allL = emptyArray<DoubleArray>()
    private var allR = emptyArray<DoubleArray>()
    private val allPosL = IntArray(ALLPASSES)
    private val allPosR = IntArray(ALLPASSES)

    private var pre = DoubleArray(1)
    private var prePos = 0
    private var preDelay = 0

    private var hpCoef = 0.0
    private var hpIn = 0.0
    private var hpOut = 0.0

    private var feedback = 0.0
    private var damp1 = 0.0
    private var damp2 = 1.0

    private var targetWet1 = 0.0
    private var targetWet2 = 0.0
    private var targetDry = 1.0
    private var wet1 = 0.0
    private var wet2 = 0.0
    private var dry = 1.0
    private var smoothing = 0.0
    private var hasTail = false

    /** True while the reverb is on, or still fading out after being switched off. */
    val isActive: Boolean
        get() = targetWet1 > 0.0 || wet1 > 1e-5 || abs(wet2) > 1e-5

    fun configure(sampleRate: Int) {
        if (sampleRate <= 0) return
        if (sampleRate != this.sampleRate) {
            this.sampleRate = sampleRate
            val scale = sampleRate / 44_100.0
            combL = Array(COMBS) { DoubleArray(length(COMB_TUNING[it], scale)) }
            combR = Array(COMBS) { DoubleArray(length(COMB_TUNING[it] + STEREO_SPREAD, scale)) }
            allL = Array(ALLPASSES) { DoubleArray(length(ALLPASS_TUNING[it], scale)) }
            allR = Array(ALLPASSES) { DoubleArray(length(ALLPASS_TUNING[it] + STEREO_SPREAD, scale)) }
            pre = DoubleArray((ReverbParams.MAX_PREDELAY_MS / 1000.0 * sampleRate).roundToInt() + 1)
            // One-pole high-pass at about 120 Hz on the reverb's input.
            hpCoef = exp(-2.0 * PI * LOW_CUT_HZ / sampleRate)
            smoothing = exp(-1.0 / (0.02 * sampleRate))
        }
        setParams(params)
        clear()
    }

    private fun length(tuning: Int, scale: Double) = (tuning * scale).roundToInt().coerceAtLeast(1)

    /** Empties the tail (after a seek, or once the reverb has faded out). */
    fun clear() {
        combL.forEach { it.fill(0.0) }
        combR.forEach { it.fill(0.0) }
        allL.forEach { it.fill(0.0) }
        allR.forEach { it.fill(0.0) }
        pre.fill(0.0)
        storeL.fill(0.0)
        storeR.fill(0.0)
        combPosL.fill(0)
        combPosR.fill(0)
        allPosL.fill(0)
        allPosR.fill(0)
        prePos = 0
        hpIn = 0.0
        hpOut = 0.0
        hasTail = false
        wet1 = targetWet1
        wet2 = targetWet2
        dry = targetDry
    }

    fun setParams(p: ReverbParams) {
        params = ReverbParams.clamp(p)
        feedback = feedback(params.roomSize)
        damp1 = params.damping * DAMP_SCALE
        damp2 = 1.0 - damp1
        preDelay = if (sampleRate > 0) (params.preDelayMs / 1000.0 * sampleRate).roundToInt().coerceIn(0, pre.size - 1) else 0
        val wet = if (params.isAudible) wetGain(params.mix) else 0.0
        targetWet1 = wet * (params.width / 2.0 + 0.5)
        targetWet2 = wet * ((1.0 - params.width) / 2.0)
        targetDry = if (params.isAudible) dryGain(params.mix) else 1.0
    }

    /** Adds reverb to one frame in place (mono or stereo; other channels are left alone). */
    fun process(x: DoubleArray, channels: Int) {
        if (sampleRate == 0 || channels < 1) return
        val inL = x[0]
        val inR = if (channels > 1) x[1] else inL

        // Reverb input: mono sum, low cut, pre-delay.
        val input = (inL + inR) * FIXED_GAIN
        hpOut = hpCoef * (hpOut + input - hpIn)
        hpIn = input
        pre[prePos] = hpOut
        var read = prePos - preDelay
        if (read < 0) read += pre.size
        val tankIn = pre[read]
        prePos = if (prePos + 1 == pre.size) 0 else prePos + 1

        var outL = 0.0
        var outR = 0.0
        for (i in 0 until COMBS) {
            outL += comb(combL[i], combPosL, storeL, i, tankIn)
            outR += comb(combR[i], combPosR, storeR, i, tankIn)
        }
        for (i in 0 until ALLPASSES) {
            outL = allpass(allL[i], allPosL, i, outL)
            outR = allpass(allR[i], allPosR, i, outR)
        }

        wet1 = smoothing * wet1 + (1.0 - smoothing) * targetWet1
        wet2 = smoothing * wet2 + (1.0 - smoothing) * targetWet2
        dry = smoothing * dry + (1.0 - smoothing) * targetDry

        val yL = inL * dry + outL * wet1 + outR * wet2
        val yR = inR * dry + outR * wet1 + outL * wet2
        if (channels > 1) {
            x[0] = yL
            x[1] = yR
        } else {
            x[0] = (yL + yR) * 0.5
        }
        hasTail = true
    }

    /** Clears the tail once the reverb has faded out completely, so switching on again starts clean. */
    fun settle() {
        if (hasTail && !isActive) clear()
    }

    private fun comb(buf: DoubleArray, pos: IntArray, store: DoubleArray, i: Int, input: Double): Double {
        val p = pos[i]
        val output = buf[p]
        var s = output * damp2 + store[i] * damp1
        if (abs(s) < DENORMAL) s = 0.0
        store[i] = s
        buf[p] = input + s * feedback
        pos[i] = if (p + 1 == buf.size) 0 else p + 1
        return output
    }

    private fun allpass(buf: DoubleArray, pos: IntArray, i: Int, input: Double): Double {
        val p = pos[i]
        var held = buf[p]
        if (abs(held) < DENORMAL) held = 0.0
        buf[p] = input + held * ALLPASS_FEEDBACK
        pos[i] = if (p + 1 == buf.size) 0 else p + 1
        return held - input
    }

    companion object {
        private const val COMBS = 8
        private const val ALLPASSES = 4
        private val COMB_TUNING = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        private val ALLPASS_TUNING = intArrayOf(556, 441, 341, 225)
        private const val STEREO_SPREAD = 23
        private const val FIXED_GAIN = 0.015
        private const val DAMP_SCALE = 0.4
        private const val ALLPASS_FEEDBACK = 0.5
        private const val LOW_CUT_HZ = 120.0
        private const val DENORMAL = 1e-20

        /** Comb feedback for a room size: 0.70 (small) to 0.96 (very large). */
        fun feedback(roomSize: Float): Double = 0.70 + 0.26 * roomSize.coerceIn(0f, 1f)

        /**
         * Time for the tail to fall by 60 dB: each pass round a comb loses
         * 20·log10(feedback) dB, and a pass takes the average comb delay.
         */
        fun decaySeconds(roomSize: Float): Float {
            val g = feedback(roomSize)
            val averageDelay = COMB_TUNING.average() / 44_100.0
            return (-3.0 * averageDelay / log10(g)).toFloat()
        }

        /** Reverb level for a mix amount: about 18 dB under the music at 20 %, close to it at full mix. */
        fun wetGain(mix: Float): Double = mix.coerceIn(0f, 1f) * 1.5

        /** The dry sound dips a little as reverb is added, so the total loudness stays steady. */
        fun dryGain(mix: Float): Double = 1.0 - 0.35 * mix.coerceIn(0f, 1f)
    }
}
