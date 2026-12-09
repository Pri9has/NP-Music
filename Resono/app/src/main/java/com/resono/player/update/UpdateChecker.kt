package com.resono.player.update

import com.resono.player.BuildConfig
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A published release that is newer than the installed build. */
data class AppUpdate(
    val build: Int,
    val versionName: String?,
    /** Direct link to N-Music.apk (falls back to the release page if the APK is missing). */
    val downloadUrl: String,
    val pageUrl: String,
) {
    val label: String get() = if (versionName != null) "$versionName (build $build)" else "build $build"
}

/**
 * Asks GitHub for the newest N Music release. Only a plain request for the public
 * release list is sent: nothing about the user, the device or the library.
 * Blocking calls: use from a background dispatcher.
 */
object UpdateChecker {
    private const val LATEST_RELEASE = "https://api.github.com/repos/Pri9has/NP-Music/releases/latest"
    private const val RELEASES_PAGE = "https://github.com/Pri9has/NP-Music/releases/latest"
    private const val APK_NAME = "N-Music.apk"

    /**
     * The latest release when it is newer than [currentBuild], null when this build is current.
     * Throws [IOException] when GitHub can't be reached or answers with an error.
     */
    fun findNewer(currentBuild: Int = BuildConfig.VERSION_CODE): AppUpdate? =
        fetchLatest()?.takeIf { it.build > currentBuild }

    private fun fetchLatest(): AppUpdate? {
        val connection = URL(LATEST_RELEASE).openConnection() as HttpURLConnection
        val body = try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "NMusic/${BuildConfig.VERSION_NAME} (Android music player)")
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader().use { it.readText() }
                HttpURLConnection.HTTP_NOT_FOUND -> return null // no published release yet
                else -> throw IOException("GitHub returned HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
        return try {
            parse(JSONObject(body))
        } catch (e: org.json.JSONException) {
            throw IOException("Unexpected reply from GitHub", e)
        }
    }

    private fun parse(json: JSONObject): AppUpdate? {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
        val tag = json.optString("tag_name")
        val build = ReleaseTag.buildNumber(tag) ?: return null
        val pageUrl = json.optString("html_url").takeIf { it.startsWith("https://") } ?: RELEASES_PAGE

        val assets = json.optJSONArray("assets")
        val apks = buildList {
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val url = asset.optString("browser_download_url")
                    if (url.startsWith("https://")) add(asset.optString("name") to url)
                }
            }
        }
        val apkUrl = apks.firstOrNull { it.first == APK_NAME }?.second
            ?: apks.firstOrNull { it.first.endsWith(".apk", ignoreCase = true) }?.second

        return AppUpdate(
            build = build,
            versionName = ReleaseTag.versionName(tag),
            downloadUrl = apkUrl ?: pageUrl,
            pageUrl = pageUrl,
        )
    }
}
