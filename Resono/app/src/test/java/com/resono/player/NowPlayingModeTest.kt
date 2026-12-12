package com.resono.player

import com.resono.player.data.lyrics.LyricsTiming
import com.resono.player.domain.model.CoverLyricsGeometry
import com.resono.player.domain.model.NowPlayingLayout
import com.resono.player.domain.model.LyricLine
import com.resono.player.domain.model.LyricWord
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.domain.model.BackgroundType
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.DisplayKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingModeTest {

    @Test
    fun storedModeIsRestored() {
        NowPlayingMode.entries.forEach { mode ->
            assertEquals(mode, NowPlayingMode.resolve(mode.name, legacyDynamicCover = null))
            assertEquals(mode, NowPlayingMode.resolve(mode.name, legacyDynamicCover = false))
        }
    }

    @Test
    fun olderVersionsMapFromTheDynamicCoverSwitch() {
        assertEquals(NowPlayingMode.PLAIN_COVER, NowPlayingMode.resolve(null, legacyDynamicCover = false))
        assertEquals(NowPlayingMode.DYNAMIC_COVER, NowPlayingMode.resolve(null, legacyDynamicCover = true))
        assertEquals(NowPlayingMode.DYNAMIC_COVER, NowPlayingMode.resolve(null, legacyDynamicCover = null))
        assertEquals(NowPlayingMode.DYNAMIC_COVER, NowPlayingMode.resolve("SOMETHING_OLD", legacyDynamicCover = null))
    }

    @Test
    fun onlyTheLyricsModesAutoHide() {
        val hiding = NowPlayingMode.entries.filter { it.autoHides }
        assertEquals(
            listOf(NowPlayingMode.COVER_LYRICS, NowPlayingMode.DYNAMIC_LYRICS, NowPlayingMode.ROUND_LYRICS, NowPlayingMode.LYRICS_ONLY),
            hiding,
        )
        assertFalse(NowPlayingMode.LYRICS_ONLY.showsCover)
        assertTrue(NowPlayingMode.LYRICS_ONLY.showsLyrics)
        assertFalse(NowPlayingMode.PLAIN_COVER.showsLyrics || NowPlayingMode.DYNAMIC_COVER.showsLyrics)
        assertTrue(NowPlayingMode.DYNAMIC_COVER.dynamic && NowPlayingMode.DYNAMIC_LYRICS.dynamic)
        assertEquals(7, NowPlayingMode.entries.size)
    }

    @Test
    fun framesAndRoundDesignsBelongToTheirModes() {
        assertEquals(listOf(NowPlayingMode.PLAIN_COVER, NowPlayingMode.COVER_LYRICS), NowPlayingMode.entries.filter { it.framed })
        assertEquals(listOf(NowPlayingMode.ROUND_LYRICS, NowPlayingMode.ROUND_COVER), NowPlayingMode.entries.filter { it.round })
        assertFalse(NowPlayingMode.ROUND_LYRICS.dynamic)
        assertTrue(NowPlayingMode.ROUND_LYRICS.showsCover && NowPlayingMode.ROUND_LYRICS.showsLyrics)
    }

    @Test
    fun typewriterFollowsWordTimestamps() {
        val line = LyricLine(
            1_000, "ab cd",
            listOf(LyricWord(1_000, "ab "), LyricWord(2_000, "cd")),
        )
        assertEquals(0, LyricsTiming.typedCount(line, 4_000, 900, 1f))
        assertEquals(0, LyricsTiming.typedCount(line, 4_000, 1_000, 1f))
        assertEquals(1, LyricsTiming.typedCount(line, 4_000, 1_500, 1f)) // half of "ab "
        assertEquals(3, LyricsTiming.typedCount(line, 4_000, 2_000, 1f))
        assertEquals(4, LyricsTiming.typedCount(line, 4_000, 3_000, 1f)) // half of "cd"
        assertEquals(5, LyricsTiming.typedCount(line, 4_000, 9_000, 1f))
    }

    @Test
    fun typewriterWithoutWordTimesFinishesWellBeforeTheNextLine() {
        val line = LyricLine(10_000, "hello world", emptyList())
        assertEquals(0, LyricsTiming.typedCount(line, 12_000, 10_000, 1f))
        // 11 chars × 45 ms = 495 ms, capped at 70 % of the 2 s line → done by 10.5 s.
        assertEquals(11, LyricsTiming.typedCount(line, 12_000, 10_500, 1f))
        val fast = LyricLine(0, "a much longer line of lyrics here", emptyList())
        // 1 s line: typing capped at 700 ms.
        assertEquals(fast.text.length, LyricsTiming.typedCount(fast, 1_000, 700, 1f))
        assertTrue(LyricsTiming.typedCount(fast, 1_000, 350, 1f) in 1 until fast.text.length)
    }

    @Test
    fun hiddenCompositionIsVerticallyCentred() {
        for ((w, h) in listOf(363f to 860f, 340f to 640f, 600f to 1200f, 300f to 500f)) {
            val g = NowPlayingLayout.centered(w, h)
            val blockBottom = g.coverTop + g.coverSide + g.gap + (h - g.coverTop - g.coverSide - g.gap - g.lyricsInset)
            assertEquals(h - g.lyricsInset, blockBottom, 0.01f)
            // Space above the cover equals space below the lyrics window.
            assertEquals(g.coverTop, g.lyricsInset, 0.01f)
            assertTrue(g.coverSide <= w && g.coverSide <= 320f)
            assertTrue(g.coverTop >= 0f)
        }
    }

    @Test
    fun hiddenCoverGrowsOnlySlightly() {
        val g = NowPlayingLayout.centered(363f, 860f)
        assertEquals(320f, g.coverSide, 0f) // visible layout uses up to 300 dp
        assertEquals(NowPlayingLayout.CENTERED_GAP, g.gap, 0f)
    }

    @Test
    fun geometryBlendsSmoothly() {
        val a = CoverLyricsGeometry(coverTop = 68f, coverSide = 300f, gap = 14f, lyricsInset = 336f)
        val b = NowPlayingLayout.centered(363f, 860f)
        assertEquals(a, a.lerp(b, 0f))
        assertEquals(b, a.lerp(b, 1f))
        val mid = a.lerp(b, 0.5f)
        assertEquals((a.coverTop + b.coverTop) / 2f, mid.coverTop, 0.001f)
        assertEquals((a.lyricsInset + b.lyricsInset) / 2f, mid.lyricsInset, 0.001f)
        assertEquals(b, a.lerp(b, 3f)) // clamped
    }

    @Test
    fun fourChoicesEachWithAndWithoutLyrics() {
        assertEquals(4, DisplayKind.entries.size)
        // Every display mode belongs to exactly one choice, and comes back from it.
        NowPlayingMode.entries.forEach { mode ->
            assertEquals(mode, mode.kind.mode(mode.showsLyrics))
        }
        assertEquals(NowPlayingMode.COVER_LYRICS, DisplayKind.PLAIN.mode(true))
        assertEquals(NowPlayingMode.PLAIN_COVER, DisplayKind.PLAIN.mode(false))
        assertEquals(NowPlayingMode.DYNAMIC_LYRICS, DisplayKind.DYNAMIC.mode(true))
        assertEquals(NowPlayingMode.ROUND_COVER, DisplayKind.ROUND.mode(false))
        // Lyrics Only has lyrics either way.
        assertEquals(NowPlayingMode.LYRICS_ONLY, DisplayKind.LYRICS.mode(false))
        assertFalse(DisplayKind.LYRICS.canAddLyrics)
        assertTrue(DisplayKind.entries.filter { it.canAddLyrics }.all { it.mode(true).showsLyrics && !it.mode(false).showsLyrics })
    }

    @Test
    fun oneBackgroundPerChoiceKeepsWhatWasChosen() {
        val dark = NowPlayingBackground(type = BackgroundType.DARK)
        val solid = NowPlayingBackground(type = BackgroundType.SOLID)
        // Only the mode without lyrics had one: it is kept.
        assertEquals(dark, DisplayKind.background(DisplayKind.PLAIN, mapOf(NowPlayingMode.PLAIN_COVER to dark)))
        // Both had one: the lyrics one wins.
        assertEquals(solid, DisplayKind.background(DisplayKind.PLAIN, mapOf(NowPlayingMode.PLAIN_COVER to dark, NowPlayingMode.COVER_LYRICS to solid)))
        assertEquals(NowPlayingBackground.DEFAULT, DisplayKind.background(DisplayKind.ROUND, mapOf(NowPlayingMode.PLAIN_COVER to dark)))
        assertEquals(NowPlayingBackground.DEFAULT, DisplayKind.background(DisplayKind.DYNAMIC, null))
    }
}
