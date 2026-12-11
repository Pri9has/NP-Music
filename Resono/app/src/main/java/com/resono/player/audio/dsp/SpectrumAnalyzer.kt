package com.resono.player.audio.dsp

import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Playback timing shared between the audio sink (writer, playback thread) and the
 * UI (reader). Positions use the sink's presentation timeline, so analysed audio
 * can be matched to what is actually coming out of the speaker, including the
 * audio buffer and Bluetooth latency that ExoPlayer already accounts for.
 */
class AudioClock {
    /** Presentation time of the buffer most recently handed to the sink. */
    @Volatile var inputPtsUs: Long = 0L

    /**
     * Presentation time of the first frame the transition stage last passed on to the DSP. It
     * trails [inputPtsUs] while that stage keeps a crossfade reserve.
     */
    @Volatile var stagePtsUs: Long = UNSET

    /** Position currently audible, and the System.nanoTime() when it was read. */
    @Volatile var positionUs: Long = UNSET
    @Volatile var positionNanos: Long = 0L

    /** Audible position now, extrapolated briefly from the last reading. */
    fun estimatePlayingUs(nowNanos: Long, speed: Float): Long {
        val position = positionUs
        if (position == UNSET) return UNSET
        val elapsedUs = ((nowNanos - positionNanos) / 1_000L).coerceIn(0L, MAX_EXTRAPOLATION_US)
        return position + (elapsedUs * speed).toLong()
    }

    companion object {
        const val UNSET = Long.MIN_VALUE
        private const val MAX_EXTRAPOLATION_US = 250_000L
    }
}

/**
 * Real-time spectrum analysis of the audio being played. The DSP stage feeds it
 * mono samples; it runs a Hann-windowed FFT (~46 ms window, 50 % overlap) and
 * reduces each frame to five frequency bands plus overall loudness, each
 * normalised to 0..1 with a per-band adaptive peak so quiet and loud tracks both
 * use the full range. Every frame is stamped with its presentation time so the UI
 * can show the frame that is audible right now.
 *
 * Analysis only runs while someone has called [acquire] (the Now Playing screen is
 * visible), so it costs nothing in the background.
 */
class SpectrumAnalyzer {
    private val users = AtomicInteger(0)
    val isEnabled: Boolean get() = users.get() > 0

    fun acquire() {
        users.incrementAndGet()
    }

    fun release() {
        users.updateAndGet { max(0, it - 1) }
    }

    private val fineUsers = AtomicInteger(0)

    /**
     * Also computes a detailed spectrum ([FINE_BANDS] log-spaced bands from 20 Hz to
     * 20 kHz) for the equalizer screen. Pair with [releaseFine].
     */
    fun acquireFine() {
        fineUsers.incrementAndGet()
        acquire()
    }

    fun releaseFine() {
        fineUsers.updateAndGet { max(0, it - 1) }
        release()
    }

    // region Audio-thread state
    private var sampleRate = 0
    private var size = 0
    private var hop = 0
    private var hann = DoubleArray(0)
    private var ring = DoubleArray(0)
    private var re = DoubleArray(0)
    private var im = DoubleArray(0)
    private var ringPos = 0
    private var filled = 0
    private var sinceLast = 0
    private val bandStart = IntArray(BANDS)
    private val bandEnd = IntArray(BANDS)
    private val peakDb = DoubleArray(BANDS + 1)
    private var anchorPtsUs = 0L
    private var anchored = false
    private var samplesSinceAnchor = 0L
    // endregion

    // region Published history (guarded by lock)
    private val lock = Any()
    private val historyPts = LongArray(HISTORY)
    private val historyLevels = Array(HISTORY) { FloatArray(BANDS + 1) }

    // Detailed spectrum for the equalizer screen: smoothed dBFS per band, newest only.
    private val fineStart = IntArray(FINE_BANDS)
    private val fineEnd = IntArray(FINE_BANDS)
    private val fineWork = FloatArray(FINE_BANDS)
    private val fineLevels = FloatArray(FINE_BANDS) { FINE_FLOOR_DB }
    private var fineNanos = 0L
    private var historyHead = 0
    private var historyCount = 0
    // endregion

