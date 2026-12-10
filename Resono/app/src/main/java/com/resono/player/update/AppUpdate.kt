package com.resono.player.update

// Plain Kotlin (no Android), so the choice of release and the dialog's timing are unit-tested.

/** A published release that is newer than the installed build. */
data class AppUpdate(
    val build: Int,
    val versionName: String?,
    /** Direct link to N-Music.apk (falls back to the release page if the APK is missing). */
    val downloadUrl: String,
    val pageUrl: String,
    /** Size of the APK in bytes, when GitHub reports it. */
    val sizeBytes: Long? = null,
    /** When the release was published, as GitHub's ISO-8601 time ("2026-12-10T04:06:40Z"). */
    val publishedAt: String? = null,
    /** Notes of every release newer than the installed one, newest first (at most [MAX_NOTES]). */
    val notes: List<ReleaseNotes> = emptyList(),
) {
    val versionLabel: String get() = versionName ?: "build $build"

    companion object {
        const val MAX_NOTES = 5
    }
}

/** The parts of a GitHub release the update check uses. */
data class ReleaseInfo(
    val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val body: String? = null,
    val pageUrl: String? = null,
    val publishedAt: String? = null,
    val assets: List<Asset> = emptyList(),
) {
    data class Asset(val name: String, val url: String, val size: Long?)
}

/** Chooses what to offer from GitHub's release list. */
object ReleaseSelector {
    private const val RELEASES_PAGE = "https://github.com/Pri9has/NP-Music/releases/latest"
    private const val APK_NAME = "N-Music.apk"

    /** Picks the newest usable release above [currentBuild] and gathers the notes since then. */
    fun select(releases: List<ReleaseInfo>, currentBuild: Int): AppUpdate? {
        val newer = releases
            .filter { !it.draft && !it.prerelease }
            .mapNotNull { release -> ReleaseTag.buildNumber(release.tag)?.let { it to release } }
            .filter { (build, _) -> build > currentBuild }
            .distinctBy { (build, _) -> build }
            .sortedByDescending { (build, _) -> build }
        val (build, latest) = newer.firstOrNull() ?: return null
        val pageUrl = latest.pageUrl?.takeIf { it.startsWith("https://") } ?: RELEASES_PAGE
        val apks = latest.assets.filter { it.url.startsWith("https://") }
        val apk = apks.firstOrNull { it.name == APK_NAME } ?: apks.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        return AppUpdate(
            build = build,
            versionName = ReleaseTag.versionName(latest.tag),
            downloadUrl = apk?.url ?: pageUrl,
            pageUrl = pageUrl,
            sizeBytes = apk?.size?.takeIf { it > 0 },
            publishedAt = latest.publishedAt?.takeIf { it.isNotBlank() },
            notes = newer.take(AppUpdate.MAX_NOTES).map { (b, release) ->
                ReleaseNotes(ReleaseTag.versionName(release.tag), b, ReleaseNotesParser.parse(release.body))
            },
        )
    }
}

/** When the update dialog may ask again. Pure, so it can be unit-tested. */
internal object UpdatePolicy {
    /** "Update later" waits this long before asking about the same release again. */
    const val SNOOZE_MS = 24L * 60 * 60 * 1000

    /** Opening the app checks GitHub again only after this long. */
    const val RECHECK_MS = 30L * 60 * 1000

    /**
     * True when the dialog should show [build]: it is not snoozed, or the snooze has run out, or a
     * newer release came out after "Update later". A snooze that ends implausibly far ahead (the
     * clock was moved back) counts as over.
     */
    fun shouldPrompt(build: Int, snoozedBuild: Int, snoozedUntil: Long, now: Long): Boolean {
        if (build > snoozedBuild) return true
        val left = snoozedUntil - now
        return left <= 0 || left > SNOOZE_MS
    }
}
