package com.resono.player.audio.dsp

/**
 * Live readings from the audio thread for the meters on the Sound screen. Written once
 * per audio buffer, read by the UI on each frame; plain volatile fields, no locking.
 */
class DspMeters {
    /** Most gain reduction in the last buffer, in dB (0 or negative). */
    @Volatile
    var gainReductionDb: Float = 0f

    /** Loudest input to the compressor in the last buffer, in dBFS. */
    @Volatile
    var compressorInputDb: Float = -120f

    /** [System.nanoTime] of the last update; readings older than a moment mean "nothing playing". */
    @Volatile
    var updatedNanos: Long = 0L
}
