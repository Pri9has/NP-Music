package com.resono.player.data.artwork

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A cover found online: a small picture for the list and a large one to use. */
data class OnlineCover(
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val imageUrl: String,
    val source: String,
)

/**
 * Looks up album covers in two free catalogues that need no account or key: the iTunes Search
 * API and Deezer. Only the search words (the album and artist, or the title) are sent.
 * Blocking calls: use from a background dispatcher.
 */
class OnlineArtworkClient(private val userAgent: String) {

    /** Covers matching [query], from both catalogues, best matches first, without duplicates. */
    fun search(query: String): List<OnlineCover> {
        val words = query.trim()
        if (words.isEmpty()) return emptyList()
        val itunes = runCatching { searchItunes(words) }
        val deezer = runCatching { searchDeezer(words) }
        if (itunes.isFailure && deezer.isFailure) throw (itunes.exceptionOrNull() as? IOException ?: IOException("Search failed"))
        val a = itunes.getOrDefault(emptyList())
        val b = deezer.getOrDefault(emptyList())
        // Interleave so both catalogues show near the top.
        val merged = ArrayList<OnlineCover>()
        for (i in 0 until maxOf(a.size, b.size)) {
            a.getOrNull(i)?.let(merged::add)
            b.getOrNull(i)?.let(merged::add)
        }
        val seen = HashSet<String>()
        return merged.filter { seen.add((it.title + "\u0000" + it.artist).lowercase()) }
    }

    /** Downloads a cover image (at most 12 MB). */
    fun download(url: String): ByteArray {
        val connection = open(url)
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_IMAGE_BYTES) throw IOException("Image too large")
                }
                return out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun searchItunes(words: String): List<OnlineCover> {
        val body = get("https://itunes.apple.com/search?media=music&entity=album&limit=$LIMIT&term=${encode(words)}")
        val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val r = results.getJSONObject(i)
            val small = r.optString("artworkUrl100").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            OnlineCover(
                title = r.optString("collectionName"),
                artist = r.optString("artistName"),
                thumbnailUrl = small.replace("100x100bb", "300x300bb"),
                imageUrl = small.replace("100x100bb", "1200x1200bb"),
                source = "iTunes",
            )
        }
    }

    private fun searchDeezer(words: String): List<OnlineCover> {
        val body = get("https://api.deezer.com/search/album?limit=$LIMIT&q=${encode(words)}")
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val r = data.getJSONObject(i)
            val big = r.optString("cover_xl").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            OnlineCover(
                title = r.optString("title"),
                artist = r.optJSONObject("artist")?.optString("name").orEmpty(),
                thumbnailUrl = r.optString("cover_medium").takeIf { it.startsWith("http") } ?: big,
                imageUrl = big,
                source = "Deezer",
            )
        }
    }

    private fun get(url: String): String {
        val connection = open(url)
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json, image/*")
        }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private companion object {
        const val LIMIT = 12
        const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
    }
}
