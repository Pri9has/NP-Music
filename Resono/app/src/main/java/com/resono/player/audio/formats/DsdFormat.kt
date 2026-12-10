package com.resono.player.audio.formats

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** A DSD file (Sony DSF or Philips DSDIFF/DFF): where the 1-bit stream lies and how it is laid out. */
class DsdInfo(
    val isDff: Boolean,
    val channels: Int,
    /** 1-bit samples per second per channel: 2 822 400 for DSD64. */
    val dsdRate: Int,
    /** DSF stores bit 0 first when its "bits per sample" is 1; DFF is always MSB first. */
    val lsbFirst: Boolean,
    val dataStart: Long,
    /** Bytes of DSD data, all channels. */
    val dataLength: Long,
    /** DSF stores each channel in blocks of this many bytes; DFF interleaves single bytes (1). */
    val blockSizePerChannel: Int,
    /** 1-bit samples per channel. */
    val sampleCount: Long,
    /** Where the tags are (DSF's ID3v2, DFF's ID3 chunk), or 0. */
    val tagOffset: Long,
    val tagLength: Long,
) {
    /** PCM rate we convert to: 88.2 kHz for the 44.1 kHz family, 96 kHz for the 48 kHz family. */
    val pcmRate: Int get() = if (dsdRate % 44100 == 0) 88200 else 96000
    val decimation: Int get() = dsdRate / pcmRate
    val pcmFrames: Long get() = sampleCount / decimation
    val durationUs: Long get() = sampleCount * 1_000_000L / dsdRate

    /** "DSD64", "DSD128", … */
    val label: String get() = "DSD" + dsdRate / (if (dsdRate % 44100 == 0) 44100 else 48000)

    /** Bytes per block group (one block from every channel); the unit DSF data is read in. */
    val groupBytes: Int get() = blockSizePerChannel * channels

    companion object {
        fun sniff(head: ByteArray): Boolean =
            (head.startsWith("DSD ") && head.size >= 32 && head.startsWith("fmt ", 28)) ||
                (head.startsWith("FRM8") && head.size >= 16 && head.startsWith("DSD ", 12))

        /**
         * Parses the header in [head]. DSF headers are 92 bytes; DFF headers are usually under
         * a few kB but [fileLength] lets us find the tag chunk after the audio.
         */
        fun parse(head: ByteArray, fileLength: Long): DsdInfo =
            if (head.startsWith("DSD ")) parseDsf(head) else parseDff(head, fileLength)

        private fun parseDsf(head: ByteArray): DsdInfo {
            if (head.size < 92 || !head.startsWith("fmt ", 28)) throw FormatException("Not a DSF file")
            val metadata = head.le64(20)
            val fmtSize = head.le64(32).toInt()
            if (head.le32(44) != 0L) throw FormatException("Unsupported DSF format")
            val channels = head.le32(52).toInt()
            val rate = head.le32(56).toInt()
            val bits = head.le32(60).toInt()
            val samples = head.le64(64)
            val block = head.le32(72).toInt()
            val dataChunk = 28 + fmtSize
            if (head.size < dataChunk + 12 || !head.startsWith("data", dataChunk)) throw FormatException("DSF data chunk not found")
            val dataLength = head.le64(dataChunk + 4) - 12
            check(channels, rate, block)
            if (bits != 1 && bits != 8) throw FormatException("Damaged DSF header")
            return DsdInfo(
                isDff = false, channels = channels, dsdRate = rate, lsbFirst = bits == 1,
                dataStart = (dataChunk + 12).toLong(), dataLength = dataLength,
                blockSizePerChannel = block, sampleCount = samples,
                tagOffset = metadata, tagLength = 0,
            )
        }

        private fun parseDff(head: ByteArray, fileLength: Long): DsdInfo {
            var p = 16
            var rate = 0
            var channels = 0
            var compression = "DSD "
            var dataStart = -1L
            var dataLength = 0L
            var tagOffset = 0L
            var tagLength = 0L
            while (p + 12 <= head.size) {
                val id = head.tag(p)
                val size = head.be64(p + 4)
                val body = p + 12
                when (id) {
                    "PROP" -> {
                        var q = body + 4 // "SND "
                        val end = minOf((body + size).toInt(), head.size)
                        while (q + 12 <= end) {
                            val sub = head.tag(q)
                            val subSize = head.be64(q + 4).toInt()
                            val subBody = q + 12
                            when (sub) {
                                "FS  " -> rate = head.be32(subBody).toInt()
                                "CHNL" -> channels = head.be16(subBody)
                                "CMPR" -> compression = head.tag(subBody)
                            }
                            q = subBody + subSize + (subSize and 1)
                        }
                    }
                    "DSD ", "DST " -> {
                        if (id == "DST ") compression = "DST "
                        dataStart = body.toLong()
                        dataLength = size
                        // The audio is usually followed by DIIN and ID3 chunks; look for ID3 at the end.
                        break
                    }
                }
                p = (body + size + (size and 1)).toInt()
                if (size < 0 || p < 0) break
            }
            if (compression != "DSD ") throw FormatException("DST-compressed DFF files aren't supported")
            if (dataStart < 0) throw FormatException("DFF audio chunk not found")
            check(channels, rate, 1)
            val afterData = dataStart + dataLength + (dataLength and 1)
            if (fileLength > afterData) {
                tagOffset = afterData // the caller scans from here for an "ID3 " chunk
                tagLength = fileLength - afterData
            }
            return DsdInfo(
                isDff = true, channels = channels, dsdRate = rate, lsbFirst = false,
                dataStart = dataStart, dataLength = dataLength, blockSizePerChannel = 1,
                sampleCount = dataLength * 8 / channels, tagOffset = tagOffset, tagLength = tagLength,
            )
        }

        private fun check(channels: Int, rate: Int, block: Int) {
            if (channels !in 1..6) throw FormatException("DSD files with $channels channels aren't supported")
            if (rate < 2_822_400 || rate > 24_576_000 || (rate % 44100 != 0 && rate % 48000 != 0)) {
                throw FormatException("Unsupported DSD rate $rate")
            }
            if (block <= 0 || block > 1 shl 20) throw FormatException("Damaged DSD header")
        }
    }
}

