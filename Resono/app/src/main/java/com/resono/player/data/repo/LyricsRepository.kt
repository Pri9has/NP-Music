package com.resono.player.data.repo

import com.resono.player.i18n.t
import android.content.Context
import android.net.Uri
import com.resono.player.BuildConfig
import com.resono.player.data.db.LyricsDao
import com.resono.player.data.db.LyricsEntity
import com.resono.player.data.lyrics.LrcLibClient
import com.resono.player.data.lyrics.LrcParser
import com.resono.player.data.lyrics.LyricsMatcher
import com.resono.player.domain.model.LyricsCandidate
import com.resono.player.domain.model.Song
import com.resono.player.domain.model.SongLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface LyricsSearchResult {
    /** A confident match was found and saved. */
    data class Saved(val lyrics: SongLyrics) : LyricsSearchResult

    /** Several possible matches; the user picks one. */
    data class Choices(val candidates: List<LyricsCandidate>) : LyricsSearchResult
    data object NotFound : LyricsSearchResult
    data class Failed(val message: String) : LyricsSearchResult
}

/**
 * Lyrics per song: manual text, imported LRC files and LRCLIB results, stored in
 * Room. Online lookups only save lyrics that clearly match the song's title,
 * artist and duration; anything less certain is offered as a choice, and nothing
 * is ever made up when the service has no match.
 */
class LyricsRepository(
    private val context: Context,
    private val dao: LyricsDao,
) {
    private val client = LrcLibClient("NMusic/${BuildConfig.VERSION_NAME} (Android music player)")

    private val autoSearched = java.util.Collections.synchronizedSet(HashSet<Long>())

    /** True the first time it is called for [songId] in this app session (automatic search runs once per song). */
    fun claimAutoSearch(songId: Long): Boolean = autoSearched.add(songId)

    fun observe(songId: Long): Flow<SongLyrics?> = dao.observe(songId)
        .distinctUntilChanged()
        .map { it?.toModel() }

    suspend fun get(songId: Long): SongLyrics? = withContext(Dispatchers.IO) { dao.get(songId)?.toModel() }

    /** If MediaStore re-indexed the file under a new id, move its saved lyrics over. */
    suspend fun relinkIfMissing(song: Song) = withContext(Dispatchers.IO) {
        if (dao.get(song.id) != null) return@withContext
        dao.findByMetadata(song.title, song.artist)?.let { dao.upsert(it.copy(songId = song.id)) }
    }

    suspend fun save(song: Song, text: String, source: String) = withContext(Dispatchers.IO) {
        val existing = dao.get(song.id)
        dao.upsert(
            LyricsEntity(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                text = text.trim(),
                source = source,
                offsetMs = existing?.offsetMs ?: 0L,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun delete(songId: Long) = withContext(Dispatchers.IO) { dao.delete(songId) }

    suspend fun setOffset(songId: Long, offsetMs: Long) = withContext(Dispatchers.IO) {
        dao.setOffset(songId, offsetMs, System.currentTimeMillis())
    }

    /** Reads an .lrc (or plain text) file and saves it for [song]. */
    suspend fun importFile(song: Song, uri: Uri): SongLyrics = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IOException(t("Could not open the file"))
        val parsed = LrcParser.parse(text)
        if (parsed.isEmpty) throw IOException(t("The file doesn't contain any lyrics"))
        save(song, text, SOURCE_FILE)
        dao.get(song.id)!!.toModel()
    }

    suspend fun saveCandidate(song: Song, candidate: LyricsCandidate): SongLyrics = withContext(Dispatchers.IO) {
        save(song, candidate.bestText.orEmpty(), SOURCE_LRCLIB)
        dao.get(song.id)!!.toModel()
    }

    /** Looks the song up on LRCLIB using its title, artist, album and duration. */
    suspend fun searchOnline(song: Song): LyricsSearchResult = withContext(Dispatchers.IO) {
        val title = song.title
        val artist = song.artist.takeUnless { it.equals("Unknown artist", ignoreCase = true) }
        val durationSec = (song.durationMs / 1000.0).takeIf { it > 0 }
        try {
            // 1. Exact match on title + artist (+ album + duration).
            if (artist != null) {
                val exact = client.get(title, artist, song.album.takeUnless { it.equals("Unknown album", true) }, durationSec?.toInt())
                    ?: client.get(title, artist, null, durationSec?.toInt())
                if (exact != null) {
                    return@withContext LyricsSearchResult.Saved(saveCandidate(song, exact))
                }
            }
            // 2. Search, then rank by title, artist and duration.
            val ranked = LyricsMatcher.rank(
                candidates = client.search(title, artist),
                title = title,
                artist = artist,
                durationSec = durationSec,
                titleOf = { it.title },
                artistOf = { it.artist },
                durationOf = { it.durationSec },
                isSynced = { it.isSynced },
            )
            val top = ranked.firstOrNull() ?: return@withContext LyricsSearchResult.NotFound
            val runnerUp = ranked.getOrNull(1)
            if (top.confident && (runnerUp == null || !runnerUp.confident || top.score - runnerUp.score > 0.05)) {
                LyricsSearchResult.Saved(saveCandidate(song, top.item))
            } else {
                LyricsSearchResult.Choices(ranked.take(15).map { it.item })
            }
        } catch (e: IOException) {
            LyricsSearchResult.Failed(t("Couldn't reach the lyrics service. Check your connection and try again."))
        } catch (e: org.json.JSONException) {
            LyricsSearchResult.Failed(t("The lyrics service sent an unexpected response."))
        }
    }

    /** Manual search with the user's own words, for when tags are wrong. */
    suspend fun searchCandidates(title: String, artist: String?): LyricsSearchResult = withContext(Dispatchers.IO) {
        try {
            val results = client.search(title, artist?.takeIf { it.isNotBlank() })
            if (results.isEmpty()) LyricsSearchResult.NotFound else LyricsSearchResult.Choices(results.take(20))
        } catch (e: IOException) {
            LyricsSearchResult.Failed(t("Couldn't reach the lyrics service. Check your connection and try again."))
        } catch (e: org.json.JSONException) {
            LyricsSearchResult.Failed(t("The lyrics service sent an unexpected response."))
        }
    }

    private fun LyricsEntity.toModel() = SongLyrics(songId, text, source, offsetMs, LrcParser.parse(text))

    companion object {
        const val SOURCE_MANUAL = "Manual"
        const val SOURCE_FILE = "LRC file"
        const val SOURCE_LRCLIB = "LRCLIB"
    }
}
