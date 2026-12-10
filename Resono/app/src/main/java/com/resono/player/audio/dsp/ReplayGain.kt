package com.resono.player.audio.dsp

import kotlin.math.log10
import kotlin.math.min

/**
 * ReplayGain values read from a file's tags. Gains are in dB, peaks are linear (1.0 = full
 * scale). Any of them may be missing.
 */
data class ReplayGainTags(
    val trackGain: Float? = null,
    val trackPeak: Float? = null,
    val albumGain: Float? = null,
    val albumPeak: Float? = null,
) {
    val isEmpty: Boolean get() = trackGain == null && albumGain == null

    /** These values, with any this one lacks taken from [other]. */
    fun orElse(other: ReplayGainTags?): ReplayGainTags = if (other == null) this else ReplayGainTags(
        trackGain ?: other.trackGain, trackPeak ?: other.trackPeak,
        albumGain ?: other.albumGain, albumPeak ?: other.albumPeak,
    )

    /** The tags as Vorbis-comment style key/value pairs (how Media3 metadata carries them). */
    fun toEntries(): List<Pair<String, String>> = buildList {
        trackGain?.let { add(TRACK_GAIN to "%.2f dB".format(java.util.Locale.ROOT, it)) }
        trackPeak?.let { add(TRACK_PEAK to "%.6f".format(java.util.Locale.ROOT, it)) }
        albumGain?.let { add(ALBUM_GAIN to "%.2f dB".format(java.util.Locale.ROOT, it)) }
        albumPeak?.let { add(ALBUM_PEAK to "%.6f".format(java.util.Locale.ROOT, it)) }
    }

    companion object {
        const val TRACK_GAIN = "REPLAYGAIN_TRACK_GAIN"
        const val TRACK_PEAK = "REPLAYGAIN_TRACK_PEAK"
        const val ALBUM_GAIN = "REPLAYGAIN_ALBUM_GAIN"
        const val ALBUM_PEAK = "REPLAYGAIN_ALBUM_PEAK"

        /** Opus (RFC 7845): Q7.8 gains relative to -23 LUFS, which is 5 dB below ReplayGain's reference. */
        const val R128_TRACK_GAIN = "R128_TRACK_GAIN"
        const val R128_ALBUM_GAIN = "R128_ALBUM_GAIN"

        /**
         * Picks the ReplayGain values out of key/value pairs in any tag style: Vorbis comments,
         * APEv2 items, ID3 TXXX descriptions or MP4 freeform names. Keys are matched without
         * regard to case. Returns null when there is no gain at all.
         */
        fun from(entries: Iterable<Pair<String, String>>): ReplayGainTags? {
            var tags = ReplayGainTags()
            var r128Track: Float? = null
            var r128Album: Float? = null
            for ((rawKey, value) in entries) {
                when (rawKey.trim().uppercase(java.util.Locale.ROOT)) {
                    TRACK_GAIN -> if (tags.trackGain == null) tags = tags.copy(trackGain = parseGain(value))
                    TRACK_PEAK -> if (tags.trackPeak == null) tags = tags.copy(trackPeak = parsePeak(value))
                    ALBUM_GAIN -> if (tags.albumGain == null) tags = tags.copy(albumGain = parseGain(value))
                    ALBUM_PEAK -> if (tags.albumPeak == null) tags = tags.copy(albumPeak = parsePeak(value))
                    R128_TRACK_GAIN -> r128Track = r128ToReplayGain(value)
                    R128_ALBUM_GAIN -> r128Album = r128ToReplayGain(value)
                }
            }
            if (tags.trackGain == null && r128Track != null) tags = tags.copy(trackGain = r128Track)
            if (tags.albumGain == null && r128Album != null) tags = tags.copy(albumGain = r128Album)
            return tags.takeUnless { it.isEmpty }
        }

        /** "-6.50 dB", "+2.1dB", "-6,5 dB" → dB; null if it isn't a sensible gain. */
        fun parseGain(value: String): Float? {
            val number = NUMBER.find(value.replace(',', '.'))?.value ?: return null
            val db = number.toFloatOrNull() ?: return null
            return db.takeIf { it.isFinite() && it in -60f..60f }
        }

        /** "0.988525" → 0.988525; null if it isn't a sensible peak. */
        fun parsePeak(value: String): Float? {
            val number = NUMBER.find(value.replace(',', '.'))?.value ?: return null
            val peak = number.toFloatOrNull() ?: return null
            return peak.takeIf { it.isFinite() && it > 0f && it < 100f }
        }

        /** An R128 gain (signed Q7.8 integer, relative to -23 LUFS) as a ReplayGain dB value. */
        fun r128ToReplayGain(value: String): Float? {
            val q = value.trim().toIntOrNull() ?: return null
            if (q !in -32768..32767) return null
            return q / 256f + 5f
        }

        private val NUMBER = Regex("[-+]?\\d+(\\.\\d+)?|[-+]?\\.\\d+")
    }
}

/** How much to turn a track up or down for the chosen ReplayGain settings. */
object ReplayGainMath {
    /** The largest boost allowed, so badly tagged files can't blast the listener. */
    const val MAX_BOOST_DB = 15f
    const val MIN_GAIN_DB = -30f

    /**
     * The gain in dB for [tags]: the album value when [album] (falling back to the track
     * value), otherwise the track value (falling back to the album value), plus [preampDb].
     * With [preventClipping], the gain is lowered so the tagged peak stays at or below full
     * scale. Files without ReplayGain tags play unchanged.
     */
    fun gainDb(tags: ReplayGainTags?, album: Boolean, preampDb: Float, preventClipping: Boolean): Float {
        if (tags == null) return 0f
        val useAlbum = if (album) tags.albumGain != null else tags.trackGain == null
        val gain = (if (useAlbum) tags.albumGain else tags.trackGain) ?: return 0f
        val peak = if (useAlbum) tags.albumPeak ?: tags.trackPeak else tags.trackPeak ?: tags.albumPeak
        var db = gain + preampDb
        if (preventClipping && peak != null && peak > 0f) {
            val headroom = -20f * log10(peak)
            db = min(db, headroom)
        }
        return db.coerceIn(MIN_GAIN_DB, MAX_BOOST_DB)
    }
}
