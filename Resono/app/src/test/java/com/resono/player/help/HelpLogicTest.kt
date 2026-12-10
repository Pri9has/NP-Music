package com.resono.player.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpLogicTest {
    private val day = 24L * 60 * 60 * 1000
    private val start = 1_700_000_000_000L

    @Test
    fun asksOnlyAfterAWeekAndTwentySongs() {
        assertFalse(RatingPolicy.shouldAsk(start, 50, 0, false, start + 6 * day))
        assertFalse(RatingPolicy.shouldAsk(start, 19, 0, false, start + 30 * day))
        assertTrue(RatingPolicy.shouldAsk(start, 20, 0, false, start + 7 * day))
        assertFalse(RatingPolicy.shouldAsk(0, 100, 0, false, start))
    }

    @Test
    fun notNowWaitsAMonthAndARatingEndsIt() {
        val asked = start + 8 * day
        assertFalse(RatingPolicy.shouldAsk(start, 40, asked, false, asked + 29 * day))
        assertTrue(RatingPolicy.shouldAsk(start, 40, asked, false, asked + 30 * day))
        assertFalse(RatingPolicy.shouldAsk(start, 40, asked, true, asked + 300 * day))
        // A clock set backwards never blocks it for good.
        assertTrue(RatingPolicy.shouldAsk(start, 40, asked, false, asked - day))
    }

    @Test
    fun formBodyIsUrlEncoded() {
        val body = formBody(linkedMapOf("entry.1" to "Hello & thanks!", "entry.2" to "আমার গান"))
        assertEquals("entry.1=Hello+%26+thanks%21&entry.2=%E0%A6%86%E0%A6%AE%E0%A6%BE%E0%A6%B0+%E0%A6%97%E0%A6%BE%E0%A6%A8", body)
    }
}
