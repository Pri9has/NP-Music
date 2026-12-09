package com.resono.player.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.resono.player.audio.dsp.AudioClock
import java.nio.ByteBuffer

/**
 * Wraps the real audio sink to publish timing for the visualisers: the
 * presentation time of each buffer entering the DSP chain, and the position that
 * is actually audible (ExoPlayer's latency-corrected sink position).
 */
@UnstableApi
class ClockedAudioSink(sink: AudioSink, private val clock: AudioClock) : ForwardingAudioSink(sink) {

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        clock.inputPtsUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val position = super.getCurrentPositionUs(sourceEnded)
        if (position != AudioSink.CURRENT_POSITION_NOT_SET) {
            clock.positionUs = position
            clock.positionNanos = System.nanoTime()
        }
        return position
    }

    override fun flush() {
        clock.positionUs = AudioClock.UNSET
        super.flush()
    }
}
