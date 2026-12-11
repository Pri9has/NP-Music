package com.resono.player.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpLogicTest {
    private val day = 24L * 60 * 60 * 1000
    private val start = 1_700_000_000_000L

    private fun show(since: Long, songs: Int, updated: Boolean, rated: String? = null, snoozed: Long = 0, now: Long) =
        RatingPolicy.shouldShowCard("1.8.0", since, songs, updated, rated, snoozed, now)

    @Test
    fun newUsersSeeTheCardAfterThreeDaysAndTenSongs() {
        assertFalse(show(start, 50, updated = false, now = start + 2 * day))
        assertFalse(show(start, 9, updated = false, now = start + 10 * day))
        assertTrue(show(start, 10, updated = false, now = start + 3 * day))
    }

    @Test
    fun afterAnUpdateItComesBackSoonerUnlessThisVersionWasRated() {
        assertTrue(show(start, 5, updated = true, rated = "1.7.0", now = start + 2 * day))
        assertFalse(show(start, 5, updated = true, rated = "1.8.0", now = start + 30 * day))
        assertFalse(show(start, 4, updated = true, now = start + 30 * day))
    }

    @Test
    fun notNowHidesItForFiveDays() {
        val snoozed = start + 4 * day
        assertFalse(show(start, 20, updated = false, snoozed = snoozed, now = snoozed + 4 * day))
        assertTrue(show(start, 20, updated = false, snoozed = snoozed, now = snoozed + 5 * day))
        // A clock set backwards never blocks it for good.
        assertTrue(show(start, 20, updated = false, snoozed = snoozed, now = snoozed - day))
        assertFalse(show(0, 20, updated = false, now = start))
    }

    @Test
    fun oneRatingAndOneFeedbackPerVersion() {
        assertEquals(4, RatingPolicy.starsFor("1.8.1", "1.8.1", 4))
        // A rating from an older version doesn't count for this one.
        assertEquals(0, RatingPolicy.starsFor("1.8.1", "1.8.0", 4))
        assertEquals(0, RatingPolicy.starsFor("1.8.1", null, 0))
        assertEquals(5, RatingPolicy.starsFor("1.8.1", "1.8.1", 9))
        assertTrue(RatingPolicy.feedbackSentIn("1.8.1", "1.8.1"))
        assertFalse(RatingPolicy.feedbackSentIn("1.8.1", "1.8.0"))
        assertFalse(RatingPolicy.feedbackSentIn("1.8.1", null))
    }

    @Test
    fun formBodyIsUrlEncoded() {
        val body = formBody(linkedMapOf("entry.1" to "Hello & thanks!", "entry.2" to "আমার গান"))
        assertEquals("entry.1=Hello+%26+thanks%21&entry.2=%E0%A6%86%E0%A6%AE%E0%A6%BE%E0%A6%B0+%E0%A6%97%E0%A6%BE%E0%A6%A8", body)
    }
}
