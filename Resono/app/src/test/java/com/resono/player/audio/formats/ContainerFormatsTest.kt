package com.resono.player.audio.formats

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Header parsing for APE, WavPack, DSF, DFF and AIFF on hand-built files. */
class ContainerFormatsTest {

    private class Buf {
        val out = ByteArrayOutputStream()
        fun tag(t: String) = apply { out.write(t.toByteArray(Charsets.ISO_8859_1)) }
        fun le16(v: Int) = apply { out.write(v); out.write(v shr 8) }
        fun le32(v: Long) = apply { for (i in 0 until 4) out.write((v shr (8 * i)).toInt()) }
        fun le64(v: Long) = apply { for (i in 0 until 8) out.write((v shr (8 * i)).toInt()) }
        fun be16(v: Int) = apply { out.write(v shr 8); out.write(v) }
        fun be32(v: Long) = apply { for (i in 3 downTo 0) out.write((v shr (8 * i)).toInt()) }
        fun be64(v: Long) = apply { for (i in 7 downTo 0) out.write((v shr (8 * i)).toInt()) }
        fun bytes(b: ByteArray) = apply { out.write(b) }
        fun zeros(n: Int) = apply { out.write(ByteArray(n)) }
        val size get() = out.size()
        fun build(): ByteArray = out.toByteArray()
    }

    /** A Monkey's Audio 3.99 header with [frames] frames of the given byte sizes. */
    private fun apeFile(frameSizes: IntArray, blocksPerFrame: Int = 73728, finalBlocks: Int = 1000): ByteArray {
        val seekTable = frameSizes.size * 4L
        val first = 52 + 24 + seekTable
        val b = Buf().tag("MAC ").le16(3990).le16(0)
            .le32(52).le32(24).le32(seekTable).le32(0).le32(0).le32(0).le32(0).zeros(16)
            .le16(2000).le16(0).le32(blocksPerFrame.toLong()).le32(finalBlocks.toLong()).le32(frameSizes.size.toLong())
            .le16(16).le16(2).le32(44100)
        var pos = first
        for (size in frameSizes) {
            b.le32(pos)
            pos += size
        }
        frameSizes.forEach { b.zeros(it) }
        return b.build()
    }

    @Test
    fun apeFramesAreAlignedAndSized() {
        val file = apeFile(intArrayOf(1001, 2002, 503))
        assertTrue(ApeInfo.sniff(file))
        assertEquals(52 + 24 + 12, ApeInfo.headerBytesNeeded(file))
        val info = ApeInfo.parse(file, file.size.toLong())
        assertEquals(3, info.totalFrames)
        assertEquals(2L * 73728 + 1000, info.totalSamples)
        assertEquals(88L, info.framePosition(0))
        // Frame 1 starts 1001 bytes after frame 0: 1 byte past a word boundary, so it starts 1 early.
        assertEquals(88L + 1000, info.framePosition(1))
        assertEquals(((2002 + 1 + 3) / 4 * 4).toLong(), info.frameReadSize(1))
        assertEquals(1000, info.frameBlocks(2))
        val prefix = ByteArray(8)
        info.writePrefix(prefix, 0, 1)
        assertArrayEquals(byteArrayOf(0, 32, 1, 0, 1, 0, 0, 0), prefix) // 73728 blocks, skip 1
        assertArrayEquals(byteArrayOf(0x96.toByte(), 0x0F, 0xD0.toByte(), 0x07, 0, 0), info.extraData)
        assertEquals(1, info.frameForSample(73728L + 5))
    }

    @Test
    fun apeAfterAnId3TagIsFound() {
        val id3 = Buf().tag("ID3").bytes(byteArrayOf(3, 0, 0, 0, 0, 0, 20)).zeros(20).build()
        val file = id3 + apeFile(intArrayOf(400, 400))
        assertTrue(ApeInfo.sniff(file))
        val info = ApeInfo.parse(file.copyOf(ApeInfo.headerBytesNeeded(file)), file.size.toLong())
        assertEquals(30L + 52 + 24 + 8, info.framePosition(0))
        assertEquals(30L + 52 + 24 + 8 + 400, info.framePosition(1))
    }

