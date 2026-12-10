package com.resono.player.audio.formats

/**
 * A Monkey's Audio (.ape) file: the stream parameters and where each frame lies.
 *
 * Frames are handed to FFmpeg's "ape" decoder in the layout it expects: a little-endian
 * block count and a start offset, then the frame bytes from a 4-byte aligned position.
 * Frames are large (up to ~27 s of audio), so the extractor trims the first frame after a
 * seek (see [DecoderTrim]) instead of starting at the frame boundary.
 */
class ApeInfo private constructor(
    val version: Int,
    val compressionLevel: Int,
    val formatFlags: Int,
    val channels: Int,
    val sampleRate: Int,
    val bitsPerSample: Int,
    val blocksPerFrame: Int,
    val finalFrameBlocks: Int,
    val totalFrames: Int,
    private val positions: LongArray,
    private val sizes: LongArray,
    private val skips: LongArray,
) {
    val totalSamples: Long get() = (totalFrames - 1L) * blocksPerFrame + finalFrameBlocks
    val durationUs: Long get() = totalSamples * 1_000_000L / sampleRate

    /** The 6 bytes FFmpeg's decoder takes as extradata: version, compression level, flags. */
    val extraData: ByteArray
        get() = ByteArray(6).also {
            it[0] = version.toByte(); it[1] = (version shr 8).toByte()
            it[2] = compressionLevel.toByte(); it[3] = (compressionLevel shr 8).toByte()
            it[4] = formatFlags.toByte(); it[5] = (formatFlags shr 8).toByte()
        }

    /** The largest packet [framePacketSize] can return. */
    val maxPacketSize: Int get() = ((sizes.maxOrNull() ?: 0L) + PREFIX_SIZE).toInt()

    fun framePosition(frame: Int): Long = positions[frame]
    fun frameReadSize(frame: Int): Long = sizes[frame]
    fun frameBlocks(frame: Int): Int = if (frame == totalFrames - 1) finalFrameBlocks else blocksPerFrame
    fun frameStartSample(frame: Int): Long = frame.toLong() * blocksPerFrame
    fun frameForSample(sample: Long): Int = (sample / blocksPerFrame).coerceIn(0, totalFrames - 1L).toInt()

    /** Bytes of frame [frame] that exist in a file of [fileLength] bytes. */
    fun frameDataSize(frame: Int, fileLength: Long): Int =
        minOf(sizes[frame], fileLength - positions[frame]).coerceAtLeast(0L).toInt()

    /** Writes the 8-byte packet prefix (block count, start offset) for [frame] into [out]. */
    fun writePrefix(out: ByteArray, at: Int, frame: Int) {
        putLe32(out, at, frameBlocks(frame).toLong())
        putLe32(out, at + 4, skips[frame])
    }

    companion object {
        const val MIME = "audio/x-ape"
        const val PREFIX_SIZE = 8
        private const val MIN_VERSION = 3800
        private const val MAX_VERSION = 3990
        private const val FLAG_8_BIT = 1
        private const val FLAG_PEAK_LEVEL = 4
        private const val FLAG_24_BIT = 8
        private const val FLAG_SEEK_ELEMENTS = 16
        private const val FLAG_CREATE_WAV_HEADER = 32

        /** True when [head] (the first bytes of a file) is a Monkey's Audio file. */
        fun sniff(head: ByteArray): Boolean {
            val at = id3v2Size(head)
            if (!head.startsWith("MAC ", at) || head.size < at + 6) return false
            return head.le16(at + 4) in MIN_VERSION..MAX_VERSION
        }

        /**
         * How many bytes from the start of the file [parse] needs, judged from [head]. Call
         * again with more bytes when the answer is larger than [head].
         */
        fun headerBytesNeeded(head: ByteArray): Int {
            val junk = id3v2Size(head)
            if (head.size < junk + 64) return junk + 64
            val version = head.le16(junk + 4)
            return if (version >= 3980) {
                val descriptor = head.le32(junk + 8)
                val seekTable = head.le32(junk + 16)
                checkedSize(junk + descriptor + 24 + seekTable)
            } else {
                val flags = head.le16(junk + 8)
                var header = 32L
                if (flags and FLAG_PEAK_LEVEL != 0) header += 4
                val totalFrames = head.le32(junk + 24)
                val seekTable = if (flags and FLAG_SEEK_ELEMENTS != 0) {
                    head.le32(junk + header.toInt()) * 4
                } else {
                    totalFrames * 4
                }
                if (flags and FLAG_SEEK_ELEMENTS != 0) header += 4
                val wavHeader = if (flags and FLAG_CREATE_WAV_HEADER == 0) head.le32(junk + 16) else 0L
                val bitTable = if (version < 3810) totalFrames else 0L
                checkedSize(junk + header + wavHeader + seekTable + bitTable)
            }
        }

        private fun checkedSize(size: Long): Int {
            if (size <= 0 || size > 16L * 1024 * 1024) throw FormatException("Damaged APE header")
            return size.toInt()
        }

        /** Parses the header region [head] (at least [headerBytesNeeded] bytes) of a file of [fileLength] bytes. */
        fun parse(head: ByteArray, fileLength: Long): ApeInfo {
            val junk = id3v2Size(head)
            if (!head.startsWith("MAC ", junk)) throw FormatException("Not a Monkey's Audio file")
            if (head.size < headerBytesNeeded(head)) throw FormatException("APE header is incomplete")
            val version = head.le16(junk + 4)
            if (version !in MIN_VERSION..MAX_VERSION) {
                throw FormatException("Monkey's Audio version ${version / 1000}.${(version % 1000) / 10} isn't supported")
            }

            val compression: Int
            val flags: Int
            val channels: Int
            val sampleRate: Int
            val bits: Int
            val blocksPerFrame: Int
            val finalFrameBlocks: Long
            val totalFrames: Long
            val firstFrame: Long
            val seekTableAt: Int
            val seekEntries: Long
            val wavTail: Long
            if (version >= 3980) {
                val descriptor = head.le32(junk + 8)
                val headerLength = head.le32(junk + 12)
                val seekTable = head.le32(junk + 16)
                val wavHeader = head.le32(junk + 20)
                wavTail = head.le32(junk + 32)
                val h = (junk + descriptor).toInt()
                compression = head.le16(h)
                flags = head.le16(h + 2)
                blocksPerFrame = head.le32(h + 4).toInt()
                finalFrameBlocks = head.le32(h + 8)
                totalFrames = head.le32(h + 12)
                bits = head.le16(h + 16)
                channels = head.le16(h + 18)
                sampleRate = head.le32(h + 20).toInt()
                seekTableAt = h + 24
                seekEntries = seekTable / 4
                firstFrame = junk + descriptor + headerLength + seekTable + wavHeader
            } else {
                compression = head.le16(junk + 6)
                flags = head.le16(junk + 8)
                channels = head.le16(junk + 10)
                sampleRate = head.le32(junk + 12).toInt()
                val wavHeader = head.le32(junk + 16)
                wavTail = head.le32(junk + 20)
                totalFrames = head.le32(junk + 24)
                finalFrameBlocks = head.le32(junk + 28)
                var headerLength = 32
                if (flags and FLAG_PEAK_LEVEL != 0) headerLength += 4
                val seekTable = if (flags and FLAG_SEEK_ELEMENTS != 0) head.le32(junk + headerLength) * 4 else totalFrames * 4
                if (flags and FLAG_SEEK_ELEMENTS != 0) headerLength += 4
                bits = when {
                    flags and FLAG_8_BIT != 0 -> 8
                    flags and FLAG_24_BIT != 0 -> 24
                    else -> 16
                }
                blocksPerFrame = when {
                    version >= 3950 -> 73728 * 4
                    version >= 3900 || compression >= 4000 -> 73728
                    else -> 9216
                }
                val storedWavHeader = if (flags and FLAG_CREATE_WAV_HEADER == 0) wavHeader else 0L
                seekTableAt = (junk + headerLength + storedWavHeader).toInt()
                seekEntries = seekTable / 4
                firstFrame = junk + headerLength + seekTable + wavHeader + if (version < 3810) totalFrames else 0L
            }

            if (totalFrames <= 0 || totalFrames > 1_000_000) throw FormatException("Damaged APE header")
            if (seekEntries < totalFrames) throw FormatException("APE seek table is too short")
            if (channels !in 1..2) throw FormatException("Only mono and stereo APE files are supported")
            if (bits != 8 && bits != 16 && bits != 24) throw FormatException("$bits-bit APE files aren't supported")
            if (sampleRate <= 0 || blocksPerFrame <= 0 || finalFrameBlocks <= 0 || finalFrameBlocks > blocksPerFrame) {
                throw FormatException("Damaged APE header")
            }

            val frames = totalFrames.toInt()
            val positions = LongArray(frames)
            val sizes = LongArray(frames)
            val skips = LongArray(frames)
            positions[0] = firstFrame
            for (i in 1 until frames) {
                positions[i] = head.le32(seekTableAt + 4 * i) + junk
                sizes[i - 1] = positions[i] - positions[i - 1]
                skips[i] = (positions[i] - positions[0]) and 3
            }
            var finalSize = if (fileLength > 0) fileLength - positions[frames - 1] - wavTail else 0L
            finalSize -= finalSize and 3
            if (finalSize <= 0) finalSize = finalFrameBlocks * 8
            sizes[frames - 1] = finalSize
            for (i in 0 until frames) {
                if (sizes[i] < 0) throw FormatException("Damaged APE seek table")
                positions[i] -= skips[i]
                sizes[i] = (sizes[i] + skips[i] + 3) and 3L.inv()
            }
            if (version < 3810) {
                val bitTableAt = seekTableAt + (seekEntries * 4).toInt()
                for (i in 0 until frames) {
                    val extraBits = head.u8(bitTableAt + i)
                    if (i > 0 && extraBits != 0) sizes[i - 1] += 4
                    skips[i] = (skips[i] shl 3) + extraBits
                }
            }
            if (sizes.any { it > 64L * 1024 * 1024 }) throw FormatException("Damaged APE seek table")

            return ApeInfo(
                version, compression, flags, channels, sampleRate, bits,
                blocksPerFrame, finalFrameBlocks.toInt(), frames, positions, sizes, skips,
            )
        }
    }
}

/**
 * Tells our FFmpeg decoder to drop the first samples of a packet. Big frames (APE, WavPack)
 * would otherwise make a seek land up to a frame early: the extractor puts this 8-byte
 * prefix on the first packet after a seek and stamps it with the seek time.
 */
object DecoderTrim {
    const val SIZE = 8
    /** "NMTR" as a little-endian int; never the start of an APE or WavPack packet. */
    const val MAGIC = 0x52544D4EL

    fun write(out: ByteArray, at: Int, samplesToDrop: Long) {
        putLe32(out, at, MAGIC)
        putLe32(out, at + 4, samplesToDrop.coerceIn(0, Int.MAX_VALUE.toLong()))
    }
}
