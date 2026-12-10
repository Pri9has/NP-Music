package com.resono.player.audio.formats

import kotlin.math.pow

/** An AIFF or AIFF-C file: uncompressed PCM, big-endian unless the AIFF-C type says otherwise. */
class AiffInfo(
    val channels: Int,
    val sampleFrames: Long,
    val bitsPerSample: Int,
    val sampleRate: Int,
    val encoding: Encoding,
    val dataStart: Long,
    /** Where an "ID3 " chunk's ID3v2 tag starts, or 0 (it may also follow the sound data). */
    val id3Offset: Long,
    val id3Length: Long,
    /** First byte after the sound data chunk, where trailing chunks (often ID3) begin. */
    val afterSoundData: Long,
) {
    enum class Encoding { BIG_ENDIAN, LITTLE_ENDIAN, FLOAT32_BE, FLOAT64_BE }

    val bytesPerSample: Int get() = when (encoding) {
        Encoding.FLOAT32_BE -> 4
        Encoding.FLOAT64_BE -> 8
        else -> (bitsPerSample + 7) / 8
    }
    val bytesPerFrame: Int get() = bytesPerSample * channels
    val dataLength: Long get() = sampleFrames * bytesPerFrame
    val durationUs: Long get() = if (sampleRate > 0) sampleFrames * 1_000_000L / sampleRate else 0L

    companion object {
        fun sniff(head: ByteArray): Boolean =
            head.size >= 12 && head.startsWith("FORM") && (head.startsWith("AIFF", 8) || head.startsWith("AIFC", 8))

        /**
         * Parses the chunk list in [head]. The sound data usually follows the small header
         * chunks; chunks after it (an ID3 tag, say) start at [afterSoundData].
         */
        fun parse(head: ByteArray): AiffInfo {
            if (!sniff(head)) throw FormatException("Not an AIFF file")
            val isAifc = head.startsWith("AIFC", 8)
            var p = 12
            var channels = 0
            var frames = 0L
            var bits = 0
            var rate = 0
            var encoding = Encoding.BIG_ENDIAN
            var dataStart = -1L
            var id3Offset = 0L
            var id3Length = 0L
            var afterSound = 0L
            while (p + 8 <= head.size) {
                val id = head.tag(p)
                val size = head.be32(p + 4)
                val body = p + 8
                when (id) {
                    "COMM" -> {
                        if (body + 18 > head.size) break
                        channels = head.be16(body)
                        frames = head.be32(body + 2)
                        bits = head.be16(body + 6)
                        rate = extendedToInt(head, body + 8)
                        if (isAifc && size >= 22 && body + 22 <= head.size) {
                            encoding = when (head.tag(body + 18)) {
                                "NONE", "twos", "in24", "in32" -> Encoding.BIG_ENDIAN
                                "sowt" -> Encoding.LITTLE_ENDIAN
                                "fl32", "FL32" -> Encoding.FLOAT32_BE
                                "fl64", "FL64" -> Encoding.FLOAT64_BE
                                else -> throw FormatException("Compressed AIFF-C (${head.tag(body + 18).trim()}) isn't supported")
                            }
                        }
                    }
                    "SSND" -> {
                        if (body + 8 > head.size) break
                        dataStart = body + 8 + head.be32(body)
                        afterSound = body + size + (size and 1)
                    }
                    "ID3 ", "id3 " -> {
                        id3Offset = body.toLong()
                        id3Length = size
                    }
                }
                // Everything we need is known: stop before walking through the audio.
                if (dataStart >= 0 && channels > 0) break
                p = (body + size + (size and 1)).toInt()
                if (size < 0 || p < 0) break
            }
            if (channels <= 0 || rate <= 0) throw FormatException("AIFF COMM chunk not found")
            if (dataStart < 0) throw FormatException("AIFF sound data not found")
            if (encoding == Encoding.BIG_ENDIAN || encoding == Encoding.LITTLE_ENDIAN) {
                if (bits !in 8..32) throw FormatException("$bits-bit AIFF isn't supported")
            }
            return AiffInfo(channels, frames, bits, rate, encoding, dataStart, id3Offset, id3Length, afterSound)
        }

        /** The 80-bit IEEE extended float AIFF uses for its sample rate, as an int. */
        internal fun extendedToInt(b: ByteArray, at: Int): Int {
            val exponent = (b.be16(at) and 0x7FFF) - 16383
            val mantissa = b.be64(at + 2)
            if (mantissa == 0L) return 0
            // mantissa is a 64-bit fraction with the binary point after its top bit.
            val value = (mantissa ushr 11).toDouble() * 2.0.pow(exponent - 52)
            return Math.round(value).toInt()
        }
    }
}

/**
 * Converts AIFF sample data to what the player takes: 8-bit signed becomes unsigned, floats
 * become little-endian 32-bit floats. Other encodings pass through (Media3 plays big-endian
 * PCM directly).
 */
object AiffSamples {
    /** Converts [len] bytes of [data] in place (or into [out] for 64-bit floats); returns the output length. */
    fun convert(info: AiffInfo, data: ByteArray, len: Int, out: ByteArray): Int = when {
        info.encoding == AiffInfo.Encoding.FLOAT32_BE -> {
            var i = 0
            while (i + 3 < len) {
                out[i] = data[i + 3]; out[i + 1] = data[i + 2]; out[i + 2] = data[i + 1]; out[i + 3] = data[i]
                i += 4
            }
            i
        }
        info.encoding == AiffInfo.Encoding.FLOAT64_BE -> {
            var i = 0
            var o = 0
            while (i + 7 < len) {
                val f = java.lang.Double.longBitsToDouble(data.be64(i)).toFloat()
                putLe32(out, o, java.lang.Float.floatToRawIntBits(f).toLong())
                i += 8
                o += 4
            }
            o
        }
        info.bytesPerSample == 1 -> {
            for (i in 0 until len) out[i] = (data[i].toInt() xor 0x80).toByte()
            len
        }
        else -> {
            System.arraycopy(data, 0, out, 0, len)
            len
        }
    }
}