    /** Call when the stream format is known (after each flush). Also resets. */
    fun configure(sampleRate: Int) {
        if (sampleRate <= 0) return
        this.sampleRate = sampleRate
        size = Integer.highestOneBit(max(256, sampleRate / 21)) // 2048 at 44.1/48 kHz
        hop = size / 2
        hann = DoubleArray(size) { 0.5 - 0.5 * cos(2.0 * PI * it / (size - 1)) }
        ring = DoubleArray(size)
        re = DoubleArray(size)
        im = DoubleArray(size)
        val binHz = sampleRate.toDouble() / size
        val nyquistBin = size / 2
        for (b in 0 until BANDS) {
            bandStart[b] = (BAND_EDGES_HZ[b] / binHz).roundToInt().coerceIn(1, nyquistBin - 1)
            bandEnd[b] = (BAND_EDGES_HZ[b + 1] / binHz).roundToInt().coerceIn(bandStart[b] + 1, nyquistBin)
        }
        for (b in 0 until FINE_BANDS) {
            val lo = FINE_MIN_HZ * (FINE_MAX_HZ / FINE_MIN_HZ).pow(b.toDouble() / FINE_BANDS)
            val hi = FINE_MIN_HZ * (FINE_MAX_HZ / FINE_MIN_HZ).pow((b + 1).toDouble() / FINE_BANDS)
            fineStart[b] = (lo / binHz).roundToInt().coerceIn(1, nyquistBin - 1)
            fineEnd[b] = (hi / binHz).roundToInt().coerceIn(fineStart[b] + 1, nyquistBin)
        }
        peakDb.fill(PEAK_FLOOR_DB)
        reset()
    }

    /** Drops buffered audio and published frames (after a seek or flush). */
    fun reset() {
        ringPos = 0
        filled = 0
        sinceLast = 0
        anchored = false
        samplesSinceAnchor = 0
        ring.fill(0.0)
        synchronized(lock) { historyCount = 0 }
    }

    /**
     * Presentation time of the next sample to be fed. Small disagreements with the
     * running sample count are ignored so timestamps stay smooth; real jumps
     * (track changes without a flush) re-anchor.
     */
    fun anchor(ptsUs: Long) {
        if (sampleRate <= 0) return
        if (anchored) {
            val predicted = anchorPtsUs + samplesSinceAnchor * 1_000_000L / sampleRate
            if (abs(ptsUs - predicted) < REANCHOR_TOLERANCE_US) return
        }
        anchorPtsUs = ptsUs
        samplesSinceAnchor = 0
        anchored = true
    }

    /** Feeds one mono sample in -1..1. Called on the playback thread. */
    fun feed(sample: Double) {
        if (size == 0) return
        ring[ringPos] = sample
        ringPos = if (ringPos + 1 == size) 0 else ringPos + 1
        samplesSinceAnchor++
        if (filled < size) filled++
        if (filled == size && ++sinceLast >= hop) {
            sinceLast = 0
            analyse()
        }
    }

    private fun analyse() {
        var energy = 0.0
        for (i in 0 until size) {
            val s = ring[(ringPos + i) % size] // oldest sample first
            energy += s * s
            re[i] = s * hann[i]
            im[i] = 0.0
        }
        fft(re, im)

        val levels = FloatArray(BANDS + 1)
        // A full-scale sine of amplitude A gives |X|² ≈ A²·N²/16 with a Hann window.
        val scale = 16.0 / (size.toDouble() * size)
        for (b in 0 until BANDS) {
            var power = 0.0
            for (k in bandStart[b] until bandEnd[b]) power += re[k] * re[k] + im[k] * im[k]
            levels[b] = normalise(b, 10.0 * log10(power * scale + 1e-12))
        }
        levels[BANDS] = normalise(BANDS, 10.0 * log10(2.0 * energy / size + 1e-12))

        if (fineUsers.get() > 0) analyseFine(scale)

        val centreUs = anchorPtsUs + (samplesSinceAnchor - size / 2) * 1_000_000L / sampleRate
        synchronized(lock) {
            historyPts[historyHead] = centreUs
            levels.copyInto(historyLevels[historyHead])
            historyHead = (historyHead + 1) % HISTORY
            if (historyCount < HISTORY) historyCount++
        }
    }

    /** Fills the detailed bands from the current FFT, rising fast and falling smoothly like a meter. */
    private fun analyseFine(scale: Double) {
        val frameSeconds = hop.toDouble() / sampleRate
        val fall = (FINE_FALL_DB_PER_S * frameSeconds).toFloat()
        for (b in 0 until FINE_BANDS) {
            var power = 0.0
            for (k in fineStart[b] until fineEnd[b]) power = max(power, re[k] * re[k] + im[k] * im[k])
            fineWork[b] = (10.0 * log10(power * scale + 1e-14)).toFloat().coerceAtLeast(FINE_FLOOR_DB)
        }
        synchronized(lock) {
            for (b in 0 until FINE_BANDS) {
                val target = fineWork[b]
                val current = fineLevels[b]
                fineLevels[b] = if (target > current) current + (target - current) * 0.6f else max(target, current - fall)
            }
            fineNanos = System.nanoTime()
        }
    }

