package com.resono.player

import com.resono.player.domain.model.AlphabetIndex
import com.resono.player.domain.model.FastScrollMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlphabetIndexTest {

    private fun section(index: AlphabetIndex, label: String) = index.sections.indexOfFirst { it.label == label }

    @Test
    fun labelsUseFirstLetterWithoutAccents() {
        assertEquals("B", AlphabetIndex.labelFor("Bohemian Rhapsody"))
        assertEquals("B", AlphabetIndex.labelFor("  blue"))
        assertEquals("E", AlphabetIndex.labelFor("Été"))
        assertEquals("#", AlphabetIndex.labelFor("2 Become 1"))
        assertEquals("#", AlphabetIndex.labelFor("(Interlude)"))
        assertEquals("#", AlphabetIndex.labelFor(""))
        assertEquals(AlphabetIndex.BENGALI, AlphabetIndex.labelFor("আমার সোনার বাংলা"))
        assertEquals("#", AlphabetIndex.labelFor("Привет"))
    }

    @Test
    fun railHasSymbolsAndAllLettersAndBengaliOnlyWhenPresent() {
        val latin = AlphabetIndex.build(listOf("Alpha", "Beta"))
        assertEquals(27, latin.sections.size)
        assertEquals("#", latin.sections.first().label)
        assertEquals("Z", latin.sections.last().label)

        val mixed = AlphabetIndex.build(listOf("Alpha", "একলা চলো রে"))
        assertEquals(28, mixed.sections.size)
        assertEquals(AlphabetIndex.BENGALI, mixed.sections.last().label)
    }

    @Test
    fun jumpsToFirstSongOfEachLetterAndDimsEmptyOnes() {
        // Same order as the library's title sort (digits first, then letters).
        val titles = listOf("1999", "Africa", "Angels", "Bad", "Believer", "Creep", "Yesterday")
        val index = AlphabetIndex.build(titles)
        assertEquals(0, index.targetFor(section(index, "#")))
        assertEquals(1, index.targetFor(section(index, "A")))
        assertEquals(3, index.targetFor(section(index, "B")))
        assertEquals(5, index.targetFor(section(index, "C")))
        assertEquals(6, index.targetFor(section(index, "Y")))
        assertNull(index.targetFor(section(index, "D")))
        assertFalse(index.sections[section(index, "Q")].enabled)
        assertTrue(index.sections[section(index, "B")].enabled)
    }

    @Test
    fun highlightFollowsTheItemAtTheTop() {
        val index = AlphabetIndex.build(listOf("Africa", "Bad", "Believer", "Creep"))
        assertEquals(section(index, "A"), index.sectionAt(0))
        assertEquals(section(index, "B"), index.sectionAt(2))
        assertEquals("C", index.labelAt(3))
        // Out-of-range positions clamp instead of crashing.
        assertEquals(section(index, "C"), index.sectionAt(99))
        assertEquals(section(index, "A"), index.sectionAt(-5))
    }

    @Test
    fun descendingListsJumpToTopOfEachGroup() {
        val titles = listOf("Creep", "Believer", "Bad", "Africa")
        val index = AlphabetIndex.build(titles)
        assertEquals(1, index.targetFor(section(index, "B")))
        assertEquals(3, index.targetFor(section(index, "A")))
    }

    @Test
    fun emptyListIsSafe() {
        val index = AlphabetIndex.build(emptyList())
        assertEquals(-1, index.sectionAt(0))
        assertNull(index.labelAt(0))
        assertTrue(index.sections.none { it.enabled })
    }

    @Test
    fun largeLibraryBuildsQuickly() {
        val titles = List(20_000) { i -> ('A' + i % 26) + "song $i" }.sorted()
        val start = System.nanoTime()
        val index = AlphabetIndex.build(titles)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(20_000, index.size)
        assertTrue("took $ms ms", ms < 500)
    }

    @Test
    fun fastScrollFractionAndIndexRoundTrip() {
        assertEquals(0f, FastScrollMath.fraction(0, 0, 100, 1000, 10), 0.0001f)
        assertEquals(1f, FastScrollMath.fraction(990, 0, 100, 1000, 10), 0.0001f)
        assertEquals(0.5f, FastScrollMath.fraction(495, 0, 100, 1000, 10), 0.0001f)
        // Partly scrolled first item counts as a fraction of an item.
        assertEquals(495.5f / 990f, FastScrollMath.fraction(495, 50, 100, 1000, 10), 0.0001f)
        assertEquals(0, FastScrollMath.indexFor(0f, 1000, 10))
        assertEquals(990, FastScrollMath.indexFor(1f, 1000, 10))
        assertEquals(495, FastScrollMath.indexFor(0.5f, 1000, 10))
        // Everything fits: no scrolling.
        assertEquals(0f, FastScrollMath.fraction(0, 0, 100, 5, 10), 0.0001f)
        assertEquals(0, FastScrollMath.indexFor(0.7f, 5, 10))
    }

    @Test
    fun railEntryUnderFinger() {
        assertEquals(0, FastScrollMath.entryAt(-10f, 270f, 27))
        assertEquals(0, FastScrollMath.entryAt(5f, 270f, 27))
        assertEquals(2, FastScrollMath.entryAt(25f, 270f, 27))
        assertEquals(26, FastScrollMath.entryAt(269f, 270f, 27))
        assertEquals(26, FastScrollMath.entryAt(400f, 270f, 27))
    }
}
