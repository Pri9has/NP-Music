package com.resono.player

import com.resono.player.audio.dsp.Reverb
import com.resono.player.audio.dsp.ReverbParams
import com.resono.player.audio.dsp.ReverbPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ReverbTest {

    private fun impulseResponse(r: Reverb, seconds: Double, rate: Int = 48_000): Pair<DoubleArray, DoubleArray> {
        val n = (seconds * rate).toInt()
        val left = DoubleArray(n)
        val right = DoubleArray(n)
        val frame = DoubleArray(2)
        for (i in 0 until n) {
            frame[0] = if (i == 0) 1.0 else 0.0
            frame[1] = frame[0]
            r.process(frame, 2)
            left[i] = frame[0]
            right[i] = frame[1]
        }
        return left to right
    }

    private fun rms(a: DoubleArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += a[i] * a[i]
        return sqrt(sum / (to - from))
    }

    private fun on(room: Float = 0.6f, mix: Float = 0.5f, pre: Float = 0f) = ReverbParams(true, mix = mix, roomSize = room, damping = 0.4f, preDelayMs = pre, width = 1f)

    @Test
    fun tailAppearsAfterThePreDelayAndDecays() {
        val r = Reverb()
        r.configure(48_000)
        r.setParams(on(pre = 30f))
        r.clear()
        val (left, _) = impulseResponse(r, 2.0)
        val preDelaySamples = (0.030 * 48_000).toInt()
        // Nothing but the dry impulse before the pre-delay plus the shortest comb.
        for (i in 1 until preDelaySamples) assertEquals(0.0, left[i], 1e-12)
        val early = rms(left, 2_000, 12_000)
        val late = rms(left, 60_000, 90_000)
        assertTrue(early > 1e-4)
        assertTrue("tail should decay: $early → $late", late < early * 0.5)
        left.forEach { assertTrue(it.isFinite() && abs(it) < 2.0) }
    }

    @Test
    fun biggerRoomsRingLonger() {
        assertTrue(Reverb.decaySeconds(0.9f) > Reverb.decaySeconds(0.5f))
        assertTrue(Reverb.decaySeconds(0.5f) > Reverb.decaySeconds(0.1f))
        // Sensible range: well under a second to several seconds.
        assertTrue(Reverb.decaySeconds(0f) in 0.4f..0.9f)
        assertTrue(Reverb.decaySeconds(1f) in 3f..8f)

        fun energyAfter(room: Float): Double {
            val r = Reverb()
            r.configure(48_000)
            r.setParams(on(room = room))
            r.clear()
            val (left, _) = impulseResponse(r, 1.5)
            return rms(left, 48_000, 72_000)
        }
        assertTrue(energyAfter(0.9f) > energyAfter(0.3f) * 3)
    }

    @Test
    fun stereoChannelsDifferForWidth() {
        val r = Reverb()
        r.configure(44_100)
        r.setParams(on())
        r.clear()
        val (left, right) = impulseResponse(r, 0.5, 44_100)
        var difference = 0.0
        for (i in 3_000 until 20_000) difference += abs(left[i] - right[i])
        assertTrue(difference > 0.01)
    }

    @Test
    fun offPassesAudioThroughExactly() {
        val r = Reverb()
        r.configure(48_000)
        r.setParams(ReverbParams(enabled = false))
        r.clear()
        assertFalse(r.isActive)
        val frame = doubleArrayOf(0.3, -0.2)
        r.process(frame, 2)
        assertEquals(0.3, frame[0], 1e-12)
        assertEquals(-0.2, frame[1], 1e-12)
    }

    @Test
    fun switchingOffFadesOutThenClears() {
        val r = Reverb()
        r.configure(48_000)
        r.setParams(on())
        r.clear()
        impulseResponse(r, 0.3)
        r.setParams(ReverbParams(enabled = false))
        assertTrue(r.isActive) // still fading
        val frame = DoubleArray(2)
        repeat(48_000) {
            frame[0] = 0.0
            frame[1] = 0.0
            r.process(frame, 2)
        }
        assertFalse(r.isActive)
        r.settle()
        frame[0] = 0.0
        frame[1] = 0.0
        r.process(frame, 2)
        assertEquals(0.0, frame[0], 1e-15)
    }

    @Test
    fun mixKeepsLoudnessSteady() {
        // Dry dips as wet rises; at full mix the reverb is about as loud as the original.
        assertEquals(1.0, Reverb.dryGain(0f), 1e-9)
        assertTrue(Reverb.dryGain(1f) in 0.6..0.7)
        assertEquals(0.0, Reverb.wetGain(0f), 1e-9)
    }

    @Test
    fun monoStreamsStayMono() {
        val r = Reverb()
        r.configure(48_000)
        r.setParams(on())
        r.clear()
        val frame = DoubleArray(1)
        var sum = 0.0
        repeat(20_000) { i ->
            frame[0] = if (i == 0) 1.0 else 0.0
            r.process(frame, 1)
            sum += abs(frame[0])
            assertTrue(frame[0].isFinite())
        }
        assertTrue(sum > 0.5)
    }

    @Test
    fun presetsAreWithinRange() {
        ReverbPresets.all.forEach { assertEquals(it.params, ReverbParams.clamp(it.params)) }
    }
}
