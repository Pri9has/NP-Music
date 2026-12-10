package com.resono.player.playback

import androidx.media3.common.Format
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.resono.player.audio.AudioInfoRepository
import com.resono.player.audio.dsp.ReplayGainMath
import com.resono.player.audio.dsp.ReplayGainTags
import com.resono.player.domain.model.ReplayGainMode

/** Reads and writes ReplayGain values in Media3 [Metadata]. */
@UnstableApi
internal object ReplayGainMetadata {
    /**
     * The ReplayGain tags in a stream's metadata: Vorbis comments (FLAC, Ogg, Opus and our
     * own formats), ID3 TXXX frames (MP3) and MP4 freeform atoms (M4A, ALAC).
     */
    fun read(metadata: Metadata?): ReplayGainTags? {
        if (metadata == null || metadata.length() == 0) return null
        val entries = ArrayList<Pair<String, String>>()
        for (i in 0 until metadata.length()) {
            when (val entry = metadata.get(i)) {
                is VorbisComment -> entries += entry.key to entry.value
                is TextInformationFrame -> {
                    val description = entry.description
                    val value = entry.values.firstOrNull()
                    if (entry.id == "TXXX" && description != null && value != null) entries += description to value
                }
                is InternalFrame -> entries += entry.description to entry.text
            }
        }
        return ReplayGainTags.from(entries)
    }

    /** [tags] as Vorbis comments, for formats whose extractor reads the tags separately. */
    fun toMetadata(tags: ReplayGainTags?): Metadata? {
        val entries = tags?.toEntries().orEmpty()
        if (entries.isEmpty()) return null
        return Metadata(entries.map { (key, value) -> VorbisComment(key, value) })
    }
}

/**
 * Applies ReplayGain in the transition stage. The audio sink reports each stream's format just
 * before its first buffer ([onStream], playback thread); settings and the album context come
 * from the main thread. All state is volatile, so either side can recompute the gain.
 */
@UnstableApi
internal class ReplayGainController(
    private val transition: TransitionAudioProcessor,
    private val audioInfo: AudioInfoRepository,
) {
    @Volatile private var mode = ReplayGainMode.OFF
    @Volatile private var preampDb = 0f
    @Volatile private var preventClipping = true
    @Volatile private var albumContext = false
    @Volatile private var streamTags: ReplayGainTags? = null

    /** Playback thread: a new song is about to start. */
    fun onStream(format: Format) {
        streamTags = ReplayGainMetadata.read(format.metadata)
        transition.onNextStream(format, currentDb())
        publish()
    }

    fun setSettings(mode: ReplayGainMode, preampDb: Float, preventClipping: Boolean) {
        this.mode = mode
        this.preampDb = preampDb
        this.preventClipping = preventClipping
        apply()
    }

    /** Whether an album is playing in order (Smart mode then uses album gain). */
    fun setAlbumContext(value: Boolean) {
        if (albumContext == value) return
        albumContext = value
        apply()
    }

    private fun apply() {
        transition.setGain(currentDb())
        publish()
    }

    private fun currentDb(): Float {
        val m = mode
        if (m == ReplayGainMode.OFF) return 0f
        return ReplayGainMath.gainDb(
            streamTags,
            album = m == ReplayGainMode.ALBUM || (m == ReplayGainMode.AUTO && albumContext),
            preampDb = preampDb,
            preventClipping = preventClipping,
        )
    }

    private fun publish() {
        audioInfo.setReplayGain(if (mode == ReplayGainMode.OFF || streamTags == null) null else currentDb())
    }

    companion object {
        /** Whether two queue entries come from the same album. */
        fun sameAlbum(a: MediaMetadata, b: MediaMetadata): Boolean {
            val albumA = a.albumTitle?.toString()?.trim().orEmpty()
            val albumB = b.albumTitle?.toString()?.trim().orEmpty()
            if (albumA.isEmpty() || !albumA.equals(albumB, ignoreCase = true)) return false
            val artistA = (a.albumArtist ?: a.artist)?.toString()?.trim().orEmpty()
            val artistB = (b.albumArtist ?: b.artist)?.toString()?.trim().orEmpty()
            return artistA.isEmpty() || artistB.isEmpty() || artistA.equals(artistB, ignoreCase = true)
        }
    }
}
