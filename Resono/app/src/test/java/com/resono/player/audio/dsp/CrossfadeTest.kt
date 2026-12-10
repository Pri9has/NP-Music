package com.resono.player.audio.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CrossfadeTest {
    @Test
    fun equalPowerKeepsTheLoudnessEven() {
        val length = 48_000 * 6
        for (p in listOf(0, length / 4, length / 2, 3 * length / 4, length)) {
            val out = Crossfade.outGain(p, length)
            val inn = Crossfade.inGain(p, length)
            assertEquals(1.0, out * out + inn * inn, 1e-9)
        }
        assertEquals(1.0, Crossfade.outGain(0, length), 1e-9)
        assertEquals(0.0, Crossfade.inGain(0, length), 1e-9)
        assertEquals(0.0, Crossfade.outGain(length, length), 1e-9)
        assertEquals(1.0, Crossfade.inGain(length, length), 1e-9)
    }

    @Test
    fun findsTheFirstHeldFrame() {
        // A buffer of 1024 frames at 48 kHz starting at 10 s.
        val start = 10_000_000L
        assertEquals(1024, Crossfade.firstFrameAt(start, 1024, 48_000, start + 1_000_000))
        assertEquals(0, Crossfade.firstFrameAt(start, 1024, 48_000, start - 5))
        assertEquals(480, Crossfade.firstFrameAt(start, 1024, 48_000, start + 10_000))
    }

    @Test
    fun fadeStartsTheChosenTimeBeforeTheEnd() {
        // 30 s into a 200 s song while the renderer clock reads 1 000 s.
        val start = Crossfade.fadeStartUs(1_000_000_000L, 30_000_000L, 200_000_000L, 6)
        assertEquals(1_000_000_000L + 170_000_000L - 6_000_000L, start)
        assertEquals(22_000_000L, Crossfade.minSongUs(6))
    }

    @Test
    fun softClipNeverPassesFullScale() {
        assertEquals(0.5, Crossfade.softClip(0.5), 1e-12)
        for (v in listOf(0.95, 1.2, 1.8, 3.0, -1.7)) {
            val c = Crossfade.softClip(v)
            assertTrue(abs(c) <= 1.0)
            assertTrue(abs(c) <= abs(v))
        }
    }
}
