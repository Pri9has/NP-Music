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
    fun reserveSizeFollowsTheOverlap() {
        assertEquals(22_050, Crossfade.reserveFrames(1, 44_100)) // 0.5 s at least
        assertEquals(39_690, Crossfade.reserveFrames(3, 44_100)) // 0.9 s
        assertEquals(66_150, Crossfade.reserveFrames(6, 44_100)) // 1.5 s at most
        assertEquals(66_150, Crossfade.reserveFrames(12, 44_100))
        assertEquals(0, Crossfade.reserveFrames(0, 44_100))
    }

    @Test
    fun reserveGrowsEvenlyAndNeverTooFast() {
        // 1.5 s to gather over 6 s: a quarter of what comes in.
        assertEquals(1_024, Crossfade.reserveGrowth(66_150, 4_096, 264_600))
        // Little time left: at most half.
        assertEquals(2_048, Crossfade.reserveGrowth(66_150, 4_096, 4_096))
        assertEquals(100, Crossfade.reserveGrowth(100, 4_096, 264_600 / 100))
        assertEquals(0, Crossfade.reserveGrowth(0, 4_096, 10_000))
        // Grown in steps it reaches the full size by the fade.
        var reserve = 0
        var remaining = 264_600L
        while (remaining > 0) {
            val n = minOf(4_096L, remaining).toInt()
            reserve += Crossfade.reserveGrowth(66_150 - reserve, n, remaining)
            remaining -= n
        }
        assertEquals(66_150, reserve)
    }

    @Test
    fun reserveIsPlayedInStepWithTheHeldEnd() {
        val reserve = 66_150
        val planned = 6L * 44_100
        assertEquals(0, Crossfade.reserveToPlay(reserve, 0, 0, planned))
        assertEquals(16_538, Crossfade.reserveToPlay(reserve, 0, planned / 4, planned))
        assertEquals(reserve - 16_538, Crossfade.reserveToPlay(reserve, 16_538, planned, planned))
        // Played in many small steps it adds up to the whole reserve exactly once.
        var played = 0
        var held = 0L
        while (held < planned) {
            held = minOf(planned, held + 4_096)
            played += Crossfade.reserveToPlay(reserve, played, held, planned)
        }
        assertEquals(reserve, played)
        assertEquals(0, Crossfade.reserveToPlay(reserve, reserve, planned + 50_000, planned))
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
