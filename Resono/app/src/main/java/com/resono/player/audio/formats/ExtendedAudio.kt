package com.resono.player.audio.formats

/** The formats Android doesn't play by itself, which N Music reads with its own code. */
enum class ExtendedFormat(val label: String, val extensions: Set<String>) {
    APE("APE", setOf("ape")),
    WAVPACK("WavPack", setOf("wv")),
    DSF("DSD", setOf("dsf")),
    DFF("DSD", setOf("dff")),
    AIFF("AIFF", setOf("aif", "aiff", "aifc")),
    ;

    companion object {
        private val byExtension = entries.flatMap { f -> f.extensions.map { it to f } }.toMap()

        fun forExtension(extension: String): ExtendedFormat? = byExtension[extension.lowercase()]

        fun forFileName(name: String): ExtendedFormat? = forExtension(name.substringAfterLast('.', ""))

        /** Which format [head] (the first bytes of a file) is, by its signature. */
        fun sniff(head: ByteArray): ExtendedFormat? = when {
            ApeInfo.sniff(head) -> APE
            WavPackInfo.sniff(head) -> WAVPACK
            head.startsWith("DSD ") && DsdInfo.sniff(head) -> DSF
            head.startsWith("FRM8") && DsdInfo.sniff(head) -> DFF
            AiffInfo.sniff(head) -> AIFF
            else -> null
        }
    }
}

/** What the library needs to list a file: format, length and tags. */
class AudioProbe(
    val format: ExtendedFormat,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    /** "APE", "WavPack", "DSD64", "AIFF", … */
    val codecLabel: String,
    val tags: TrackTags,
)

/** Reads headers and tags of [ExtendedFormat] files for the library scanner and cover art. */
object ExtendedAudio {
    private const val HEAD = 64 * 1024
    private const val MAX_HEAD = 4 * 1024 * 1024
    private const val MAX_TAG = 32 * 1024 * 1024

    /** Header, length and tags of the file in [source]; null if it isn't one of our formats. */
    fun probe(source: ByteSource): AudioProbe? {
        val head = source.readUpTo(0, HEAD)
        val format = ExtendedFormat.sniff(head) ?: return null
        return when (format) {
            ExtendedFormat.APE -> {
                var bytes = head
                var need = ApeInfo.headerBytesNeeded(bytes)
                while (need > bytes.size && need <= MAX_HEAD) {
                    bytes = source.readUpTo(0, need)
                    if (bytes.size < need) break
                    need = ApeInfo.headerBytesNeeded(bytes)
                }
                val info = ApeInfo.parse(bytes, source.length)
                val tags = readApeTags(source, false)?.tags.orEmptyOr(id3AtStart(head, false)?.tags)
                AudioProbe(format, info.durationUs / 1000, info.sampleRate, info.channels, info.bitsPerSample, "APE", tags)
            }
            ExtendedFormat.WAVPACK -> {
                val info = parseWavPack(source, head)
                var total = info.totalSamples
                if (total < 0) total = lastWavPackSample(source)
                val duration = if (total > 0) total * 1000 / info.sampleRate else 0L
                val tags = readApeTags(source, false)?.tags ?: TrackTags()
                val label = if (info.isDsd) "WavPack DSD" else "WavPack"
                AudioProbe(format, duration, info.sampleRate, info.channels, if (info.isDsd) 1 else info.bitsPerSample, label, tags)
            }
            ExtendedFormat.DSF, ExtendedFormat.DFF -> {
                val info = DsdInfo.parse(if (format == ExtendedFormat.DFF) source.readUpTo(0, MAX_HEAD.coerceAtMost(256 * 1024)) else head, source.length)
                val tags = readDsdTags(source, info, false)?.tags ?: TrackTags()
                AudioProbe(format, info.durationUs / 1000, info.dsdRate, info.channels, 1, info.label, tags)
            }
            ExtendedFormat.AIFF -> {
                val info = AiffInfo.parse(head)
                val tags = readAiffTags(source, info, false)?.tags ?: TrackTags()
                AudioProbe(format, info.durationUs / 1000, info.sampleRate, info.channels, info.bitsPerSample, "AIFF", tags)
            }
        }
    }

    /** The embedded front cover, if the file has one. */
    fun picture(source: ByteSource): ByteArray? {
        val head = source.readUpTo(0, HEAD)
        return when (ExtendedFormat.sniff(head)) {
            ExtendedFormat.APE -> readApeTags(source, true)?.picture ?: id3AtStart(head, true)?.picture
            ExtendedFormat.WAVPACK -> readApeTags(source, true)?.picture
            ExtendedFormat.DSF -> readDsdTags(source, DsdInfo.parse(head, source.length), true)?.picture
            ExtendedFormat.DFF -> readDsdTags(source, DsdInfo.parse(source.readUpTo(0, 256 * 1024), source.length), true)?.picture
            ExtendedFormat.AIFF -> readAiffTags(source, AiffInfo.parse(head), true)?.picture
            null -> null
        }
    }

