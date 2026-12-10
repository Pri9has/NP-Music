package com.resono.player.audio.formats

import com.resono.player.audio.dsp.ReplayGainMath
import com.resono.player.audio.dsp.ReplayGainTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.log10

class ReplayGainTest {

    @Test
    fun parsesGainAndPeakStrings() {
        assertEquals(-6.5f, ReplayGainTags.parseGain("-6.50 dB")!!, 1e-4f)
        assertEquals(2.1f, ReplayGainTags.parseGain("+2.1dB")!!, 1e-4f)
        assertEquals(-6.5f, ReplayGainTags.parseGain("-6,5 dB")!!, 1e-4f)
        assertEquals(-0.5f, ReplayGainTags.parseGain("-.5 dB")!!, 1e-4f)
        assertNull(ReplayGainTags.parseGain("loud"))
        assertNull(ReplayGainTags.parseGain("-900 dB"))
        assertEquals(0.988525f, ReplayGainTags.parsePeak("0.988525")!!, 1e-6f)
        assertNull(ReplayGainTags.parsePeak("0"))
    }

    @Test
    fun readsKeysInAnyCase() {
        val tags = ReplayGainTags.from(
            listOf(
                "replaygain_track_gain" to "-7.12 dB",
                "REPLAYGAIN_TRACK_PEAK" to "1.05",
                "ReplayGain_Album_Gain" to "-6.00 dB",
                "replaygain_album_peak" to "0.99",
                "title" to "Ignored",
            ),
        )!!
        assertEquals(-7.12f, tags.trackGain!!, 1e-4f)
        assertEquals(1.05f, tags.trackPeak!!, 1e-4f)
        assertEquals(-6f, tags.albumGain!!, 1e-4f)
        assertEquals(0.99f, tags.albumPeak!!, 1e-4f)
        assertNull(ReplayGainTags.from(listOf("title" to "No gain here")))
    }

    @Test
    fun opusR128GainIsShiftedToReplayGainReference() {
        // -1280 / 256 = -5 dB relative to -23 LUFS, which is 0 dB on ReplayGain's -18 LUFS scale.
        val tags = ReplayGainTags.from(listOf("R128_TRACK_GAIN" to "-1280", "R128_ALBUM_GAIN" to "256"))!!
        assertEquals(0f, tags.trackGain!!, 1e-4f)
        assertEquals(6f, tags.albumGain!!, 1e-4f)
        // A real REPLAYGAIN_* tag wins over R128.
        val both = ReplayGainTags.from(listOf("R128_TRACK_GAIN" to "0", "REPLAYGAIN_TRACK_GAIN" to "-3 dB"))!!
        assertEquals(-3f, both.trackGain!!, 1e-4f)
    }

    @Test
    fun gainMathPicksTrackOrAlbumAndRespectsPeaks() {
        val tags = ReplayGainTags(trackGain = -8f, trackPeak = 0.5f, albumGain = -6f, albumPeak = 0.9f)
        assertEquals(-8f, ReplayGainMath.gainDb(tags, album = false, preampDb = 0f, preventClipping = true), 1e-4f)
        assertEquals(-6f, ReplayGainMath.gainDb(tags, album = true, preampDb = 0f, preventClipping = true), 1e-4f)
        assertEquals(-5f, ReplayGainMath.gainDb(tags, album = false, preampDb = 3f, preventClipping = true), 1e-4f)

        // A quiet song with a high peak: the boost stops where the peak reaches full scale.
        val quiet = ReplayGainTags(trackGain = 6f, trackPeak = 0.8f)
        val limit = -20f * log10(0.8f)
        assertEquals(limit, ReplayGainMath.gainDb(quiet, album = false, preampDb = 0f, preventClipping = true), 1e-4f)
        assertEquals(6f, ReplayGainMath.gainDb(quiet, album = false, preampDb = 0f, preventClipping = false), 1e-4f)

        // Missing values fall back to the other kind; untagged songs play unchanged.
        assertEquals(6f, ReplayGainMath.gainDb(quiet, album = true, preampDb = 0f, preventClipping = false), 1e-4f)
        assertEquals(-6f, ReplayGainMath.gainDb(ReplayGainTags(albumGain = -6f), album = false, preampDb = 0f, preventClipping = true), 1e-4f)
        assertEquals(0f, ReplayGainMath.gainDb(null, album = false, preampDb = 5f, preventClipping = true), 1e-4f)
        // Absurd tags are capped.
        assertEquals(ReplayGainMath.MAX_BOOST_DB, ReplayGainMath.gainDb(ReplayGainTags(trackGain = 40f), false, 0f, false), 1e-4f)
    }

