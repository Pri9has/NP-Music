package com.resono.player.audio.formats

import com.resono.player.audio.dsp.ReplayGainTags

/** The tags the library shows, read from APEv2 or ID3v2. Empty strings mean "not set". */
data class TrackTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val composer: String? = null,
    val year: Int = 0,
    val track: Int = 0,
    val disc: Int = 0,
    /** ReplayGain values, when the file has them. */
    val gain: ReplayGainTags? = null,
) {
    /** These tags, with any field this one lacks taken from [other]. */
    fun orElse(other: TrackTags?): TrackTags = if (other == null) this else TrackTags(
        title ?: other.title, artist ?: other.artist, album ?: other.album,
        albumArtist ?: other.albumArtist, genre ?: other.genre, composer ?: other.composer,
        if (year > 0) year else other.year, if (track > 0) track else other.track, if (disc > 0) disc else other.disc,
        gain?.orElse(other.gain) ?: other.gain,
    )
}

/** Tags plus the embedded front cover, when asked for. */
class TagResult(val tags: TrackTags, val picture: ByteArray?)

/** APEv2 tags, as WavPack and Monkey's Audio files carry at their end. */
object ApeTags {
    private const val FOOTER = 32

    /**
     * Finds an APEv2 tag that ends at the end of a file of [fileLength] bytes, given the file's
     * last bytes [tail]. Returns (start, length) of the tag items, or null.
     */
    fun locate(tail: ByteArray, fileLength: Long): Pair<Long, Int>? {
        // An ID3v1 tag (128 bytes, "TAG") may follow the APE tag.
        for (end in intArrayOf(tail.size, tail.size - 128)) {
            val f = end - FOOTER
            if (f < 0 || !tail.startsWith("APETAGEX", f)) continue
            val size = tail.le32(f + 12) // items + footer
            if (size < FOOTER || size > 64L * 1024 * 1024) return null
            val itemsLength = (size - FOOTER).toInt()
            val tailStart = fileLength - tail.size
            return (tailStart + f - itemsLength) to itemsLength
        }
        return null
    }

    /** Reads the tag items in [items]; keeps the front cover only if [withPicture]. */
    fun parse(items: ByteArray, withPicture: Boolean): TagResult {
        val values = HashMap<String, String>()
        var picture: ByteArray? = null
        var p = 0
        while (p + 8 < items.size) {
            val size = items.le32(p)
            val flags = items.le32(p + 4)
            var k = p + 8
            while (k < items.size && items[k] != 0.toByte()) k++
            if (k >= items.size || size < 0 || k + 1 + size > items.size) break
            val key = String(items, p + 8, k - p - 8, Charsets.ISO_8859_1).lowercase()
            val valueAt = k + 1
            val type = ((flags shr 1) and 3).toInt()
            if (type == 0) {
                values[key] = String(items, valueAt, size.toInt(), Charsets.UTF_8).substringBefore('\u0000').trim()
            } else if (type == 1 && withPicture && picture == null && key.startsWith("cover art (front")) {
                // A file name, a zero byte, then the image.
                var z = valueAt
                val end = valueAt + size.toInt()
                while (z < end && items[z] != 0.toByte()) z++
                if (z + 1 < end) picture = items.copyOfRange(z + 1, end)
            }
            p = valueAt + size.toInt()
        }
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { values[it]?.takeIf(String::isNotEmpty) }
        val tags = TrackTags(
            title = text("title"),
            artist = text("artist"),
            album = text("album"),
            albumArtist = text("album artist", "albumartist"),
            genre = text("genre"),
            composer = text("composer"),
            year = leadingNumber(text("year", "date")),
            track = leadingNumber(text("track", "tracknumber")),
            disc = leadingNumber(text("disc", "discnumber")),
            gain = ReplayGainTags.from(values.entries.map { it.key to it.value }),
        )
        return TagResult(tags, picture)
    }
}

