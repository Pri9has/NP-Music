package com.resono.player.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider

/**
 * The size of Android's audio buffer. With crossfade on it holds at least half a second
 * (instead of a quarter), so the step from one song to the next, when the next song's decoder
 * is being set up, has room to finish before the buffer runs dry. Read when the audio output
 * is set up; with crossfade off, effects such as the equalizer respond a little faster.
 */
@UnstableApi
class CrossfadeBufferSize(private val crossfadeOn: () -> Boolean) : DefaultAudioSink.AudioTrackBufferSizeProvider {
    private val normal = DefaultAudioTrackBufferSizeProvider.Builder().build()
    private val roomy = DefaultAudioTrackBufferSizeProvider.Builder().setMinPcmBufferDurationUs(500_000).build()

    override fun getBufferSizeInBytes(
        minBufferSizeInBytes: Int,
        encoding: Int,
        outputMode: Int,
        pcmFrameSize: Int,
        sampleRate: Int,
        bitrate: Int,
        maxAudioTrackPlaybackSpeed: Double,
    ): Int = (if (crossfadeOn()) roomy else normal).getBufferSizeInBytes(
        minBufferSizeInBytes, encoding, outputMode, pcmFrameSize, sampleRate, bitrate, maxAudioTrackPlaybackSpeed,
    )
}
