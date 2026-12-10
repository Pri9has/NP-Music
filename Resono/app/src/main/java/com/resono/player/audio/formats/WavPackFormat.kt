package com.resono.player.audio.formats

/** One WavPack block header (the first 32 bytes of every block). */
class WavPackBlock(
    /** Bytes in the whole block, header included. */
    val totalBytes: Int,
    val version: Int,
    /** Samples in the file; -1 when the encoder didn't know. */
    val totalSamples: Long,
    val blockIndex: Long,
    val samples: Long,
    val flags: Long,
) {
    val isInitial: Boolean get() = flags and FLAG_INITIAL != 0L
    val isFinal: Boolean get() = flags and FLAG_FINAL != 0L
    val isMono: Boolean get() = flags and FLAG_MONO != 0L
    val isFloat: Boolean get() = flags and FLAG_FLOAT != 0L
    val isDsd: Boolean get() = flags and FLAG_DSD != 0L
    val bytesPerSample: Int get() = (flags and 3L).toInt() + 1
    val rateIndex: Int get() = ((flags shr 23) and 0xF).toInt()

    companion object {
        const val HEADER_SIZE = 32
        private const val BLOCK_LIMIT = 1_047_576
        private const val FLAG_MONO = 0x4L
        private const val FLAG_FLOAT = 0x80L
        private const val FLAG_INITIAL = 0x800L
        private const val FLAG_FINAL = 0x1000L
        private const val FLAG_DSD = 0x80000000L

        /** The block header at [at] in [bytes], or null if there isn't a valid one. */
        fun parse(bytes: ByteArray, at: Int = 0): WavPackBlock? {
            if (at < 0 || bytes.size < at + HEADER_SIZE || !bytes.startsWith("wvpk", at)) return null
            val ckSize = bytes.le32(at + 4)
            if (ckSize < 24 || ckSize > BLOCK_LIMIT) return null
            val version = bytes.le16(at + 8)
            if (version < 0x402 || version > 0x410) return null
            val low = bytes.le32(at + 12)
            val total = if (low == 0xFFFFFFFFL) -1L else low + (bytes.u8(at + 11).toLong() shl 32)
            val index = bytes.le32(at + 16) + (bytes.u8(at + 10).toLong() shl 32)
            return WavPackBlock(
                totalBytes = (ckSize + 8).toInt(),
                version = version,
                totalSamples = total,
                blockIndex = index,
                samples = bytes.le32(at + 20),
                flags = bytes.le32(at + 24),
            )
        }
    }
}

/** Stream parameters of a WavPack file, read from its first audio block. */
class WavPackInfo(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val isFloat: Boolean,
    val isDsd: Boolean,
    /** Samples in the file, or -1 if unknown. */
    val totalSamples: Long,
    /** Where the first audio block starts. */
    val firstBlockPosition: Long,
) {
    val durationUs: Long get() = if (totalSamples > 0 && sampleRate > 0) totalSamples * 1_000_000L / sampleRate else -1L

    companion object {
        const val MIME = "audio/x-wavpack"
        private val RATES = intArrayOf(6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000, 64000, 88200, 96000, 192000, -1)
        private const val ID_CHANNEL_INFO = 0x0D
        private const val ID_SAMPLE_RATE = 0x27

        fun sniff(head: ByteArray): Boolean = WavPackBlock.parse(head, id3v2Size(head)) != null

        /**
         * Reads the parameters from [head], the start of the file. It must hold the first audio
         * block and, for files with more than two channels, the blocks that complete its frame.
         */
        fun parse(head: ByteArray): WavPackInfo {
            var at = id3v2Size(head)
            var block = WavPackBlock.parse(head, at) ?: throw FormatException("Not a WavPack file")
            // Blocks without samples (the stored WAV header) come first; skip them.
            while (block.samples == 0L) {
                at += block.totalBytes
                block = WavPackBlock.parse(head, at) ?: throw FormatException("No audio found in the WavPack file")
            }
            val first = at
            var rate = RATES[block.rateIndex]
            var channels = 0
            var channelInfo = 0
            // Walk this frame's blocks: channels add up across them; metadata may set the rate or count.
            var b: WavPackBlock = block
            while (true) {
                channels += if (b.isMono) 1 else 2
                forEachSubBlock(head, at, b) { id, offset, size ->
                    when (id) {
                        ID_SAMPLE_RATE -> if (size >= 3) rate = head.le24(offset)
                        ID_CHANNEL_INFO -> if (size >= 1 && channelInfo == 0) channelInfo = head.u8(offset)
                    }
                }
                if (b.isFinal) break
                at += b.totalBytes
                b = WavPackBlock.parse(head, at) ?: throw FormatException("WavPack frame is incomplete")
            }
            if (channelInfo > 0) channels = channelInfo
            if (rate <= 0) throw FormatException("Unknown WavPack sample rate")
            return WavPackInfo(
                sampleRate = rate,
                channels = channels,
                bitsPerSample = block.bytesPerSample * 8,
                isFloat = block.isFloat,
                isDsd = block.isDsd,
                totalSamples = block.totalSamples,
                firstBlockPosition = first.toLong(),
            )
        }

        /** Calls [action] with (id, data offset, data size) for each metadata sub-block of [block] at [at]. */
        private inline fun forEachSubBlock(bytes: ByteArray, at: Int, block: WavPackBlock, action: (Int, Int, Int) -> Unit) {
            var p = at + WavPackBlock.HEADER_SIZE
            val end = minOf(at + block.totalBytes, bytes.size)
            while (p + 2 <= end) {
                val id = bytes.u8(p)
                var size: Int
                var dataAt: Int
                if (id and 0x80 != 0) {
                    if (p + 4 > end) break
                    size = bytes.le24(p + 1) * 2
                    dataAt = p + 4
                } else {
                    size = bytes.u8(p + 1) * 2
                    dataAt = p + 2
                }
                val stored = size
                if (id and 0x40 != 0 && size > 0) size -= 1
                if (dataAt + size > end) break
                action(id and 0x3F, dataAt, size)
                p = dataAt + stored
            }
        }
    }
}
