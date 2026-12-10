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

    /** Two overlapping songs can add up past full scale; this rounds the peaks off smoothly. */
    fun softClip(v: Double): Double {
        val a = abs(v)
        if (a <= KNEE) return v
        return sign(v) * (KNEE + (1.0 - KNEE) * tanh((a - KNEE) / (1.0 - KNEE)))
    }

    private const val KNEE = 0.9
}
