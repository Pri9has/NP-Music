package com.resono.player.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesLineTagsAndSkipsMetadata() {
        val lrc = """
            [ti:Sample]
            [ar:Someone]
            [00:01.50]First line
            [00:04.20]Second line
            [01:02.345]Third line
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        assertTrue(parsed.synced)
        assertEquals(3, parsed.lines.size)
        assertEquals(1_500L, parsed.lines[0].startMs)
        assertEquals("Second line", parsed.lines[1].text)
        assertEquals(62_345L, parsed.lines[2].startMs)
    }

    @Test
    fun repeatedTagsProduceSortedLines() {
        val parsed = LrcParser.parse("[00:10.00][00:30.00]Chorus\n[00:20.00]Verse")
        assertEquals(listOf(10_000L, 20_000L, 30_000L), parsed.lines.map { it.startMs })
        assertEquals(listOf("Chorus", "Verse", "Chorus"), parsed.lines.map { it.text })
    }

    @Test
    fun offsetTagShiftsLinesEarlier() {
        val parsed = LrcParser.parse("[offset:+500]\n[00:02.00]Line\n[00:00.20]Intro")
        assertEquals(listOf(0L, 1_500L), parsed.lines.map { it.startMs })
    }

    @Test
    fun wordTimestampsAreParsed() {
        val parsed = LrcParser.parse("[00:05.00]<00:05.00>Hello <00:05.60>bright <00:06.10>day")
        val line = parsed.lines.single()
        assertEquals("Hello bright day", line.text)
        assertEquals(listOf(5_000L, 5_600L, 6_100L), line.words.map { it.startMs })
        assertTrue(parsed.hasWordTiming)
    }

    @Test
    fun repeatedLineShiftsWordTimes() {
        val parsed = LrcParser.parse("[00:01.00][00:11.00]<00:01.00>One <00:01.50>two")
        assertEquals(listOf(1_000L, 1_500L), parsed.lines[0].words.map { it.startMs })
        assertEquals(listOf(11_000L, 11_500L), parsed.lines[1].words.map { it.startMs })
    }

    @Test
    fun textWithoutTagsIsPlain() {
        val parsed = LrcParser.parse("\n\nJust words\n\nMore words\n\n")
        assertFalse(parsed.synced)
        assertEquals(listOf("Just words", "", "More words"), parsed.lines.map { it.text })
        assertEquals(-1, parsed.indexAt(10_000))
    }

    @Test
    fun indexAtFindsCurrentLine() {
        val parsed = LrcParser.parse("[00:01.00]A\n[00:03.00]B\n[00:05.00]C")
        assertEquals(-1, parsed.indexAt(500))
        assertEquals(0, parsed.indexAt(1_000))
        assertEquals(0, parsed.indexAt(2_999))
        assertEquals(1, parsed.indexAt(3_000))
        assertEquals(2, parsed.indexAt(60_000))
        assertEquals(5_000L + 5_000L, parsed.endOf(2))
    }

    @Test
    fun emptyAndBlankInputs() {
        assertTrue(LrcParser.parse("").isEmpty)
        assertTrue(LrcParser.parse("[ar:Nobody]\n[ti:Nothing]").isEmpty)
    }

    @Test
    fun formatAndRetag() {
        assertEquals("[01:05.43]", LrcParser.formatTag(65_437))
        assertEquals("[00:00.00]", LrcParser.formatTag(-50))
        assertEquals("[00:12.30]Hello", LrcParser.retag("[00:01.00]Hello", 12_300))
        assertEquals("[00:12.30]Hello", LrcParser.retag("Hello", 12_300))
    }

    @Test
    fun byteOrderMarkIsIgnored() {
        val parsed = LrcParser.parse("﻿[00:01.00]Line")
        assertEquals(1, parsed.lines.size)
        assertEquals("Line", parsed.lines[0].text)
    }
}