    @Test
    fun entriesRoundTrip() {
        val tags = ReplayGainTags(trackGain = -7.25f, trackPeak = 0.98f, albumGain = -6.5f)
        val back = ReplayGainTags.from(tags.toEntries())!!
        assertEquals(tags.trackGain!!, back.trackGain!!, 1e-3f)
        assertEquals(tags.trackPeak!!, back.trackPeak!!, 1e-5f)
        assertEquals(tags.albumGain!!, back.albumGain!!, 1e-3f)
        assertNull(back.albumPeak)
    }

    @Test
    fun apeTagsCarryReplayGain() {
        val items = listOf("Title" to "Song", "REPLAYGAIN_TRACK_GAIN" to "-4.20 dB", "replaygain_track_peak" to "0.95")
        val body = ByteArrayOutputStream()
        for ((key, value) in items) {
            val v = value.toByteArray()
            body.write(le32(v.size)); body.write(le32(0)); body.write(key.toByteArray()); body.write(0); body.write(v)
        }
        val result = ApeTags.parse(body.toByteArray(), withPicture = false)
        val gain = assertNotNullAndGet(result.tags.gain)
        assertEquals(-4.2f, gain.trackGain!!, 1e-4f)
        assertEquals(0.95f, gain.trackPeak!!, 1e-4f)
    }

    @Test
    fun id3TxxxFramesCarryReplayGain() {
        val latin = byteArrayOf(0) + "replaygain_track_gain".toByteArray() + byteArrayOf(0) + "-9.01 dB".toByteArray()
        val utf16 = byteArrayOf(1) + "REPLAYGAIN_ALBUM_GAIN".toByteArray(Charsets.UTF_16) + byteArrayOf(0, 0) +
            "-8.00 dB".toByteArray(Charsets.UTF_16)
        val tag = id3v23(listOf("TIT2" to (byteArrayOf(0) + "Title".toByteArray()), "TXXX" to latin, "TXXX" to utf16))
        val result = Id3v2.parse(tag, withPicture = false)!!
        assertEquals("Title", result.tags.title)
        val gain = assertNotNullAndGet(result.tags.gain)
        assertEquals(-9.01f, gain.trackGain!!, 1e-4f)
        assertEquals(-8f, gain.albumGain!!, 1e-4f)
    }

    @Test
    fun mergedTagsKeepGainFromEitherSide() {
        val a = TrackTags(title = "A")
        val b = TrackTags(gain = ReplayGainTags(trackGain = -3f))
        assertEquals(-3f, a.orElse(b).gain!!.trackGain!!, 1e-4f)
        val c = TrackTags(gain = ReplayGainTags(albumGain = -2f))
        val merged = c.orElse(b).gain!!
        assertEquals(-2f, merged.albumGain!!, 1e-4f)
        assertEquals(-3f, merged.trackGain!!, 1e-4f)
    }

    private fun <T> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    private fun id3v23(frames: List<Pair<String, ByteArray>>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((id, data) in frames) {
            val n = data.size
            body.write(id.toByteArray())
            body.write(byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte()))
            body.write(byteArrayOf(0, 0))
            body.write(data)
        }
        val size = body.size()
        return byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            (size shr 21 and 0x7F).toByte(), (size shr 14 and 0x7F).toByte(), (size shr 7 and 0x7F).toByte(), (size and 0x7F).toByte()) + body.toByteArray()
    }
}
