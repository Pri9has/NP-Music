package com.resono.player.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatcherTest {

    private data class C(val title: String, val artist: String, val duration: Double, val synced: Boolean = true)

    private fun rank(list: List<C>, title: String, artist: String?, duration: Double?) =
        LyricsMatcher.rank(list, title, artist, duration, { it.title }, { it.artist }, { it.duration }, { it.synced })

    @Test
    fun normalizeDropsDecorations() {
        assertEquals("song name", LyricsMatcher.normalize("Song Name (Remastered 2011)"))
        assertEquals("song name", LyricsMatcher.normalize("Song  Name feat. Someone"))
        assertEquals("song name", LyricsMatcher.normalize("SONG-NAME!"))
    }

    @Test
    fun exactMatchIsConfident() {
        val result = rank(listOf(C("River Lights", "The Band", 201.0)), "River Lights", "The Band", 200.0)
        assertEquals(1, result.size)
        assertTrue(result[0].confident)
    }

    @Test
    fun durationTooFarIsDropped() {
        val result = rank(listOf(C("River Lights", "The Band", 260.0)), "River Lights", "The Band", 200.0)
        assertTrue(result.isEmpty())
    }

    @Test
    fun differentTitleIsDropped() {
        val result = rank(listOf(C("Completely Other", "The Band", 200.0)), "River Lights", "The Band", 200.0)
        assertTrue(result.isEmpty())
    }

    @Test
    fun wrongArtistIsNotConfident() {
        val result = rank(listOf(C("River Lights", "Someone Else", 200.0)), "River Lights", "The Band", 200.0)
        assertEquals(1, result.size)
        assertFalse(result[0].confident)
    }

    @Test
    fun closerDurationAndSyncedRankFirst() {
        val result = rank(
            listOf(
                C("River Lights", "The Band", 207.0, synced = false),
                C("River Lights", "The Band", 200.5, synced = true),
            ),
            "River Lights", "The Band", 200.0,
        )
        assertEquals(200.5, result[0].item.duration, 0.0)
        assertTrue(result[0].confident)
        assertFalse(result[1].confident)
    }

    @Test
    fun unknownArtistStillMatchesButIsNotConfident() {
        val result = rank(listOf(C("River Lights", "The Band", 200.0)), "River Lights", "Unknown artist", 200.0)
        assertEquals(1, result.size)
        assertFalse(result[0].confident)
    }
}
