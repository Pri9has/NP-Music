package com.resono.player

import com.resono.player.domain.model.AspectPreset
import com.resono.player.domain.model.Box
import com.resono.player.domain.model.CropEdit
import com.resono.player.domain.model.CropGeometry
import com.resono.player.domain.model.CropHandle
import com.resono.player.domain.model.Homography
import com.resono.player.domain.model.Pt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CropGeometryTest {
    private val eps = 1e-6

    private fun assertPt(expected: Pt, actual: Pt, tolerance: Double = 1e-6) {
        assertEquals(expected.x, actual.x, tolerance)
        assertEquals(expected.y, actual.y, tolerance)
    }

    @Test
    fun homographyFromQuadsMapsCornersAndInverts() {
        val src = listOf(Pt(0.0, 0.0), Pt(10.0, 0.0), Pt(10.0, 10.0), Pt(0.0, 10.0))
        val dst = listOf(Pt(1.0, 2.0), Pt(9.0, 1.0), Pt(11.0, 12.0), Pt(-1.0, 9.0))
        val h = Homography.fromQuads(src, dst)
        src.zip(dst).forEach { (s, d) -> assertPt(d, h.map(s)) }
        val back = h.inverse()
        dst.zip(src).forEach { (d, s) -> assertPt(s, back.map(d)) }
    }

    @Test
    fun compositionAppliesRightToLeft() {
        val t = Homography.translate(5.0, 0.0).after(Homography.rotate(90.0))
        assertPt(Pt(5.0, 1.0), t.map(1.0, 0.0))
    }

    @Test
    fun plainImageFillsUnitSpaceCentred() {
        val q = CropGeometry.quad(2000, 1000, CropEdit(crop = Box(0.0, 0.0, 0.0, 0.0)))
        assertPt(Pt(-0.5, -0.25), q[0])
        assertPt(Pt(0.5, 0.25), q[2])
        val box = CropGeometry.initialEdit(2000, 1000, AspectPreset.FREE).crop
        assertEquals(1.0, box.width, eps)
        assertEquals(0.5, box.height, eps)
    }

    @Test
    fun squarePresetIsLargestCentredSquare() {
        val box = CropGeometry.initialEdit(2000, 1000, AspectPreset.SQUARE).crop
        assertEquals(0.5, box.width, 1e-4)
        assertEquals(0.5, box.height, 1e-4)
        assertEquals(0.0, box.centerX, 1e-4)
        assertEquals(0.0, box.centerY, 1e-4)
    }

    @Test
    fun quarterTurnSwapsTheShape() {
        val edit = CropEdit(quarterTurns = 1, crop = Box(0.0, 0.0, 0.0, 0.0))
        val bb = CropGeometry.bounds(CropGeometry.quad(2000, 1000, edit))
        assertEquals(0.5, bb.width, eps)
        assertEquals(1.0, bb.height, eps)
        val rotated = CropGeometry.rotateBox(Box(-0.5, -0.25, 0.5, 0.25), clockwise = true)
        assertEquals(0.5, rotated.width, eps)
        assertEquals(1.0, rotated.height, eps)
        // Four turns come back to the start.
        var b = Box(-0.3, -0.1, 0.2, 0.25)
        repeat(4) { b = CropGeometry.rotateBox(b, clockwise = true) }
        assertEquals(Box(-0.3, -0.1, 0.2, 0.25).left, b.left, eps)
        assertEquals(Box(-0.3, -0.1, 0.2, 0.25).bottom, b.bottom, eps)
        assertEquals(b, CropGeometry.rotateBox(CropGeometry.rotateBox(b, true), false).let { r -> Box(r.left, r.top, r.right, r.bottom) })
    }

    @Test
    fun straightenShrinksTheCropToStayInsideThePicture() {
        val edit = CropGeometry.initialEdit(1000, 1000, AspectPreset.FREE)
        val turned = edit.copy(straighten = 20.0)
        val quad = CropGeometry.quad(1000, 1000, turned)
        assertFalse(CropGeometry.contains(quad, edit.crop))
        val fitted = CropGeometry.fitInside(edit.crop, quad)
        assertTrue(CropGeometry.contains(quad, fitted))
        assertTrue(fitted.width < edit.crop.width)
        assertEquals(0.0, fitted.centerX, 1e-3)
    }

    @Test
    fun perspectiveKeepsTheCropInside() {
        val edit = CropGeometry.initialEdit(1600, 1200, AspectPreset.FREE)
        for (v in listOf(-1.0, -0.4, 0.5, 1.0)) for (h in listOf(-1.0, 0.0, 0.7)) {
            val e = edit.copy(perspectiveV = v, perspectiveH = h)
            val quad = CropGeometry.quad(1600, 1200, e)
            val fitted = CropGeometry.fitInside(edit.crop, quad)
            assertTrue("v=$v h=$h", CropGeometry.contains(quad, fitted))
            assertTrue(fitted.width > 0.2)
        }
    }

    @Test
    fun movingStopsAtThePictureEdgeAndSlides() {
        val quad = CropGeometry.quad(1000, 1000, CropEdit(crop = Box(0.0, 0.0, 0.0, 0.0)))
        val box = Box(-0.2, -0.2, 0.2, 0.2)
        val moved = CropGeometry.move(box, 1.0, 0.1, quad)
        assertEquals(0.5, moved.right, 1e-5)
        assertEquals(-0.1, moved.top, 1e-5)
        assertEquals(0.4, moved.width, eps)
    }

    @Test
    fun freeResizeMovesOnlyTheDraggedSides() {
        val quad = CropGeometry.quad(1000, 1000, CropEdit(crop = Box(0.0, 0.0, 0.0, 0.0)))
        val box = Box(-0.2, -0.2, 0.2, 0.2)
        val r = CropGeometry.resize(box, CropHandle.RIGHT, 0.1, 0.3, null, quad)
        assertEquals(-0.2, r.left, eps)
        assertEquals(-0.2, r.top, eps)
        assertEquals(0.3, r.right, eps)
        assertEquals(0.2, r.bottom, eps)
        val c = CropGeometry.resize(box, CropHandle.TOP_LEFT, -0.1, 0.05, null, quad)
        assertEquals(-0.3, c.left, eps)
        assertEquals(-0.15, c.top, eps)
        assertEquals(0.2, c.right, eps)
        // Clamped to the picture.
        val big = CropGeometry.resize(box, CropHandle.BOTTOM_RIGHT, 5.0, 5.0, null, quad)
        assertEquals(0.5, big.right, 1e-5)
        assertEquals(0.5, big.bottom, 1e-5)
    }

    @Test
    fun lockedRatioResizeKeepsShape() {
        val quad = CropGeometry.quad(1000, 1000, CropEdit(crop = Box(0.0, 0.0, 0.0, 0.0)))
        val box = Box(-0.2, -0.2, 0.2, 0.2)
        listOf(CropHandle.TOP_LEFT, CropHandle.RIGHT, CropHandle.BOTTOM, CropHandle.BOTTOM_LEFT).forEach { h ->
            val r = CropGeometry.resize(box, h, 0.13, -0.07, 1.0, quad)
            assertEquals("$h", r.width, r.height, 1e-6)
            assertTrue(CropGeometry.contains(quad, r))
        }
        val wide = CropGeometry.resize(Box(-0.32, -0.18, 0.32, 0.18), CropHandle.BOTTOM_RIGHT, 0.1, 0.0, 16.0 / 9, quad)
        assertEquals(16.0 / 9, wide.width / wide.height, 1e-6)
    }

    @Test
    fun boxNeverCollapses() {
        val quad = CropGeometry.quad(1000, 1000, CropEdit(crop = Box(0.0, 0.0, 0.0, 0.0)))
        val box = Box(-0.2, -0.2, 0.2, 0.2)
        val r = CropGeometry.resize(box, CropHandle.LEFT, 2.0, 0.0, null, quad)
        assertTrue(r.width >= CropGeometry.MIN_SIZE - eps)
        val c = CropGeometry.resize(box, CropHandle.BOTTOM_RIGHT, -1.0, -1.0, 1.0, quad)
        assertTrue(c.width >= CropGeometry.MIN_SIZE - eps && abs(c.width - c.height) < 1e-6)
    }

    @Test
    fun outputMapsTheCropToTheWholeImage() {
        val edit = CropEdit(crop = Box(-0.25, -0.25, 0.25, 0.25), aspect = AspectPreset.SQUARE)
        val (ow, oh) = CropGeometry.outputSize(edit.crop, 2000, 2000)
        assertEquals(1000, ow)
        assertEquals(1000, oh)
        val t = CropGeometry.outputTransform(2000, 2000, edit, ow, oh)
        assertPt(Pt(0.0, 0.0), t.map(500.0, 500.0), 1e-6)
        assertPt(Pt(1000.0, 1000.0), t.map(1500.0, 1500.0), 1e-6)
        assertEquals(1200 to 1200, CropGeometry.outputSize(Box(-0.5, -0.5, 0.5, 0.5), 3000, 3000, 1200))
    }

    @Test
    fun flippedOutputMirrors() {
        val edit = CropEdit(flipH = true, crop = Box(-0.5, -0.5, 0.5, 0.5))
        val t = CropGeometry.outputTransform(100, 100, edit, 100, 100)
        assertPt(Pt(100.0, 0.0), t.map(0.0, 0.0), 1e-6)
    }

    @Test
    fun handleHitTesting() {
        val box = Box(100.0, 100.0, 300.0, 300.0)
        assertEquals(CropHandle.TOP_LEFT, CropGeometry.handleAt(box, Pt(110.0, 95.0), 24.0))
        assertEquals(CropHandle.RIGHT, CropGeometry.handleAt(box, Pt(305.0, 200.0), 24.0))
        assertEquals(CropHandle.TOP, CropGeometry.handleAt(box, Pt(200.0, 90.0), 24.0))
        assertEquals(CropHandle.MOVE, CropGeometry.handleAt(box, Pt(200.0, 200.0), 24.0))
        assertNull(CropGeometry.handleAt(box, Pt(20.0, 20.0), 24.0))
    }

    @Test
    fun editRoundTripsAndRejectsJunk() {
        val e = CropEdit(3, -12.5, true, false, 0.3, -0.6, Box(-0.1, -0.2, 0.3, 0.4), AspectPreset.R16_9)
        assertEquals(e, CropEdit.decode(e.encode()))
        assertNull(CropEdit.decode(null))
        assertNull(CropEdit.decode("c1;x"))
        assertNull(CropEdit.decode("c1;a;b;c;d;e;f;g;h;i;j;FREE"))
    }

    @Test
    fun legacySquareCropConverts() {
        // A 2000×1000 image, square crop of the full height starting at x = 25 %.
        val e = CropGeometry.fromLegacySquare(0.25f, 0f, 1f, 2000, 1000)
        assertEquals(0.5, e.crop.width, 1e-6)
        assertEquals(0.5, e.crop.height, 1e-6)
        assertEquals(0.0, e.crop.centerX, 1e-6)
        assertEquals(0.0, e.crop.centerY, 1e-6)
        assertNotNull(CropEdit.decode(e.encode()))
    }

    @Test
    fun originalPresetFollowsRotation() {
        assertEquals(2.0, CropGeometry.ratioFor(AspectPreset.ORIGINAL, 2000, 1000, 0)!!, eps)
        assertEquals(0.5, CropGeometry.ratioFor(AspectPreset.ORIGINAL, 2000, 1000, 1)!!, eps)
        assertNull(CropGeometry.ratioFor(AspectPreset.FREE, 2000, 1000, 0))
    }
}
