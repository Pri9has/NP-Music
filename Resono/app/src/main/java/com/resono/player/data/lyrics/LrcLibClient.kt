package com.resono.player.data.lyrics

import com.resono.player.domain.model.LyricsCandidate
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Minimal client for LRCLIB (https://lrclib.net), a free, open lyrics database that
 * needs no API key. Only the song's title, artist, album and duration are sent.
 * Blocking calls: use from a background dispatcher.
 */
class LrcLibClient(private val userAgent: String) {

    /** Exact lookup (server matches with a small duration tolerance). Null when not found. */
    fun get(title: String, artist: String, album: String?, durationSec: Int?): LyricsCandidate? {
        val body = request(
            "/api/get",
            mapOf(
                "track_name" to title,
                "artist_name" to artist,
                "album_name" to album,
                "duration" to durationSec?.toString(),
            ),
        ) ?: return null
        return parse(JSONObject(body))
    }

    /** Free search by title and artist; returns up to ~20 candidates. */
    fun search(title: String, artist: String?): List<LyricsCandidate> {
        val body = request("/api/search", mapOf("track_name" to title, "artist_name" to artist)) ?: return emptyList()
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { parse(array.getJSONObject(it)) }
    }

    private fun parse(json: JSONObject): LyricsCandidate? {
        if (json.optBoolean("instrumental", false)) return null
        val candidate = LyricsCandidate(
            id = json.optLong("id"),
            title = json.optString("trackName"),
            artist = json.optString("artistName"),
            album = json.optString("albumName").takeIf { it.isNotBlank() && it != "null" },
            durationSec = json.optDouble("duration", 0.0),
            syncedLyrics = json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" },
            plainLyrics = json.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" },
        )
        return candidate.takeIf { it.bestText != null }
    }

    /** Returns the body; null when nothing matches (404, or 400 for incomplete metadata); throws IOException otherwise. */
    private fun request(path: String, params: Map<String, String?>): String? {
        val query = params.filterValues { !it.isNullOrBlank() }
            .entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val connection = URL("$BASE$path?$query").openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json")
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader().use { it.readText() }
                HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_REQUEST -> null
                else -> throw IOException("Lyrics service returned HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val BASE = "https://lrclib.net"
    }
}
