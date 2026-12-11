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
 * - **Reserve**: while the end is held back, the rest of the song still has to be read and the
 *   next song set up before anything new can play, and the speaker would fall silent for a
 *   moment. So in the seconds before the fade a short reserve (0.5–1.5 s) is built up, by
 *   passing on a little less than comes in, and it is played out while the end is held back.
 *   The music is never reordered or dropped; it is only delayed by up to the reserve.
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

    /** How long the held-back end is planned to be, and how much of it has been held so far. */
    private var tailPlanned = 0L
    private var heldCount = 0L

    /** The reserve: the music just before the fade, interleaved samples in a ring. */
    private var reserve = FloatArray(0)
    private var reserveStart = 0
    private var reserveFrames = 0
    private var reserveCapacity = 0
    /** Presentation time of the oldest frame in the reserve. */
    private var reserveHeadUs = 0L
    /** Reserve frames when the hold began, and how many of them have been played since. */
    private var reserveAtHold = 0
    private var reservePlayed = 0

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
        clearReserve()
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

        val start = fadeStartUs
        val seconds = fadeSeconds
        val mixing = mixPosition < mixLength
        val armed = !mixing && seconds > 0 && start != C.TIME_UNSET && streamStartUs != C.TIME_UNSET && start > streamStartUs

        // Where in this buffer the end of the song starts being held back.
        var holdFrom = frames
        var startsHold = false
        if (holding) {
            holdFrom = 0
        } else if (armed) {
            holdFrom = Crossfade.firstFrameAt(bufferUs, frames, rate, start)
            startsHold = holdFrom < frames
        }

        // In the run-up to the fade, keep back part of what comes in to grow the reserve.
        val building = armed && !holding && bufferUs < start && bufferUs >= start - Crossfade.RESERVE_BUILD_US
        var growth = 0
        if (building && holdFrom > 0) {
            val wanted = Crossfade.reserveFrames(seconds, rate)
            val remaining = (start - bufferUs) * rate / 1_000_000L
            growth = Crossfade.reserveGrowth(wanted - reserveFrames, holdFrom, remaining)
        }

        // At most: everything in the reserve plus everything coming in.
        val out = replaceOutputBuffer((frames + reserveFrames) * bytesPerFrame)
        var outUs = UNSET_US
        val target = requestedGain
        val step = (target - gain) / frames

        if (mixing || (!holding && !startsHold && !building && reserveFrames == 0)) {
            // A reserve still waiting here (it is normally played out before the switch) goes first.
            if (reserveFrames > 0) {
                outUs = reserveHeadUs
                playReserve(out, reserveFrames, ch, rate, isFloat)
            }
            if (outUs == UNSET_US) outUs = bufferUs
            for (n in 0 until frames) {
                readFrame(inputBuffer, ch, isFloat, step)
                if (mixPosition < mixLength) {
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
        } else {
            // Before the hold: through the reserve, keeping back what grows it. Once the
            // crossfade is called off, whatever is in the reserve is let go.
            if (holdFrom > 0) {
                ensureReserve(ch, reserveFrames + holdFrom)
                for (n in 0 until holdFrom) {
                    readFrame(inputBuffer, ch, isFloat, step)
                    pushReserve(ch, bufferUs + n * 1_000_000L / rate)
                }
                val pass = if (building) holdFrom - growth else reserveFrames
                if (pass > 0) {
                    outUs = reserveHeadUs
                    playReserve(out, minOf(pass, reserveFrames), ch, rate, isFloat)
                }
            }
            if (startsHold) {
                holding = true
                prepareTail(ch, rate, seconds)
                tailPlanned = seconds.coerceAtMost(Crossfade.MAX_SECONDS).toLong() * rate
                heldCount = 0
                reserveAtHold = reserveFrames
                reservePlayed = 0
            }
            // The held-back end.
            for (n in holdFrom until frames) {
                readFrame(inputBuffer, ch, isFloat, step)
                if (tailFrames == tailCapacity) {
                    // Held back more than planned (the song ran longer than its length said):
                    // play the rest of the reserve and the oldest held frame, so nothing is
                    // reordered or lost.
                    if (reserveFrames > 0) {
                        if (outUs == UNSET_US) outUs = reserveHeadUs
                        reservePlayed += reserveFrames
                        playReserve(out, reserveFrames, ch, rate, isFloat)
                    }
                    writeTailFrame(out, ch, isFloat, outGainAt = null)
                }
                pushTail(ch)
                heldCount++
            }
            // Play the reserve in step with the end being read, so it lasts until the switch.
            if (holding && reserveFrames > 0) {
                val play = minOf(Crossfade.reserveToPlay(reserveAtHold, reservePlayed, heldCount, tailPlanned), reserveFrames)
                if (play > 0) {
                    if (outUs == UNSET_US) outUs = reserveHeadUs
                    reservePlayed += play
                    playReserve(out, play, ch, rate, isFloat)
                }
            }
        }
        gain = target
        if (mixing && mixPosition >= mixLength) {
            mixLength = 0
            mixPosition = 0
            clearTail()
        }
        if (outUs != UNSET_US && out.position() > 0) clock.stagePtsUs = outUs
        while (inputBuffer.hasRemaining()) inputBuffer.get()
        out.flip()
    }

    override fun onQueueEndOfStream() {
        // The sink drains its processors at every song change, twice: once before switching
        // to the new song and once more when it re-syncs its clock to it. Whatever is left of
        // the reserve is played now, ahead of the new song. The held-back end is kept through
        // both drains while it waits to be mixed in; otherwise (the last song, or a next song
        // in another sample rate) it fades out on its own.
        val mixWaiting = mixPosition < mixLength
        val keepTail = mixWaiting || (switchPending && nextCompatible)
        val playTail = tailFrames > 0 && !keepTail
        if (reserveFrames == 0 && !playTail) return
        val ch = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val out = replaceOutputBuffer((reserveFrames + if (playTail) tailFrames else 0) * ch * (if (isFloat) 4 else 2))
        if (reserveFrames > 0) {
            clock.stagePtsUs = reserveHeadUs
            reservePlayed += reserveFrames
            playReserve(out, reserveFrames, ch, rate, isFloat)
        }
        if (playTail) {
            val total = tailFrames
            var i = 0
            while (tailFrames > 0) {
                writeTailFrame(out, ch, isFloat, outGainAt = Crossfade.outGain(i, total))
                i++
            }
            holding = false
        }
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
        reserve = FloatArray(0)
        reserveCapacity = 0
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

    /** Reads the next frame of [input] into [sample], with the ReplayGain ramp applied. */
    private fun readFrame(input: ByteBuffer, ch: Int, isFloat: Boolean, step: Double) {
        gain += step
        for (c in 0 until ch) {
            val raw = if (isFloat) input.getFloat().toDouble() else input.getShort() / 32768.0
            sample[c] = raw * gain
        }
    }

    /** Makes room in the reserve ring for [frames] frames, keeping what is in it in order. */
    private fun ensureReserve(ch: Int, frames: Int) {
        if (frames <= reserveCapacity && reserve.size >= reserveCapacity * ch) return
        val capacity = maxOf(frames, reserveCapacity * 2, 8_192)
        val grown = FloatArray(capacity * ch)
        for (i in 0 until reserveFrames) {
            val from = ((reserveStart + i) % reserveCapacity) * ch
            System.arraycopy(reserve, from, grown, i * ch, ch)
        }
        reserve = grown
        reserveCapacity = capacity
        reserveStart = 0
    }

    private fun pushReserve(ch: Int, frameUs: Long) {
        if (reserveFrames == 0) {
            reserveStart = 0
            reserveHeadUs = frameUs
        }
        val at = ((reserveStart + reserveFrames) % reserveCapacity) * ch
        for (c in 0 until ch) reserve[at + c] = sample[c].toFloat()
        reserveFrames++
    }

    /** Writes the oldest [count] frames of the reserve and drops them from it. */
    private fun playReserve(out: ByteBuffer, count: Int, ch: Int, rate: Int, isFloat: Boolean) {
        for (i in 0 until count) {
            val base = reserveStart * ch
            for (c in 0 until ch) write(out, clamp(reserve[base + c].toDouble()), isFloat)
            reserveStart = (reserveStart + 1) % reserveCapacity
        }
        reserveFrames -= count
        reserveHeadUs += count * 1_000_000L / rate
        if (reserveFrames == 0) reserveStart = 0
    }

    private fun clearReserve() {
        reserveStart = 0
        reserveFrames = 0
        reserveAtHold = 0
        reservePlayed = 0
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

    private companion object {
        const val UNSET_US = Long.MIN_VALUE
    }
}
