package com.resono.player.audio.formats

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class DsdAndTagsTest {

    /** A 1-bit stream from a second-order sigma-delta modulator, packed 8 samples per byte. */
    private fun dsd(freq: Double, amplitude: Double, rate: Int, seconds: Double, lsbFirst: Boolean = false): ByteArray {
        val n = (rate * seconds).toInt() / 8 * 8
        val out = ByteArray(n / 8)
        var i1 = 0.0
        var i2 = 0.0
        var y = 0.0
        for (k in 0 until n) {
            i1 += amplitude * sin(2 * PI * freq * k / rate) - y
            i2 += i1 - y
            y = if (i2 >= 0) 1.0 else -1.0
            if (y > 0) {
                val bit = if (lsbFirst) 1 shl (k and 7) else 0x80 shr (k and 7)
                out[k shr 3] = (out[k shr 3].toInt() or bit).toByte()
            }
        }
        return out
    }

    private fun convert(bits: ByteArray, decimation: Int, lsbFirst: Boolean = false): FloatArray {
        val d = DsdDecimator(1, decimation, lsbFirst)
        val out = ArrayList<Float>()
        val tmp = FloatArray(4096)
        var p = 0
        while (p < bits.size) {
            val chunk = minOf(4096, bits.size - p)
            d.feed(0, bits, p, chunk)
            p += chunk
            while (true) {
                val n = d.drain(tmp)
                if (n == 0) break
                for (i in 0 until n) out += tmp[i]
            }
        }
        return out.toFloatArray()
    }

    /** Amplitude of a sine at [freq] fitted to [x] (ignoring the edges). */
    private fun amplitude(x: FloatArray, rate: Int, freq: Double): Double {
        var s = 0.0
        var c = 0.0
        var count = 0
        for (i in 2000 until x.size - 2000) {
            s += x[i] * sin(2 * PI * freq * i / rate)
            c += x[i] * cos(2 * PI * freq * i / rate)
            count++
        }
        return 2 * sqrt(s * s + c * c) / count
    }

    @Test
    fun dsd64ConvertsAtTheRightLevelAndIsFlatTo20kHz() {
        for (freq in doubleArrayOf(1000.0, 10_000.0, 20_000.0)) {
            val pcm = convert(dsd(freq, 0.25, 2_822_400, 0.5), 32)
            assertTrue("frames ${pcm.size}", abs(pcm.size - 44100) <= 2) // 0.5 s at 88.2 kHz
            // DSD's 0 dB is half of full scale, so the converter doubles: 0.25 in, 0.5 out.
            assertEquals("level at $freq Hz", 0.5, amplitude(pcm, 88200, freq), 0.005)
        }
    }

    @Test
    fun ultrasonicNoiseAndTonesAreRemoved() {
        val pcm = convert(dsd(70_000.0, 0.25, 2_822_400, 0.5), 32)
        var energy = 0.0
        for (i in 2000 until pcm.size - 2000) energy += pcm[i] * pcm[i]
        val rms = sqrt(energy / (pcm.size - 4000))
        assertTrue("70 kHz leaks at ${20 * log10(rms)} dB", 20 * log10(rms) < -40)
    }

    @Test
    fun bitOrderAndHigherRatesAgree() {
        val msb = convert(dsd(1000.0, 0.25, 2_822_400, 0.25), 32)
        val lsb = convert(dsd(1000.0, 0.25, 2_822_400, 0.25, lsbFirst = true), 32, lsbFirst = true)
        assertArrayEquals(msb, lsb, 1e-6f)
        val dsd128 = convert(dsd(1000.0, 0.25, 5_644_800, 0.25), 64)
        assertEquals(0.5, amplitude(dsd128, 88200, 1000.0), 0.005)
    }

    @Test
    fun silencePatternGivesSilenceAndLimiterCaps() {
        val silence = ByteArray(8192) { 0x69 }
        val out = convert(silence, 32)
        assertTrue(out.all { abs(it) < 1e-3 })
        val full = convert(ByteArray(8192) { 0xFF.toByte() }, 32)
        assertTrue(full.drop(100).all { it in 0.95f..1.0f })
    }

    private fun apeTag(items: List<Triple<String, ByteArray, Int>>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((key, value, flags) in items) {
            body.write(le32(value.size)); body.write(le32(flags)); body.write(key.toByteArray()); body.write(0); body.write(value)
        }
        val footer = ByteArrayOutputStream()
        footer.write("APETAGEX".toByteArray()); footer.write(le32(2000)); footer.write(le32(body.size() + 32))
        footer.write(le32(items.size)); footer.write(le32(0)); footer.write(ByteArray(8))
        return body.toByteArray() + footer.toByteArray()
    }

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    @Test
    fun apeTagsWithCover() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val tag = apeTag(
            listOf(
                Triple("Title", "Moonlight".toByteArray(), 0),
                Triple("ARTIST", "Nila Sen".toByteArray(), 0),
                Triple("Album Artist", "Various".toByteArray(), 0),
                Triple("Track", "3/12".toByteArray(), 0),
                Triple("Year", "2019-05-01".toByteArray(), 0),
                Triple("Cover Art (Front)", "cover.jpg".toByteArray() + byteArrayOf(0) + jpeg, 2),
            ),
        )
        val file = ByteArray(100) + tag
        val (start, length) = ApeTags.locate(file.copyOfRange(file.size - 64, file.size), file.size.toLong())!!
        assertEquals(100L, start)
        val result = ApeTags.parse(file.copyOfRange(start.toInt(), start.toInt() + length), withPicture = true)
        assertEquals("Moonlight", result.tags.title)
        assertEquals("Nila Sen", result.tags.artist)
        assertEquals("Various", result.tags.albumArtist)
        assertEquals(3, result.tags.track)
        assertEquals(2019, result.tags.year)
        assertArrayEquals(jpeg, result.picture)
        assertNull(ApeTags.parse(file.copyOfRange(start.toInt(), start.toInt() + length), withPicture = false).picture)
    }

    private fun id3(major: Int, frames: List<Pair<String, ByteArray>>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((id, data) in frames) {
            body.write(id.toByteArray())
            val n = data.size
            if (major == 4) {
                body.write(byteArrayOf((n shr 21 and 0x7F).toByte(), (n shr 14 and 0x7F).toByte(), (n shr 7 and 0x7F).toByte(), (n and 0x7F).toByte()))
            } else {
                body.write(byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte()))
            }
            body.write(byteArrayOf(0, 0))
            body.write(data)
        }
        val size = body.size()
        return byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), major.toByte(), 0, 0,
            (size shr 21 and 0x7F).toByte(), (size shr 14 and 0x7F).toByte(), (size shr 7 and 0x7F).toByte(), (size and 0x7F).toByte()) + body.toByteArray()
    }

    @Test
    fun id3v23TextAndPicture() {
        val utf16Title = byteArrayOf(1) + "Ghum Bhanga".toByteArray(Charsets.UTF_16)
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
        val apic = byteArrayOf(0) + "image/png".toByteArray() + byteArrayOf(0, 3) + "front".toByteArray() + byteArrayOf(0) + png
        val tag = id3(3, listOf(
            "TIT2" to utf16Title,
            "TPE1" to (byteArrayOf(0) + "Tester".toByteArray()),
            "TRCK" to (byteArrayOf(0) + "7/10".toByteArray()),
            "TCON" to (byteArrayOf(0) + "(17)Rock".toByteArray()),
            "APIC" to apic,
        ))
        val result = Id3v2.parse(tag, withPicture = true)!!
        assertEquals("Ghum Bhanga", result.tags.title)
        assertEquals("Tester", result.tags.artist)
        assertEquals(7, result.tags.track)
        assertEquals("Rock", result.tags.genre)
        assertArrayEquals(png, result.picture)
    }

    @Test
    fun id3v24Utf8() {
        val tag = id3(4, listOf("TIT2" to (byteArrayOf(3) + "আমার গান".toByteArray(Charsets.UTF_8)), "TDRC" to (byteArrayOf(3) + "2021-03".toByteArray())))
        val result = Id3v2.parse(tag, withPicture = false)!!
        assertEquals("আমার গান", result.tags.title)
        assertEquals(2021, result.tags.year)
    }

    @Test
    fun probeReadsAnAiffWithId3() {
        val comm = byteArrayOf(0, 1, 0, 0, 0xAC.toByte(), 0x44, 0, 16, 0x40, 0x0E, 0xAC.toByte(), 0x44, 0, 0, 0, 0, 0, 0)
        val tag = id3(3, listOf("TIT2" to (byteArrayOf(0) + "Aiff Song".toByteArray())))
        val out = ByteArrayOutputStream()
        fun be32(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
        val audio = 44100 * 2
        out.write("FORM".toByteArray()); out.write(be32(0)); out.write("AIFF".toByteArray())
        out.write("COMM".toByteArray()); out.write(be32(18)); out.write(comm)
        out.write("SSND".toByteArray()); out.write(be32(8 + audio)); out.write(ByteArray(8 + audio))
        out.write("ID3 ".toByteArray()); out.write(be32(tag.size)); out.write(tag)
        val bytes = out.toByteArray()
        val source = object : ByteSource {
            override val length = bytes.size.toLong()
            override fun read(position: Long, buffer: ByteArray, offset: Int, len: Int): Int {
                if (position >= length) return 0
                val n = minOf(len.toLong(), length - position).toInt()
                System.arraycopy(bytes, position.toInt(), buffer, offset, n)
                return n
            }
        }
        val probe = ExtendedAudio.probe(source)
        assertNotNull(probe)
        assertEquals(ExtendedFormat.AIFF, probe!!.format)
        assertEquals(1000L, probe.durationMs)
        assertEquals("Aiff Song", probe.tags.title)
    }
}
