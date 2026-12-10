package com.resono.player.update

import android.content.Context
import com.resono.player.BuildConfig
import org.json.JSONArray
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Asks GitHub for the N Music releases. Only a plain request for the public release list is
 * sent: nothing about the user, the device or the library. The reply is cached with its ETag,
 * so a check that finds nothing new costs GitHub's rate limit nothing.
 * Blocking calls: use from a background dispatcher.
 */
object UpdateChecker {
    private const val RELEASES = "https://api.github.com/repos/Pri9has/NP-Music/releases?per_page=10"

    /**
     * The newest release when it is newer than [currentBuild], with the notes of every release in
     * between; null when this build is current. Throws [IOException] when GitHub can't be reached
     * or answers with an error.
     */
    @Synchronized
    fun findNewer(context: Context, currentBuild: Int = BuildConfig.VERSION_CODE): AppUpdate? {
        val body = fetchReleases(context) ?: return null
        val releases = try {
            parse(body)
        } catch (e: JSONException) {
            throw IOException("Unexpected reply from GitHub", e)
        }
        return ReleaseSelector.select(releases, currentBuild)
    }

    private fun parse(body: String): List<ReleaseInfo> {
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { i ->
            val json = array.optJSONObject(i) ?: return@mapNotNull null
            val assets = json.optJSONArray("assets")
            ReleaseInfo(
                tag = json.optString("tag_name"),
                draft = json.optBoolean("draft"),
                prerelease = json.optBoolean("prerelease"),
                body = json.optString("body").takeUnless { json.isNull("body") },
                pageUrl = json.optString("html_url").takeIf { it.isNotEmpty() },
                publishedAt = json.optString("published_at").takeUnless { json.isNull("published_at") },
                assets = if (assets == null) {
                    emptyList()
                } else {
                    (0 until assets.length()).mapNotNull { j ->
                        val asset = assets.optJSONObject(j) ?: return@mapNotNull null
                        ReleaseInfo.Asset(
                            name = asset.optString("name"),
                            url = asset.optString("browser_download_url"),
                            size = asset.optLong("size", -1L).takeIf { it > 0 },
                        )
                    }
                },
            )
        }
    }

    /** The release list as JSON, from GitHub or, when nothing changed, from the cache. Null if there are no releases. */
    private fun fetchReleases(context: Context): String? {
        val dir = File(context.cacheDir, "updates")
        val cachedBody = File(dir, "releases.json")
        val cachedTag = File(dir, "releases.etag")
        val etag = runCatching { if (cachedBody.isFile) cachedTag.readText().trim() else "" }.getOrDefault("")

        val connection = URL(RELEASES).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "NMusic/${BuildConfig.VERSION_NAME} (Android music player)")
            if (etag.isNotEmpty()) connection.setRequestProperty("If-None-Match", etag)
            return when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val newTag = connection.getHeaderField("ETag").orEmpty()
                    runCatching {
                        dir.mkdirs()
                        cachedBody.writeText(body)
                        if (newTag.isNotEmpty()) cachedTag.writeText(newTag) else cachedTag.delete()
                    }
                    body
                }
                HttpURLConnection.HTTP_NOT_MODIFIED -> try {
                    cachedBody.readText()
                } catch (e: IOException) {
                    cachedTag.delete() // the next check asks for the full list again
                    throw e
                }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IOException("GitHub returned HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }
}