    @Test(expected = FormatException::class)
    fun apeMultichannelIsRefused() {
        val file = apeFile(intArrayOf(100)).also { it[52 + 18] = 6 }
        ApeInfo.parse(file, file.size.toLong())
    }

    private fun wvBlock(index: Long, samples: Long, flags: Long, total: Long = 44100, body: ByteArray = ByteArray(16)): ByteArray =
        Buf().tag("wvpk").le32(24L + body.size).le16(0x410).zeros(2).le32(total).le32(index).le32(samples).le32(flags).le32(0).bytes(body).build()

    @Test
    fun wavPackStereoFromFlags() {
        val rate44100 = 9L shl 23
        val flags = 1L or rate44100 or 0x800 or 0x1000 // 16-bit, initial + final
        val file = wvBlock(0, 0, flags) + wvBlock(0, 22050, flags)
        val info = WavPackInfo.parse(file)
        assertEquals(44100, info.sampleRate)
        assertEquals(2, info.channels)
        assertEquals(16, info.bitsPerSample)
        assertEquals(32L + 16, info.firstBlockPosition) // the empty (WAV header) block is skipped
        assertEquals(1_000_000L, info.durationUs)
    }

    @Test
    fun wavPackMultichannelAndCustomRate() {
        val custom = 15L shl 23
        // Sample-rate sub-block (id 0x27, 2 words): 1000 Hz.
        val rateSub = byteArrayOf(0x27, 2, 0xE8.toByte(), 0x03, 0, 0)
        val a = wvBlock(0, 100, 1L or custom or 0x800, body = rateSub)
        val b = wvBlock(0, 100, 1L or custom or 0x4) // mono middle block
        val c = wvBlock(0, 100, 1L or custom or 0x1000)
        val info = WavPackInfo.parse(a + b + c)
        assertEquals(1000, info.sampleRate)
        assertEquals(5, info.channels)
    }

    @Test
    fun dsfHeader() {
        val file = Buf().tag("DSD ").le64(28).le64(0).le64(0)
            .tag("fmt ").le64(52).le32(1).le32(0).le32(2).le32(2).le32(2_822_400).le32(1).le64(2_822_400).le32(4096).le32(0)
            .tag("data").le64(12 + 2 * 4096 * 87).build()
        assertTrue(DsdInfo.sniff(file))
        val info = DsdInfo.parse(file, file.size.toLong())
        assertEquals(2, info.channels)
        assertTrue(info.lsbFirst)
        assertEquals(92L, info.dataStart)
        assertEquals(88200, info.pcmRate)
        assertEquals(32, info.decimation)
        assertEquals(1_000_000L, info.durationUs)
        assertEquals("DSD64", info.label)
        assertEquals(8192, info.groupBytes)
    }

    @Test
    fun dffHeader() {
        val prop = Buf().tag("SND ")
            .tag("FS  ").be64(4).be32(5_644_800)
            .tag("CHNL").be64(10).be16(2).tag("SLFT").tag("SRGT")
            .tag("CMPR").be64(20).tag("DSD ").bytes(byteArrayOf(14)).tag("not compressed").bytes(byteArrayOf(0))
            .build()
        val audio = 5_644_800L / 8 * 2 // one second, two channels
        val file = Buf().tag("FRM8").be64(0).tag("DSD ")
            .tag("FVER").be64(4).be32(0x01050000)
            .tag("PROP").be64(prop.size.toLong()).bytes(prop)
            .tag("DSD ").be64(audio).build()
        val info = DsdInfo.parse(file, file.size + audio)
        assertTrue(info.isDff)
        assertFalse(info.lsbFirst)
        assertEquals(2, info.channels)
        assertEquals("DSD128", info.label)
        assertEquals(64, info.decimation)
        assertEquals(1_000_000L, info.durationUs)
        assertEquals(file.size.toLong(), info.dataStart)
    }

