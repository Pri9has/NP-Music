package com.resono.player.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.resono.player.audio.dsp.AudioClock
import com.resono.player.audio.dsp.Crossfade
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The first stage of the audio chain, for what happens between songs:
 *
 * - **ReplayGain**: each song gets its own gain, switched exactly where the song starts.
 * - **Crossfade**: from [setCrossfade]'s start point the end of the current song is held
 *   back instead of played. When the next song arrives, the held-back end is mixed into its
 *   beginning with equal-power fades, so the two overlap.
 *
 * Nothing is lost from the timeline: ExoPlayer's sink re-anchors its clock at the start of each
 * new song, so the position of the new song is right from its first sample, and the old song's
 * held-back end simply plays underneath it.
 *
 * The sink tells this stage about a new song through [onNextStream] (before it drains the old
 * one) and about seeks through [discard]. Everything else runs on the playback thread, except the
 * volatile settings written from the main thread.
 */
@UnstableApi
class TransitionAudioProcessor(private val clock: AudioClock) : BaseAudioProcessor() {

    // Written from the main thread.
    @Volatile private var fadeStartUs = C.TIME_UNSET
    @Volatile private var fadeSeconds = 0
    @Volatile private var requestedGain = 1.0

    // Playback thread.
    private var gain = 1.0
    private var switchPending = false
    private var nextGain = 1.0
    private var nextCompatible = false
    private var awaitingStreamStart = true
    private var streamStartUs = C.TIME_UNSET

    /** The held-back end of the current song: interleaved samples in a ring. */
    private var tail = FloatArray(0)
    private var tailStart = 0
    private var tailFrames = 0
    private var tailCapacity = 0
    private var holding = false

    private var mixPosition = 0
    private var mixLength = 0

    private var sample = DoubleArray(2)

    /**
     * Main thread: start the fade-out at [startUs] (renderer clock) and overlap [seconds] with
     * the next song; [C.TIME_UNSET] for no crossfade at the end of the current song.
     */
    fun setCrossfade(startUs: Long, seconds: Int) {
        fadeSeconds = seconds
        fadeStartUs = startUs
    }

    /** Main thread or playback thread: the ReplayGain of the song now playing, in dB. */
    fun setGain(db: Float) {
        requestedGain = dbToGain(db)
    }

    /**
     * Playback thread: the sink is about to switch to a new song with [format], to be played at
     * [gainDb]. Everything of the current song has been queued by now.
     */
    fun onNextStream(format: Format, gainDb: Float) {
        switchPending = true
        nextGain = dbToGain(gainDb)
        requestedGain = nextGain
        val current = inputAudioFormat
        nextCompatible = current != AudioProcessor.AudioFormat.NOT_SET &&
            format.sampleRate == current.sampleRate && format.channelCount == current.channelCount
    }

    /** Playback thread: the sink was flushed (a seek). Whatever was held back is dropped. */
    fun discard() {
        clearTail()
        holding = false
        mixLength = 0
        mixPosition = 0
        switchPending = false
        awaitingStreamStart = true
        gain = requestedGain
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val ch = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val bytesPerFrame = ch * bytesPerSample
        val frames = if (ch > 0) size / bytesPerFrame else 0
        if (frames == 0 || rate <= 0) {
            replaceOutputBuffer(size).put(inputBuffer).flip()
            return
        }
        if (sample.size < ch) sample = DoubleArray(ch)

        val bufferUs = clock.inputPtsUs
        if (awaitingStreamStart) {
            streamStartUs = bufferUs
            awaitingStreamStart = false
        }

        // Where in this buffer the end of the song starts being held back.
        var holdFrom = frames
        if (holding) {
            holdFrom = 0
        } else {
            val start = fadeStartUs
            val seconds = fadeSeconds
            val stillMixing = mixPosition < mixLength
            if (!stillMixing && seconds > 0 && start != C.TIME_UNSET && streamStartUs != C.TIME_UNSET && start > streamStartUs) {
                holdFrom = Crossfade.firstFrameAt(bufferUs, frames, rate, start)
                if (holdFrom < frames) {
                    holding = true
                    prepareTail(ch, rate, seconds)
                }
            }
        }

        val out = replaceOutputBuffer(frames * bytesPerFrame)
        val target = requestedGain
        val step = (target - gain) / frames
        val mixing = mixPosition < mixLength
        for (n in 0 until frames) {
            gain += step
            for (c in 0 until ch) {
                val raw = if (isFloat) inputBuffer.getFloat().toDouble() else inputBuffer.getShort() / 32768.0
                sample[c] = raw * gain
            }
            if (n >= holdFrom) {
                if (tailFrames == tailCapacity) {
                    // Held back more than planned (the song ran longer than its length said):
                    // play the oldest held frame, so nothing is reordered or lost.
                    writeTailFrame(out, ch, isFloat, outGainAt = null)
                }
                pushTail(ch)
            } else if (mixPosition < mixLength) {
                val outGain = Crossfade.outGain(mixPosition, mixLength)
                val inGain = Crossfade.inGain(mixPosition, mixLength)
                val base = tailStart * ch
                for (c in 0 until ch) {
                    val mixed = tail[base + c] * outGain + sample[c] * inGain
                    write(out, Crossfade.softClip(mixed), isFloat)
                }
                tailStart = (tailStart + 1) % tailCapacity
                tailFrames--
                mixPosition++
            } else {
                for (c in 0 until ch) write(out, if (gain == 1.0) sample[c] else clamp(sample[c]), isFloat)
            }
        }
        gain = target
        if (mixing && mixPosition >= mixLength) {
            mixLength = 0
            mixPosition = 0
            clearTail()
        }
        while (inputBuffer.hasRemaining()) inputBuffer.get()
        out.flip()
    }

