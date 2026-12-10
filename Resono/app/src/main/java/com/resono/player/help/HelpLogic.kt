package com.resono.player.help

import java.net.URLEncoder

/** URL-encoded form body, as a browser sends it when a Google Form is submitted. */
internal fun formBody(fields: Map<String, String>): String =
    fields.entries.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }

/** When to ask for a rating. Pure, so it is unit-tested. */
internal object RatingPolicy {
    const val MIN_DAYS = 7
    const val MIN_SONGS = 20
    const val SNOOZE_DAYS = 30
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** After a week and 20 songs; again 30 days after "Not now"; never after a rating. */
    fun shouldAsk(firstOpen: Long, songsPlayed: Int, lastAsked: Long, rated: Boolean, now: Long): Boolean {
        if (rated || firstOpen <= 0 || now < firstOpen) return false
        if (now - firstOpen < MIN_DAYS * DAY_MS || songsPlayed < MIN_SONGS) return false
        return lastAsked <= 0 || now - lastAsked >= SNOOZE_DAYS * DAY_MS || now < lastAsked
    }
}
