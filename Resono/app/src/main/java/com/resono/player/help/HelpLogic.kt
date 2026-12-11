package com.resono.player.help

import java.net.URLEncoder

/** URL-encoded form body, as a browser sends it when a Google Form is submitted. */
internal fun formBody(fields: Map<String, String>): String =
    fields.entries.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }

/**
 * When the rating card shows on Home. Pure, so it is unit-tested.
 *
 * A new user sees it after [NEW_USER_DAYS] days and [NEW_USER_SONGS] songs; after every
 * update it comes back [UPDATE_DAYS] days and [UPDATE_SONGS] songs later, unless this version
 * was already rated. "Not now" hides it for [SNOOZE_DAYS] days.
 */
internal object RatingPolicy {
    const val NEW_USER_DAYS = 3
    const val NEW_USER_SONGS = 10
    const val UPDATE_DAYS = 2
    const val UPDATE_SONGS = 5
    const val SNOOZE_DAYS = 5
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * @param versionSince when this version was first opened
     * @param songsSinceVersion songs started since then
     * @param updated whether this version came as an update (not the first install)
     * @param ratedVersion the version the user last rated, or null
     * @param snoozedAt when "Not now" was last tapped, or 0
     */
    fun shouldShowCard(
        version: String,
        versionSince: Long,
        songsSinceVersion: Int,
        updated: Boolean,
        ratedVersion: String?,
        snoozedAt: Long,
        now: Long,
    ): Boolean {
        if (ratedVersion == version || versionSince <= 0) return false
        // A clock set backwards never blocks the card for good.
        if (now < versionSince) return false
        val days = if (updated) UPDATE_DAYS else NEW_USER_DAYS
        val songs = if (updated) UPDATE_SONGS else NEW_USER_SONGS
        if (now - versionSince < days * DAY_MS || songsSinceVersion < songs) return false
        return snoozedAt <= 0 || now < snoozedAt || now - snoozedAt >= SNOOZE_DAYS * DAY_MS
    }

    /** Stars given in [version] (one rating per version), or 0 if it hasn't been rated yet. */
    fun starsFor(version: String, ratedVersion: String?, stars: Int): Int =
        if (ratedVersion == version) stars.coerceIn(0, 5) else 0

    /** Whether feedback was already sent in [version] (one message per version). */
    fun feedbackSentIn(version: String, feedbackVersion: String?): Boolean = feedbackVersion == version
}
