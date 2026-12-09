package com.resono.player.data.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {

    private val frame = 1000f

    @Test
    fun centeredSquareCropOfLandscapeImage() {
        val t = CropMath.centered(2000, 1000, frame)
        assertEquals(1f, t.zoom, 0f)
        assertEquals(CropRect(500, 0, 1000), CropMath.cropRect(t, 2000, 1000, frame))
    }

    @Test
    fun centeredSquareCropOfPortraitImage() {
        val t = CropMath.centered(800, 1200, frame)
        assertEquals(CropRect(0, 200, 800), CropMath.cropRect(t, 800, 1200, frame))
    }

    @Test
    fun offsetsAreClampedSoTheImageCoversTheFrame() {
        val t = CropMath.clamp(CropTransform(1f, 300f, -5000f), 2000, 1000, frame)
        assertEquals(0f, t.offsetX, 0.001f) // can't move right of the frame edge
        assertEquals(0f, t.offsetY, 0.001f) // square-height image can't move vertically at zoom 1
        val rect = CropMath.cropRect(CropMath.clamp(CropTransform(1f, -99_999f, 0f), 2000, 1000, frame), 2000, 1000, frame)
        assertEquals(CropRect(1000, 0, 1000), rect)
    }

    @Test
    fun zoomShrinksTheCropAroundTheFocus() {
        val start = CropMath.centered(1000, 1000, frame)
        val zoomed = CropMath.transform(start, 1000, 1000, frame, focusX = 500f, focusY = 500f, panX = 0f, panY = 0f, factor = 2f)
        assertEquals(2f, zoomed.zoom, 0.0001f)
        assertEquals(CropRect(250, 250, 500), CropMath.cropRect(zoomed, 1000, 1000, frame))
    }

    @Test
    fun zoomIsLimited() {
        val start = CropMath.centered(1000, 1000, frame)
        val z = CropMath.transform(start, 1000, 1000, frame, 500f, 500f, 0f, 0f, 100f)
        assertEquals(CropMath.MAX_ZOOM, z.zoom, 0f)
        val out = CropMath.transform(z, 1000, 1000, frame, 500f, 500f, 0f, 0f, 0.0001f)
        assertEquals(1f, out.zoom, 0f)
    }

    @Test
    fun panMovesTheCrop() {
        val zoomed = CropMath.transform(CropMath.centered(1000, 1000, frame), 1000, 1000, frame, 500f, 500f, 0f, 0f, 2f)
        val panned = CropMath.transform(zoomed, 1000, 1000, frame, 500f, 500f, panX = -200f, panY = 0f, factor = 1f)
        // Dragging left by 200 frame px at 2× moves the crop right by 100 source px.
        assertEquals(CropRect(350, 250, 500), CropMath.cropRect(panned, 1000, 1000, frame))
    }

    @Test
    fun savedCropRoundTripsAcrossResolutions() {
        val t = CropMath.transform(CropMath.centered(3000, 2000, frame), 3000, 2000, frame, 300f, 600f, -40f, 25f, 1.7f)
        val rect = CropMath.cropRect(t, 3000, 2000, frame)
        val normalized = CropMath.normalize(rect, 3000, 2000)
        val again = CropMath.cropRect(CropMath.fromCrop(normalized, 3000, 2000, frame), 3000, 2000, frame)
        assertTrue(kotlin.math.abs(again.left - rect.left) <= 2)
        assertTrue(kotlin.math.abs(again.top - rect.top) <= 2)
        assertTrue(kotlin.math.abs(again.size - rect.size) <= 2)
        // The same crop on a half-size copy of the image lands on the same area.
        val half = CropMath.denormalize(normalized, 1500, 1000)
        assertTrue(kotlin.math.abs(half.left * 2 - rect.left) <= 2)
        assertTrue(kotlin.math.abs(half.size * 2 - rect.size) <= 2)
    }

    @Test
    fun cropAlwaysStaysInsideTheImage() {
        val w = 1234
        val h = 987
        var t = CropMath.centered(w, h, frame)
        val moves = listOf(
            floatArrayOf(10f, 990f, 300f, -800f, 3f),
            floatArrayOf(0f, 0f, -5000f, 5000f, 1f),
            floatArrayOf(700f, 100f, 0f, 0f, 0.4f),
            floatArrayOf(500f, 500f, 9999f, 9999f, 4f),
        )
        for (m in moves) {
            t = CropMath.transform(t, w, h, frame, m[0], m[1], m[2], m[3], m[4])
            val r = CropMath.cropRect(t, w, h, frame)
            assertTrue(r.left >= 0 && r.top >= 0 && r.left + r.size <= w && r.top + r.size <= h && r.size >= 1)
        }
    }
}
