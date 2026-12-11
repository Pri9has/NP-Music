package com.resono.player.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh

/** The arithmetic of a crossfade between two songs. Pure, so it is unit-tested. */
object Crossfade {
    const val MAX_SECONDS = 12

    /** The shortest song that gets a crossfade: long enough for a fade in and a fade out. */
    fun minSongUs(seconds: Int): Long = (2L * seconds + 10L) * 1_000_000L

    /**
     * Equal-power gains at [position] of a crossfade [length] frames long: the outgoing song
     * falls along a cosine while the incoming one rises along a sine, so the loudness stays
     * even through the overlap.
     */
    fun outGain(position: Int, length: Int): Double = if (length <= 0) 0.0 else cos(progress(position, length) * PI / 2)

    fun inGain(position: Int, length: Int): Double = if (length <= 0) 1.0 else sin(progress(position, length) * PI / 2)

    private fun progress(position: Int, length: Int) = (position.toDouble() / length).coerceIn(0.0, 1.0)

    /**
     * The first frame of a buffer that starts at [bufferUs] and holds [frames] frames at
     * [sampleRate] that falls at or after [targetUs]; [frames] if none does.
     */
    fun firstFrameAt(bufferUs: Long, frames: Int, sampleRate: Int, targetUs: Long): Int {
        if (frames <= 0 || sampleRate <= 0) return frames
        if (targetUs <= bufferUs) return 0
        val offset = (targetUs - bufferUs) * sampleRate / 1_000_000L
        return if (offset >= frames) frames else offset.toInt()
    }

    /**
     * Where (in the renderer's clock) the fade-out of the current song should start: [seconds]
     * before its end, worked out from the audible position [renderNowUs], the song position
     * [songPositionUs] and its [durationUs].
     */
    fun fadeStartUs(renderNowUs: Long, songPositionUs: Long, durationUs: Long, seconds: Int): Long =
        renderNowUs + (durationUs - songPositionUs) - seconds * 1_000_000L

    // region Reserve
    //
    // While the end of a song is held back for the overlap, the rest of it still has to be read
    // and the next song set up before anything new can be played. To keep the speaker fed
    // through that, a short reserve of the song is built up beforehand (by passing on a little
    // less than comes in) and played out while the end is being held back.

    /** The reserve is built up over this long before the fade starts. */
    const val RESERVE_BUILD_US = 6_000_000L

    /** Frames of reserve for an overlap of [seconds]: 0.5 to 1.5 s. */
    fun reserveFrames(seconds: Int, sampleRate: Int): Int {
        if (seconds <= 0 || sampleRate <= 0) return 0
        val us = (seconds * 300_000L).coerceIn(500_000L, 1_500_000L)
        return (us * sampleRate / 1_000_000L).toInt()
    }

    /**
     * How many of the [frames] coming in now to keep back, to grow the reserve by [needed] frames
     * over the [remainingFrames] still to come before the fade. At most half of them, so the
     * music is never read faster than twice its speed.
     */
    fun reserveGrowth(needed: Int, frames: Int, remainingFrames: Long): Int {
        if (needed <= 0 || frames <= 0) return 0
        val spread = if (remainingFrames <= frames) needed.toLong() else ceilDiv(needed.toLong() * frames, remainingFrames)
        return minOf(spread, needed.toLong(), (frames / 2).toLong()).toInt()
    }

    /**
     * How much of the reserve ([reserve] frames when the hold began, [played] of them played since)
     * to play now that [held] of the [planned] frames of the song's end have been held back: in
     * step, so the reserve runs out just as the whole end has been read.
     */
    fun reserveToPlay(reserve: Int, played: Int, held: Long, planned: Long): Int {
        if (reserve <= 0) return 0
        val due = if (planned <= 0 || held >= planned) reserve.toLong() else minOf(reserve.toLong(), ceilDiv(reserve.toLong() * held, planned))
        return (due - played).coerceAtLeast(0L).toInt()
    }

    private fun ceilDiv(a: Long, b: Long): Long = if (b <= 0) a else (a + b - 1) / b

    // endregion

    /** Two overlapping songs can add up past full scale; this rounds the peaks off smoothly. */
    fun softClip(v: Double): Double {
        val a = abs(v)
        if (a <= KNEE) return v
        return sign(v) * (KNEE + (1.0 - KNEE) * tanh((a - KNEE) / (1.0 - KNEE)))
    }

    private const val KNEE = 0.9
}