    /** Just the ReplayGain tags, for playback (no length scan, no picture). */
    fun replayGain(source: ByteSource): com.resono.player.audio.dsp.ReplayGainTags? {
        val head = source.readUpTo(0, HEAD)
        val tags = when (ExtendedFormat.sniff(head)) {
            ExtendedFormat.APE -> readApeTags(source, false)?.tags.orEmptyOr(id3AtStart(head, false)?.tags)
            ExtendedFormat.WAVPACK -> readApeTags(source, false)?.tags
            ExtendedFormat.DSF -> readDsdTags(source, DsdInfo.parse(head, source.length), false)?.tags
            ExtendedFormat.DFF -> readDsdTags(source, DsdInfo.parse(source.readUpTo(0, 256 * 1024), source.length), false)?.tags
            ExtendedFormat.AIFF -> readAiffTags(source, AiffInfo.parse(head), false)?.tags
            null -> null
        }
        return tags?.gain
    }

    private fun TrackTags?.orEmptyOr(other: TrackTags?): TrackTags = (this ?: TrackTags()).orElse(other)

    private fun id3AtStart(head: ByteArray, withPicture: Boolean): TagResult? =
        if (head.startsWith("ID3")) Id3v2.parse(head, withPicture) else null

    private fun parseWavPack(source: ByteSource, head: ByteArray): WavPackInfo {
        var size = head.size
        var bytes = head
        while (true) {
            try {
                return WavPackInfo.parse(bytes)
            } catch (e: FormatException) {
                // Big blocks (or many channels) may not fit in the first read: read more and retry.
                if (size >= MAX_HEAD || bytes.size < size) throw e
                size *= 4
                bytes = source.readUpTo(0, size)
            }
        }
    }

    /** The sample count of a WavPack file whose header doesn't say: the end of its last block. */
    private fun lastWavPackSample(source: ByteSource): Long {
        val tailSize = minOf(source.length, 2L * 1024 * 1024).toInt()
        val tail = source.readUpTo(source.length - tailSize, tailSize)
        var i = tail.size - WavPackBlock.HEADER_SIZE
        while (i >= 0) {
            if (tail[i] == 'w'.code.toByte()) {
                val block = WavPackBlock.parse(tail, i)
                if (block != null && block.samples > 0) return block.blockIndex + block.samples
            }
            i--
        }
        return -1
    }

    private fun readApeTags(source: ByteSource, withPicture: Boolean): TagResult? {
        val tail = source.readUpTo(maxOf(0L, source.length - 256), 256)
        val (start, length) = ApeTags.locate(tail, source.length) ?: return null
        if (start < 0 || length <= 0 || length > MAX_TAG) return null
        return ApeTags.parse(source.readFully(start, length), withPicture)
    }

    private fun readId3At(source: ByteSource, offset: Long, withPicture: Boolean): TagResult? {
        if (offset <= 0 || offset + 10 > source.length) return null
        val header = source.readFully(offset, 10)
        val size = id3v2Size(header)
        if (size <= 10 || size > MAX_TAG) return null
        // Without the picture the text frames still need the whole tag (APIC may come first).
        return Id3v2.parse(source.readUpTo(offset, size), withPicture)
    }

    private fun readDsdTags(source: ByteSource, info: DsdInfo, withPicture: Boolean): TagResult? {
        if (!info.isDff) return readId3At(source, info.tagOffset, withPicture)
        // DFF: walk the chunks after the audio for "ID3 " (and the title/artist "DIIN" chunk).
        var p = info.tagOffset
        var diin: TrackTags? = null
        var id3: TagResult? = null
        while (p > 0 && p + 12 <= source.length) {
            val h = source.readFully(p, 12)
            val id = h.tag(0)
            val size = h.be64(4)
            if (size < 0 || p + 12 + size > source.length) break
            when (id) {
                "ID3 " -> id3 = readId3At(source, p + 12, withPicture)
                "DIIN" -> if (size < 1 shl 20) diin = parseDiin(source.readFully(p + 12, size.toInt()))
            }
            p += 12 + size + (size and 1)
        }
        val tags = (id3?.tags ?: TrackTags()).orElse(diin)
        return TagResult(tags, id3?.picture)
    }

    /** DFF "DIIN": DITI (title) and DIAR (artist) sub-chunks, each a 4-byte length and text. */
    private fun parseDiin(body: ByteArray): TrackTags {
        var title: String? = null
        var artist: String? = null
        var p = 0
        while (p + 12 <= body.size) {
            val id = body.tag(p)
            val size = body.be64(p + 4).toInt()
            val at = p + 12
            if (size < 4 || at + size > body.size) break
            val count = body.be32(at).toInt().coerceAtMost(size - 4)
            val text = String(body, at + 4, count, Charsets.ISO_8859_1).trim()
            if (id == "DITI") title = text.ifEmpty { null }
            if (id == "DIAR") artist = text.ifEmpty { null }
            p = at + size + (size and 1)
        }
        return TrackTags(title = title, artist = artist)
    }

    private fun readAiffTags(source: ByteSource, info: AiffInfo, withPicture: Boolean): TagResult? {
        if (info.id3Offset > 0) return readId3At(source, info.id3Offset, withPicture)
        var p = info.afterSoundData
        while (p > 0 && p + 8 <= source.length) {
            val h = source.readFully(p, 8)
            val size = h.be32(4)
            if (h.tag(0) == "ID3 " || h.tag(0) == "id3 ") return readId3At(source, p + 8, withPicture)
            p += 8 + size + (size and 1)
        }
        return null
    }
}