    @Test(expected = FormatException::class)
    fun dstCompressedDffIsRefused() {
        val prop = Buf().tag("SND ").tag("FS  ").be64(4).be32(2_822_400).tag("CHNL").be64(2).be16(2)
            .tag("CMPR").be64(4).tag("DST ").build()
        val file = Buf().tag("FRM8").be64(0).tag("DSD ").tag("PROP").be64(prop.size.toLong()).bytes(prop).tag("DST ").be64(100).build()
        DsdInfo.parse(file, file.size + 100L)
    }

    private fun aiff(kind: String, bits: Int, compression: String? = null): ByteArray {
        val comm = Buf().be16(2).be32(44100).be16(bits)
            .bytes(byteArrayOf(0x40, 0x0E, 0xAC.toByte(), 0x44, 0, 0, 0, 0, 0, 0)) // 44100 as 80-bit float
        if (compression != null) comm.tag(compression).bytes(byteArrayOf(0, 0))
        val commBytes = comm.build()
        val frames = 44100 * 2 * (bits / 8)
        return Buf().tag("FORM").be32(0).tag(kind)
            .tag("COMM").be32(commBytes.size.toLong()).bytes(commBytes)
            .tag("SSND").be32(8L + frames).be32(0).be32(0).zeros(16).build()
    }

    @Test
    fun aiffAndAifcHeaders() {
        val plain = AiffInfo.parse(aiff("AIFF", 16))
        assertEquals(44100, plain.sampleRate)
        assertEquals(2, plain.channels)
        assertEquals(AiffInfo.Encoding.BIG_ENDIAN, plain.encoding)
        assertEquals(1_000_000L, plain.durationUs)
        assertEquals(12L + 8 + 18 + 16, plain.dataStart)
        assertEquals(AiffInfo.Encoding.LITTLE_ENDIAN, AiffInfo.parse(aiff("AIFC", 16, "sowt")).encoding)
        assertEquals(AiffInfo.Encoding.FLOAT32_BE, AiffInfo.parse(aiff("AIFC", 32, "fl32")).encoding)
    }

    @Test(expected = FormatException::class)
    fun compressedAifcIsRefused() {
        AiffInfo.parse(aiff("AIFC", 16, "ulaw"))
    }

    @Test
    fun aiffSampleConversion() {
        val info = AiffInfo.parse(aiff("AIFC", 32, "fl32"))
        val be = byteArrayOf(0x3F, 0x80.toByte(), 0, 0) // 1.0f big-endian
        val out = ByteArray(4)
        assertEquals(4, AiffSamples.convert(info, be, 4, out))
        assertArrayEquals(byteArrayOf(0, 0, 0x80.toByte(), 0x3F), out)
        val eight = AiffInfo.parse(aiff("AIFF", 8))
        val signed = byteArrayOf(0, 0x7F, 0x80.toByte())
        AiffSamples.convert(eight, signed, 3, out)
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0xFF.toByte(), 0), out.copyOf(3))
    }

    @Test
    fun sniffingKeepsFormatsApart() {
        assertEquals(ExtendedFormat.APE, ExtendedFormat.sniff(apeFile(intArrayOf(10))))
        assertEquals(ExtendedFormat.AIFF, ExtendedFormat.sniff(aiff("AIFF", 16)))
        assertNull(ExtendedFormat.sniff(byteArrayOf(0x66, 0x4C, 0x61, 0x43, 0, 0, 0, 34)))
        assertNull(ExtendedFormat.sniff(ByteArray(0)))
        assertEquals(ExtendedFormat.WAVPACK, ExtendedFormat.forFileName("Track 01.WV"))
        assertEquals(ExtendedFormat.DSF, ExtendedFormat.forFileName("a.dsf"))
        assertNull(ExtendedFormat.forFileName("song.flac"))
    }
}