/** ID3v2.2–2.4 tags, as DSF, DFF and AIFF files carry. */
object Id3v2 {
    /** Reads the ID3v2 tag at the start of [bytes]; keeps the front cover only if [withPicture]. */
    fun parse(bytes: ByteArray, withPicture: Boolean): TagResult? {
        if (!bytes.startsWith("ID3") || bytes.size < 10) return null
        val major = bytes.u8(3)
        if (major !in 2..4) return null
        val flags = bytes.u8(5)
        val size = minOf(id3v2Size(bytes) - 10, bytes.size - 10)
        var body = bytes.copyOfRange(10, 10 + size)
        if (flags and 0x80 != 0 && major < 4) body = unsync(body)
        var p = 0
        if (flags and 0x40 != 0 && body.size >= 4) {
            p = if (major == 4) syncsafe(body, 0) else body.be32(0).toInt() + 4
        }
        val texts = HashMap<String, String>()
        val userTexts = ArrayList<Pair<String, String>>()
        var picture: ByteArray? = null
        val idLen = if (major == 2) 3 else 4
        val headerLen = if (major == 2) 6 else 10
        while (p + headerLen <= body.size) {
            if (body[p] == 0.toByte()) break // padding
            val id = String(body, p, idLen, Charsets.ISO_8859_1)
            val frameSize = when (major) {
                2 -> (body.u8(p + 3) shl 16) or (body.u8(p + 4) shl 8) or body.u8(p + 5)
                3 -> body.be32(p + 4).toInt()
                else -> syncsafe(body, p + 4)
            }
            val start = p + headerLen
            if (frameSize <= 0 || start + frameSize > body.size) break
            var data = body.copyOfRange(start, start + frameSize)
            if (major == 4) {
                val frameFlags = body.u8(p + 9)
                if (frameFlags and 0x01 != 0 && data.size >= 4) data = data.copyOfRange(4, data.size) // data length indicator
                if (frameFlags and 0x02 != 0) data = unsync(data)
            }
            when {
                id == "TXXX" || id == "TXX" -> userText(data)?.let(userTexts::add)
                id[0] == 'T' -> texts[id] = decodeText(data)
                (id == "APIC" || id == "PIC") && withPicture -> {
                    val pic = picture(data, major == 2)
                    if (pic != null && (picture == null || pic.second == 3)) picture = pic.first
                }
            }
            p = start + frameSize
        }
        fun text(vararg ids: String) = ids.firstNotNullOfOrNull { texts[it]?.takeIf(String::isNotEmpty) }
        val tags = TrackTags(
            title = text("TIT2", "TT2"),
            artist = text("TPE1", "TP1"),
            album = text("TALB", "TAL"),
            albumArtist = text("TPE2", "TP2"),
            genre = text("TCON", "TCO")?.let(::cleanGenre),
            composer = text("TCOM", "TCM"),
            year = leadingNumber(text("TDRC", "TYER", "TYE", "TDOR")),
            track = leadingNumber(text("TRCK", "TRK")),
            disc = leadingNumber(text("TPOS", "TPA")),
            gain = ReplayGainTags.from(userTexts),
        )
        return TagResult(tags, picture)
    }

    private fun syncsafe(b: ByteArray, at: Int): Int =
        ((b.u8(at) and 0x7F) shl 21) or ((b.u8(at + 1) and 0x7F) shl 14) or ((b.u8(at + 2) and 0x7F) shl 7) or (b.u8(at + 3) and 0x7F)

    private fun unsync(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1] == 0.toByte()) i++
            i++
        }
        return out.toByteArray()
    }

    private fun charset(encoding: Int) = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun decodeText(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val text = String(data, 1, data.size - 1, charset(data.u8(0)))
        // Several values are separated by zero characters; show the first.
        return text.split('\u0000').firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    }

    /** (description, value) from a TXXX frame: an encoding byte, then two zero-separated strings. */
    private fun userText(data: ByteArray): Pair<String, String>? {
        if (data.size < 2) return null
        val parts = String(data, 1, data.size - 1, charset(data.u8(0))).split('\u0000')
            .map { it.replace("\uFEFF", "").trim() }
        val description = parts.firstOrNull()?.takeIf(String::isNotEmpty) ?: return null
        val value = parts.drop(1).firstOrNull(String::isNotEmpty) ?: return null
        return description to value
    }

    /** (image bytes, picture type) from an APIC or PIC frame. */
    private fun picture(data: ByteArray, v22: Boolean): Pair<ByteArray, Int>? {
        if (data.size < 4) return null
        val encoding = data.u8(0)
        var p = 1
        if (v22) {
            p += 3
        } else {
            while (p < data.size && data[p] != 0.toByte()) p++
            p++
        }
        if (p >= data.size) return null
        val type = data.u8(p)
        p++
        // Skip the description, terminated by one zero byte (two in UTF-16).
        val wide = encoding == 1 || encoding == 2
        while (p < data.size) {
            if (wide) {
                if (p + 1 < data.size && data[p] == 0.toByte() && data[p + 1] == 0.toByte()) { p += 2; break }
                p += 2
            } else {
                if (data[p] == 0.toByte()) { p++; break }
                p++
            }
        }
        if (p >= data.size) return null
        return data.copyOfRange(p, data.size) to type
    }

    /** "(17)Rock" → "Rock"; a bare "(17)" or "17" is dropped rather than shown as a number. */
    private fun cleanGenre(raw: String): String? {
        val text = raw.replace(Regex("""^\(\d+\)"""), "").trim()
        return text.takeIf { it.isNotEmpty() && it.toIntOrNull() == null }
    }
}

/** "3/12" → 3, "2005-04-01" → 2005; 0 when there's no number. */
internal fun leadingNumber(text: String?): Int =
    text?.trim()?.takeWhile { it.isDigit() }?.take(9)?.toIntOrNull() ?: 0
