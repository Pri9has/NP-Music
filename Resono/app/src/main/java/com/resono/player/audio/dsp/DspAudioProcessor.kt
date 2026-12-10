package com.resono.player.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Real-time DSP inserted into ExoPlayer's audio sink. The chain, in order:
 * ReplayGain and preamp → equalizer (10-band graphic or up to 8 parametric bands) and bass/treble
 * shelves → compressor → reverb → stereo width (mid/side) / mono mix → balance →
 * soft limiter. Runs on the playback thread on 16-bit or float PCM, independent of the
 * device's built-in effects, so it behaves the same on every phone.
 *
 * Controls are applied by swapping an immutable [DspParams] snapshot; scalar gains
 * are ramped across each buffer to avoid zipper noise. The compressor and reverb fade
 * out when switched off (and the tail keeps processing until they have), so nothing
 * ever cuts off abruptly.
 */
@UnstableApi
class DspAudioProcessor(
    private val onFormatApplied: (sampleRate: Int, channels: Int, encoding: Int) -> Unit,
    /** Optional real-time spectrum tap for the visualisers (fed the processed output). */
    private val analyzer: SpectrumAnalyzer? = null,
    /** Supplies presentation times so analysed frames line up with playback. */
    private val clock: AudioClock? = null,
    /** Live compressor readings for the Sound screen. */
    private val meters: DspMeters? = null,
) : BaseAudioProcessor() {

    @Volatile
    private var pending: DspParams = DspParams.FLAT
    private var applied: DspParams? = null

    private var coeffs = DoubleArray(0)
    private var state = DoubleArray(0)
    private var sampleRate = 0
    private var channels = 0
    private var bypass = true
    private var frame = DoubleArray(2)

    private var targetPreamp = 1.0
    private var currentPreamp = 1.0
    private var targetLeft = 1.0
    private var currentLeft = 1.0
    private var targetRight = 1.0
    private var currentRight = 1.0
    private var width = 1.0
    private var mono = false

    /** Indices of the filter slots that are not identity; only these run. */
    private var activeSlots = IntArray(0)
    private val compressor = Compressor()
    private val reverb = Reverb()

    /** ReplayGain for the stream being processed, as a linear factor (1.0 = unchanged). */
    @Volatile
    private var replayGain = 1.0

    /** Thread-safe: may be called from any thread. */
    fun setParams(params: DspParams) {
        pending = params
    }

    /**
     * Thread-safe. The ReplayGain, in dB, for the audio queued from now on (0 = unchanged).
     * It applies whether or not the effects are switched on, and is ramped over one buffer.
     */
    fun setReplayGain(db: Float) {
        replayGain = if (abs(db) < 0.01f) 1.0 else dbToGain(db)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // Always active once configured; neutral settings are handled by an internal
        // bypass so toggling the EQ never forces an audio pipeline reconfiguration.
        return inputAudioFormat
    }

    override fun onFlush() {
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        if (frame.size < channels) frame = DoubleArray(channels)
        state = DoubleArray(EqDesign.SLOT_COUNT * channels.coerceAtLeast(1) * 2)
        applied = null
        if (sampleRate > 0) {
            compressor.configure(sampleRate)
            reverb.configure(sampleRate)
        }
        if (sampleRate > 0 && channels > 0) {
            analyzer?.configure(sampleRate)
            onFormatApplied(sampleRate, channels, inputAudioFormat.encoding)
        }
    }

    override fun onReset() {
        applied = null
        activeSlots = IntArray(0)
        coeffs = DoubleArray(0)
        state = DoubleArray(0)
        sampleRate = 0
        channels = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        refreshParams()
        val out = replaceOutputBuffer(size)
        val ch = channels
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerFrame = ch * if (isFloat) 4 else 2
        val frames = if (ch > 0) size / bytesPerFrame else 0

        val tap = analyzer?.takeIf { it.isEnabled && frames > 0 }
        tap?.anchor(clock?.inputPtsUs ?: 0L)

        val compress = compressor.isActive
        // Reverb is for mono and stereo; multichannel audio passes it by.
        val addReverb = reverb.isActive && ch <= 2
        val gain = targetPreamp * replayGain
        val unity = gain == 1.0 && currentPreamp == 1.0
        if ((bypass && unity && !compress && !addReverb) || frames == 0 || coeffs.isEmpty()) {
            if (frames > 0 && coeffs.isNotEmpty()) currentPreamp = gain
            reverb.settle()
            if (tap != null) tapUnprocessed(tap, inputBuffer, frames, ch, isFloat, bytesPerFrame)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val tapChannels = min(ch, 2)
        compressor.resetMeters()

        val preStep = (gain - currentPreamp) / frames
        val leftStep = (targetLeft - currentLeft) / frames
        val rightStep = (targetRight - currentRight) / frames
        val x = frame
        val k = coeffs
        val s = state
        val active = activeSlots

        for (n in 0 until frames) {
            currentPreamp += preStep
            currentLeft += leftStep
            currentRight += rightStep

            for (c in 0 until ch) {
                val sample = if (isFloat) inputBuffer.getFloat().toDouble() else inputBuffer.getShort() / 32768.0
                x[c] = sample * currentPreamp
            }

            // Transposed direct form II, one state pair per slot per channel.
            for (f in active) {
                val ki = f * 5
                val b0 = k[ki]
                val b1 = k[ki + 1]
                val b2 = k[ki + 2]
                val a1 = k[ki + 3]
                val a2 = k[ki + 4]
                for (c in 0 until ch) {
                    val si = (f * ch + c) * 2
                    val input = x[c]
                    val y = b0 * input + s[si]
                    s[si] = b1 * input - a1 * y + s[si + 1]
                    s[si + 1] = b2 * input - a2 * y
                    x[c] = y
                }
            }

            if (compress) compressor.process(x, ch)
            if (addReverb) reverb.process(x, ch)

            if (ch == 2) {
                var l = x[0]
                var r = x[1]
                if (mono) {
                    val m = (l + r) * 0.5
                    l = m
                    r = m
                } else if (width != 1.0) {
                    val mid = (l + r) * 0.5
                    val side = (l - r) * 0.5 * width
                    l = mid + side
                    r = mid - side
                }
                x[0] = l * currentLeft
                x[1] = r * currentRight
            }

            var mono = 0.0
            for (c in 0 until ch) {
                val v = softClip(x[c])
                if (c < 2) mono += v
                if (isFloat) out.putFloat(v.toFloat()) else out.putShort((v * 32767.0).roundToInt().toShort())
            }
            tap?.feed(mono / tapChannels)
        }

        currentPreamp = gain
        currentLeft = targetLeft
        currentRight = targetRight
        // Flush denormals so silent passages do not slow the filters down.
        for (i in s.indices) if (abs(s[i]) < 1e-15) s[i] = 0.0
        reverb.settle()
        meters?.let {
            it.gainReductionDb = compressor.meterReductionDb.toFloat()
            it.compressorInputDb = compressor.meterInputDb.toFloat()
            it.updatedNanos = System.nanoTime()
        }

        // Copy any trailing partial frame unchanged (should not happen with aligned buffers).
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }

    /** Feeds the analyser from an untouched buffer without moving its position. */
    private fun tapUnprocessed(
        tap: SpectrumAnalyzer,
        buffer: ByteBuffer,
        frames: Int,
        ch: Int,
        isFloat: Boolean,
        bytesPerFrame: Int,
    ) {
        val start = buffer.position()
        val bytesPerSample = if (isFloat) 4 else 2
        val used = min(ch, 2)
        for (f in 0 until frames) {
            val base = start + f * bytesPerFrame
            var sum = 0.0
            for (c in 0 until used) {
                val at = base + c * bytesPerSample
                sum += if (isFloat) buffer.getFloat(at).toDouble() else buffer.getShort(at) / 32768.0
            }
            tap.feed(sum / used)
        }
    }

    private fun refreshParams() {
        val p = pending
        if (p === applied || sampleRate <= 0) return
        applied = p

        val slots = EqDesign.designSlots(p, sampleRate)
        val newCoeffs = DoubleArray(slots.size * 5)
        slots.forEachIndexed { i, b ->
            newCoeffs[i * 5] = b.b0
            newCoeffs[i * 5 + 1] = b.b1
            newCoeffs[i * 5 + 2] = b.b2
            newCoeffs[i * 5 + 3] = b.a1
            newCoeffs[i * 5 + 4] = b.a2
        }
        coeffs = newCoeffs
        val stride = channels.coerceAtLeast(1) * 2
        if (state.size != slots.size * stride) {
            state = DoubleArray(slots.size * stride)
        }
        // Skipped slots must restart from silence if they come back, so clear the ones going idle.
        val nowActive = slots.indices.filter { slots[it] !== BiquadCoefficients.IDENTITY }.toIntArray()
        for (slot in activeSlots) {
            if (slot !in nowActive) state.fill(0.0, slot * stride, (slot + 1) * stride)
        }
        activeSlots = nowActive

        // When the whole chain is switched off, the effects fade out instead of stopping dead.
        compressor.setParams(if (p.enabled) p.compressor else p.compressor.copy(enabled = false))
        reverb.setParams(if (p.enabled) p.reverb else p.reverb.copy(enabled = false))

        if (p.enabled) {
            targetPreamp = dbToGain(p.preampDb)
            targetLeft = if (p.balance > 0f) 1.0 - p.balance else 1.0
            targetRight = if (p.balance < 0f) 1.0 + p.balance else 1.0
            width = p.stereoWidth.toDouble()
            mono = p.mono
        } else {
            targetPreamp = 1.0
            targetLeft = 1.0
            targetRight = 1.0
            width = 1.0
            mono = false
        }

        bypass = p.isNeutral
        if (bypass) {
            currentPreamp = replayGain
            currentLeft = 1.0
            currentRight = 1.0
            state.fill(0.0)
        }
    }

    private fun dbToGain(db: Float): Double = 10.0.pow(db / 20.0)

    /** Transparent below -1 dBFS, then a smooth tanh knee that never exceeds full scale. */
    private fun softClip(v: Double): Double {
        val a = abs(v)
        if (a <= KNEE) return v
        val over = (a - KNEE) / (1.0 - KNEE)
        return sign(v) * (KNEE + (1.0 - KNEE) * tanh(over))
    }

    private companion object {
        const val KNEE = 0.891
    }
}