    /**
     * Copies the detailed spectrum (dBFS per band, low to high) into [out]. Returns false
     * when nothing has been analysed recently (paused or not playing).
     */
    fun fineSpectrum(out: FloatArray): Boolean = synchronized(lock) {
        if (System.nanoTime() - fineNanos > STALE_US * 1_000L) return@synchronized false
        fineLevels.copyInto(out, endIndex = min(out.size, FINE_BANDS))
        true
    }

    private fun normalise(index: Int, db: Double): Float {
        val decay = PEAK_DECAY_DB_PER_S * hop / sampleRate
        peakDb[index] = max(max(db, peakDb[index] - decay), PEAK_FLOOR_DB)
        if (db < SILENCE_DB) return 0f
        val level = ((db - (peakDb[index] - RANGE_DB)) / RANGE_DB).coerceIn(0.0, 1.0)
        return level.pow(1.3).toFloat()
    }

    /**
     * Writes the band levels (indices 0..4, bass to treble) and loudness (index 5)
     * of the audio audible now into [out]. Returns false when there is no current
     * frame (paused, buffering, just seeked).
     */
    fun sample(clock: AudioClock, speed: Float, out: FloatArray, nowNanos: Long = System.nanoTime()): Boolean {
        val playing = clock.estimatePlayingUs(nowNanos, speed)
        if (playing == AudioClock.UNSET) return false
        return levelsAt(playing, out)
    }

    /** Levels of the newest frame at or before [ptsUs]. */
    fun levelsAt(ptsUs: Long, out: FloatArray): Boolean = synchronized(lock) {
        var best = -1
        var bestPts = Long.MIN_VALUE
        for (i in 0 until historyCount) {
            val idx = (historyHead - 1 - i + HISTORY) % HISTORY
            val p = historyPts[idx]
            if (p in (bestPts + 1)..ptsUs) {
                best = idx
                bestPts = p
            }
        }
        if (best < 0 || ptsUs - bestPts > STALE_US) return@synchronized false
        historyLevels[best].copyInto(out, endIndex = min(out.size, BANDS + 1))
        true
    }

    companion object {
        const val BANDS = 5
        const val FINE_BANDS = 64
        const val FINE_MIN_HZ = 20.0
        const val FINE_MAX_HZ = 20_000.0
        const val FINE_FLOOR_DB = -90f
        private const val FINE_FALL_DB_PER_S = 36.0

        /** Bass, low-mid, mid, presence, treble. */
        private val BAND_EDGES_HZ = doubleArrayOf(30.0, 120.0, 400.0, 1_500.0, 5_000.0, 16_000.0)
        private const val HISTORY = 96
        private const val STALE_US = 300_000L
        private const val REANCHOR_TOLERANCE_US = 40_000L
        private const val PEAK_FLOOR_DB = -45.0
        private const val PEAK_DECAY_DB_PER_S = 12.0
        private const val RANGE_DB = 30.0
        private const val SILENCE_DB = -70.0

        /** In-place iterative radix-2 FFT; [re] and [im] sizes must be equal powers of two. */
        fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit
                if (i < j) {
                    val tr = re[i]; re[i] = re[j]; re[j] = tr
                    val ti = im[i]; im[i] = im[j]; im[j] = ti
                }
            }
            var len = 2
            while (len <= n) {
                val angle = -2.0 * PI / len
                val wr = cos(angle)
                val wi = sin(angle)
                val half = len / 2
                var start = 0
                while (start < n) {
                    var cr = 1.0
                    var ci = 0.0
                    for (k in 0 until half) {
                        val a = start + k
                        val b = a + half
                        val vr = re[b] * cr - im[b] * ci
                        val vi = re[b] * ci + im[b] * cr
                        re[b] = re[a] - vr
                        im[b] = im[a] - vi
                        re[a] += vr
                        im[a] += vi
                        val next = cr * wr - ci * wi
                        ci = cr * wi + ci * wr
                        cr = next
                    }
                    start += len
                }
                len = len shl 1
            }
        }
    }
}