    override fun onQueueEndOfStream() {
        // The sink drains its processors at every song change, twice: once before switching
        // to the new song and once more when it re-syncs its clock to it. Keep the held-back end
        // through both while it waits to be mixed in; otherwise (the last song, or a next song
        // in another sample rate) let it fade out on its own.
        val mixWaiting = mixPosition < mixLength
        if (tailFrames == 0 || mixWaiting || (switchPending && nextCompatible)) return
        val ch = inputAudioFormat.channelCount
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val out = replaceOutputBuffer(tailFrames * ch * (if (isFloat) 4 else 2))
        val total = tailFrames
        var i = 0
        while (tailFrames > 0) {
            writeTailFrame(out, ch, isFloat, outGainAt = Crossfade.outGain(i, total))
            i++
        }
        holding = false
        out.flip()
    }

    override fun onFlush() {
        if (!switchPending) return // a reconfiguration within the same song: carry on
        switchPending = false
        gain = nextGain
        awaitingStreamStart = true
        holding = false
        if (tailFrames > 0 && nextCompatible) {
            mixPosition = 0
            mixLength = tailFrames
        } else {
            clearTail()
        }
    }

    override fun onReset() {
        discard()
        tail = FloatArray(0)
        tailCapacity = 0
        gain = 1.0
        requestedGain = 1.0
    }

    private fun prepareTail(ch: Int, rate: Int, seconds: Int) {
        // The planned overlap plus a second of slack for timing estimates.
        val capacity = (seconds.coerceAtMost(Crossfade.MAX_SECONDS) + 1) * rate
        if (tail.size < capacity * ch) tail = FloatArray(capacity * ch)
        tailCapacity = capacity
        tailStart = 0
        tailFrames = 0
    }

    private fun pushTail(ch: Int) {
        val at = ((tailStart + tailFrames) % tailCapacity) * ch
        for (c in 0 until ch) tail[at + c] = sample[c].toFloat()
        tailFrames++
    }

    /** Writes the oldest held frame (faded by [outGainAt] if given) and drops it from the ring. */
    private fun writeTailFrame(out: ByteBuffer, ch: Int, isFloat: Boolean, outGainAt: Double?) {
        val base = tailStart * ch
        for (c in 0 until ch) {
            val v = tail[base + c].toDouble()
            write(out, clamp(if (outGainAt == null) v else v * outGainAt), isFloat)
        }
        tailStart = (tailStart + 1) % tailCapacity
        tailFrames--
    }

    private fun clearTail() {
        tailStart = 0
        tailFrames = 0
    }

    private fun write(out: ByteBuffer, v: Double, isFloat: Boolean) {
        if (isFloat) out.putFloat(v.toFloat()) else out.putShort((v.coerceIn(-1.0, 1.0) * 32767.0).roundToInt().toShort())
    }

    private fun clamp(v: Double) = if (abs(v) <= 1.0) v else Crossfade.softClip(v)

    private fun dbToGain(db: Float): Double = if (abs(db) < 0.01f) 1.0 else 10.0.pow(db / 20.0)
}
