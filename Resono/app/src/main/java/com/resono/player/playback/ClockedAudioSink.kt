package com.resono.player.playback

import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.resono.player.audio.dsp.AudioClock
import java.nio.ByteBuffer

/**
 * Wraps the real audio sink to publish timing for the visualisers: the
 * presentation time of each buffer entering the DSP chain, and the position that
 * is actually audible (ExoPlayer's latency-corrected sink position).
 *
 * It also reports each new stream's format (with its tags) through [onStream] just before
 * that stream's first buffer arrives, which is where ReplayGain switches from song to song.
 */
@UnstableApi
class ClockedAudioSink(
    sink: AudioSink,
    private val clock: AudioClock,
    private val onStream: (Format) -> Unit = {},
    /** Called when the sink is flushed for a seek, before it forgets what was queued. */
    private val onFlush: () -> Unit = {},
) : ForwardingAudioSink(sink) {

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        onStream(inputFormat)
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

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
        clock.stagePtsUs = AudioClock.UNSET
        onFlush()
        super.flush()
    }
}