/**
 * Turns 1-bit DSD into PCM: a linear-phase low-pass FIR (Kaiser window, about 100 dB stop
 * band) evaluated straight on the bytes through per-byte lookup tables, keeping one output
 * sample per [decimation] input bits. The pass band is flat to beyond 20 kHz; DSD's shaped
 * noise above ~58 kHz is removed before it can fold back into the audible range.
 *
 * Feed each channel the same number of bytes, then [drain] interleaved float frames.
 */
class DsdDecimator(
    private val channels: Int,
    private val decimation: Int,
    lsbFirst: Boolean,
    /** Gain applied before the soft limiter; DSD's 0 dB reference is half of full scale. */
    private val gain: Float = 2f,
) {
    init {
        require(decimation >= 8 && decimation % 8 == 0) { "Decimation must be a multiple of 8" }
    }

    private val stride = decimation / 8
    private val span = 2 * decimation // filter length in bytes (16 × decimation taps)
    private val table = tables(decimation, lsbFirst)
    private val silence: Byte = if (lsbFirst) 0x96.toByte() else 0x69.toByte()
    private var work = Array(channels) { ByteArray(span * 4) }
    private val filled = IntArray(channels)

    init {
        reset()
    }

    /** Clears the filter history (to DSD silence), for the start of the stream or after a seek. */
    fun reset() {
        for (ch in 0 until channels) {
            java.util.Arrays.fill(work[ch], 0, span - stride, silence)
            filled[ch] = span - stride
        }
    }

    /** Adds [count] bytes of channel [channel], taken from [src] at [offset] and every [step] bytes after. */
    fun feed(channel: Int, src: ByteArray, offset: Int, count: Int, step: Int = 1) {
        var buf = work[channel]
        val n = filled[channel]
        if (n + count > buf.size) {
            buf = buf.copyOf(maxOf(buf.size * 2, n + count))
            work[channel] = buf
        }
        if (step == 1) {
            System.arraycopy(src, offset, buf, n, count)
        } else {
            var s = offset
            for (i in n until n + count) {
                buf[i] = src[s]
                s += step
            }
        }
        filled[channel] = n + count
    }

    /** Frames [drain] would produce now. */
    fun available(): Int = ((filled.minOrNull() ?: 0) - span) / stride + 1

    /** Writes up to out.size / channels interleaved frames into [out]; returns the frame count. */
    fun drain(out: FloatArray): Int {
        val frames = minOf(available(), out.size / channels).coerceAtLeast(0)
        if (frames == 0) return 0
        val t = table
        for (ch in 0 until channels) {
            val buf = work[ch]
            var o = ch
            var base = 0
            for (f in 0 until frames) {
                var acc = 0f
                var ti = 0
                for (j in base until base + span) {
                    acc += t[ti + (buf[j].toInt() and 0xFF)]
                    ti += 256
                }
                out[o] = limit(acc * gain)
                o += channels
                base += stride
            }
            // Keep the bytes the next outputs still need.
            val used = frames * stride
            val keep = filled[ch] - used
            System.arraycopy(buf, used, buf, 0, keep)
            filled[ch] = keep
        }
        return frames
    }

    companion object {
        private const val CUTOFF_HZ = 40_000.0
        private const val KAISER_BETA = 10.06 // ~100 dB stop band
        private const val KNEE = 0.89f

        private val cache = HashMap<Long, FloatArray>()

        /** Gentle limiter: unity below the knee, rounding off to ±1 above it. */
        private fun limit(x: Float): Float {
            val a = abs(x)
            if (a <= KNEE) return x
            val over = (KNEE + (1f - KNEE) * tanh((a - KNEE) / (1f - KNEE)))
            return if (x < 0) -over else over
        }

        /** Per-byte lookup tables: table[j * 256 + b] is the filter's response to byte b at position j. */
        @Synchronized
        internal fun tables(decimation: Int, lsbFirst: Boolean): FloatArray {
            val key = decimation.toLong() shl 1 or (if (lsbFirst) 1L else 0L)
            cache[key]?.let { return it }
            val taps = taps(decimation)
            val span = taps.size / 8
            val out = FloatArray(span * 256)
            for (j in 0 until span) {
                for (b in 0 until 256) {
                    var sum = 0.0
                    for (i in 0 until 8) {
                        val bit = if (lsbFirst) (b shr i) and 1 else (b shr (7 - i)) and 1
                        sum += taps[8 * j + i] * (if (bit == 1) 1.0 else -1.0)
                    }
                    out[j * 256 + b] = sum.toFloat()
                }
            }
            cache[key] = out
            return out
        }

        /** The FIR, 16 × [decimation] taps long, normalised to unity gain at DC. */
        internal fun taps(decimation: Int): DoubleArray {
            val length = 16 * decimation
            // Designed relative to the output rate, so every DSD rate gets the same response in Hz.
            val fc = CUTOFF_HZ / (88200.0 * decimation)
            val mid = (length - 1) / 2.0
            val h = DoubleArray(length)
            val i0Beta = besselI0(KAISER_BETA)
            for (k in 0 until length) {
                val x = k - mid
                val sinc = if (x == 0.0) 2 * fc else sin(2 * PI * fc * x) / (PI * x)
                val r = 2.0 * k / (length - 1) - 1.0
                h[k] = sinc * besselI0(KAISER_BETA * sqrt(1 - r * r)) / i0Beta
            }
            val sum = h.sum()
            for (k in h.indices) h[k] /= sum
            return h
        }

        private fun besselI0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            var k = 1
            while (term > 1e-12 * sum) {
                val q = x / (2 * k)
                term *= q * q
                sum += term
                k++
            }
            return sum
        }
    }
}
