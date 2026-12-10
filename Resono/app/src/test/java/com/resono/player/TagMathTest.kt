package com.resono.player

import com.resono.player.data.tags.TagEdit
import com.resono.player.data.tags.TagMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagMathTest {
    @Test
    fun editedAlbumsGroupByNameAndFolder() {
        val a = TagMath.albumIdFor("Moner Kotha", "/storage/emulated/0/Music/Live")
        assertEquals(a, TagMath.albumIdFor(" moner kotha ", "/storage/emulated/0/Music/Live/"))
        assertNotEquals(a, TagMath.albumIdFor("Moner Kotha", "/storage/emulated/0/Music/Other"))
        assertNotEquals(a, TagMath.albumIdFor("Another", "/storage/emulated/0/Music/Live"))
        assertTrue(a < 0)
    }

    @Test
    fun numbersAndCleaning() {
        assertEquals(2019, TagMath.number(" 2019 "))
        assertEquals(3, TagMath.number("3/12"))
        assertEquals(0, TagMath.number("abc"))
        val e = TagEdit(" Title ", " Artist ", "", year = 12345, track = 4).cleaned()
        assertEquals("Title", e.title)
        assertEquals(0, e.year)
        assertEquals(4, e.track)
        assertFalse(TagEdit(" ", "a", "b").isValid)
    }
}
