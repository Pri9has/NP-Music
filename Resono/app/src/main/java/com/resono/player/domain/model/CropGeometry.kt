package com.resono.player.domain.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A point in the crop editor's coordinate space. */
data class Pt(val x: Double, val y: Double)

/** An axis-aligned rectangle (the crop box). */
data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val centerX: Double get() = (left + right) / 2
    val centerY: Double get() = (top + bottom) / 2
    val corners: List<Pt> get() = listOf(Pt(left, top), Pt(right, top), Pt(right, bottom), Pt(left, bottom))

    fun offset(dx: Double, dy: Double) = Box(left + dx, top + dy, right + dx, bottom + dy)

    /** Scaled by [f] around ([cx], [cy]). */
    fun scaledAbout(f: Double, cx: Double = centerX, cy: Double = centerY) =
        Box(cx + (left - cx) * f, cy + (top - cy) * f, cx + (right - cx) * f, cy + (bottom - cy) * f)

    companion object {
        fun centered(cx: Double, cy: Double, w: Double, h: Double) = Box(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }
}

/**
 * A 3×3 projective transform (row-major), enough for rotation, flips and perspective
 * ("keystone") correction. [toFloatArray] gives the values android.graphics.Matrix
 * expects, so the screen and the saved image use exactly the same maths.
 */
class Homography(private val m: DoubleArray) {
    init {
        require(m.size == 9)
    }

    fun map(x: Double, y: Double): Pt {
        val w = m[6] * x + m[7] * y + m[8]
        return Pt((m[0] * x + m[1] * y + m[2]) / w, (m[3] * x + m[4] * y + m[5]) / w)
    }

    fun map(p: Pt): Pt = map(p.x, p.y)

    /** This transform applied after [first]. */
    fun after(first: Homography): Homography {
        val a = m
        val b = first.m
        val r = DoubleArray(9)
        for (i in 0..2) for (j in 0..2) {
            r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]
        }
        return Homography(r)
    }

    fun inverse(): Homography {
        val a = m
        val c00 = a[4] * a[8] - a[5] * a[7]
        val c01 = a[5] * a[6] - a[3] * a[8]
        val c02 = a[3] * a[7] - a[4] * a[6]
        val det = a[0] * c00 + a[1] * c01 + a[2] * c02
        require(abs(det) > 1e-12) { "Transform is not invertible" }
        val inv = doubleArrayOf(
            c00, a[2] * a[7] - a[1] * a[8], a[1] * a[5] - a[2] * a[4],
            c01, a[0] * a[8] - a[2] * a[6], a[2] * a[3] - a[0] * a[5],
            c02, a[1] * a[6] - a[0] * a[7], a[0] * a[4] - a[1] * a[3],
        )
        return Homography(DoubleArray(9) { inv[it] / det })
    }

    fun toFloatArray(): FloatArray = FloatArray(9) { m[it].toFloat() }

    companion object {
        val IDENTITY = Homography(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))
        fun translate(dx: Double, dy: Double) = Homography(doubleArrayOf(1.0, 0.0, dx, 0.0, 1.0, dy, 0.0, 0.0, 1.0))
        fun scale(sx: Double, sy: Double = sx) = Homography(doubleArrayOf(sx, 0.0, 0.0, 0.0, sy, 0.0, 0.0, 0.0, 1.0))
        fun rotate(degrees: Double): Homography {
            val r = Math.toRadians(degrees)
            val c = cos(r)
            val s = sin(r)
            return Homography(doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0))
        }

        /** The projective transform taking the four [src] points to the four [dst] points. */
        fun fromQuads(src: List<Pt>, dst: List<Pt>): Homography {
            require(src.size == 4 && dst.size == 4)
            val a = Array(8) { DoubleArray(9) }
            for (i in 0..3) {
                val (x, y) = src[i]
                val (u, v) = dst[i]
                a[i * 2] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[i * 2 + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            // Gaussian elimination with partial pivoting on the 8×8 system.
            for (col in 0..7) {
                var pivot = col
                for (row in col + 1..7) if (abs(a[row][col]) > abs(a[pivot][col])) pivot = row
                val t = a[col]; a[col] = a[pivot]; a[pivot] = t
                val p = a[col][col]
                require(abs(p) > 1e-12) { "Degenerate quad" }
                for (k in col..8) a[col][k] /= p
                for (row in 0..7) if (row != col) {
                    val f = a[row][col]
                    if (f != 0.0) for (k in col..8) a[row][k] -= f * a[col][k]
                }
            }
            return Homography(DoubleArray(9) { if (it < 8) a[it][8] else 1.0 })
        }
    }
}

/** Crop shapes offered by the editor. [ratio] is width ÷ height; null means free. */
enum class AspectPreset(val label: String, val ratio: Double?) {
    FREE("Free", null),
    ORIGINAL("Original", null),
    SQUARE("Square", 1.0),
    R4_5("4:5", 4.0 / 5.0),
    R3_4("3:4", 3.0 / 4.0),
    R3_2("3:2", 3.0 / 2.0),
    R16_9("16:9", 16.0 / 9.0),
    R9_16("9:16", 9.0 / 16.0),
}

/** Which handle a drag holds: a corner, an edge, or the whole box. */
enum class CropHandle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE }

/**
 * Everything the crop editor changes, independent of image resolution, so it can be
 * saved and reopened on the same picture. Coordinates are in "unit space": the image
 * centred on (0, 0) and scaled so its longer side is 1, then flipped, perspective-
 * corrected and rotated. [crop] is the crop box in that space.
 */
data class CropEdit(
    /** Clockwise quarter turns, 0–3. */
    val quarterTurns: Int = 0,
    /** Fine rotation in degrees, −45 to 45. */
    val straighten: Double = 0.0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    /** Keystone correction, −1 to 1 (top/bottom edge narrower; left/right edge shorter). */
    val perspectiveV: Double = 0.0,
    val perspectiveH: Double = 0.0,
    val crop: Box,
    val aspect: AspectPreset = AspectPreset.FREE,
) {
    fun encode(): String = listOf(
        "c1", quarterTurns, straighten, if (flipH) 1 else 0, if (flipV) 1 else 0, perspectiveV, perspectiveH,
        crop.left, crop.top, crop.right, crop.bottom, aspect.name,
    ).joinToString(";")

    companion object {
        fun decode(text: String?): CropEdit? {
            val p = text?.trim()?.split(';') ?: return null
            if (p.size != 12 || p[0] != "c1") return null
            return try {
                CropEdit(
                    quarterTurns = p[1].toInt().mod(4),
                    straighten = p[2].toDouble().coerceIn(-CropGeometry.MAX_STRAIGHTEN, CropGeometry.MAX_STRAIGHTEN),
                    flipH = p[3] == "1",
                    flipV = p[4] == "1",
                    perspectiveV = p[5].toDouble().coerceIn(-1.0, 1.0),
                    perspectiveH = p[6].toDouble().coerceIn(-1.0, 1.0),
                    crop = Box(p[7].toDouble(), p[8].toDouble(), p[9].toDouble(), p[10].toDouble()),
                    aspect = AspectPreset.entries.firstOrNull { it.name == p[11] } ?: AspectPreset.FREE,
                )
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}

/**
 * The crop editor's geometry (pure Kotlin, unit-tested): building the image transform,
 * keeping the crop box inside the transformed picture, dragging handles with or
 * without a fixed aspect ratio, and the size of the saved image.
 */
object CropGeometry {
    const val MAX_STRAIGHTEN = 45.0
    /** How far full perspective (±1) pulls an edge in, as a fraction of the image. */
    const val PERSPECTIVE_STRENGTH = 0.3
    /** Smallest crop box, as a fraction of the image's longer side. */
    const val MIN_SIZE = 0.06
    private const val EPS = 1e-7

    /** Half-width and half-height of an image of [w]×[h] pixels in unit space. */
    fun halfSize(w: Int, h: Int): Pair<Double, Double> {
        val s = max(w, h).toDouble().coerceAtLeast(1.0)
        return (w / s / 2) to (h / s / 2)
    }

    /** Source pixels → unit space, for drawing and for saving. */
    fun transform(w: Int, h: Int, edit: CropEdit): Homography {
        val s = max(w, h).toDouble().coerceAtLeast(1.0)
        val (a, b) = halfSize(w, h)
        val toUnit = Homography.scale(1 / s).after(Homography.translate(-w / 2.0, -h / 2.0))
        val flip = Homography.scale(if (edit.flipH) -1.0 else 1.0, if (edit.flipV) -1.0 else 1.0)
        val rect = listOf(Pt(-a, -b), Pt(a, -b), Pt(a, b), Pt(-a, b))
        val perspective = if (edit.perspectiveV == 0.0 && edit.perspectiveH == 0.0) {
            Homography.IDENTITY
        } else {
            Homography.fromQuads(rect, keystone(a, b, edit.perspectiveV, edit.perspectiveH))
        }
        val rotation = Homography.rotate(edit.quarterTurns * 90.0 + edit.straighten)
        return rotation.after(perspective).after(flip).after(toUnit)
    }

    /** The picture's outline in unit space (a convex quadrilateral, clockwise). */
    fun quad(w: Int, h: Int, edit: CropEdit): List<Pt> {
        val t = transform(w, h, edit)
        return listOf(t.map(0.0, 0.0), t.map(w.toDouble(), 0.0), t.map(w.toDouble(), h.toDouble()), t.map(0.0, h.toDouble()))
    }

    private fun keystone(a: Double, b: Double, v: Double, h: Double): List<Pt> {
        val kTop = max(0.0, v) * PERSPECTIVE_STRENGTH * a
        val kBottom = max(0.0, -v) * PERSPECTIVE_STRENGTH * a
        val kRight = max(0.0, h) * PERSPECTIVE_STRENGTH * b
        val kLeft = max(0.0, -h) * PERSPECTIVE_STRENGTH * b
        return listOf(
            Pt(-a + kTop, -b + kLeft),
            Pt(a - kTop, -b + kRight),
            Pt(a - kBottom, b - kRight),
            Pt(-a + kBottom, b - kLeft),
        )
    }

    fun bounds(quad: List<Pt>): Box = Box(quad.minOf { it.x }, quad.minOf { it.y }, quad.maxOf { it.x }, quad.maxOf { it.y })

    fun centroid(quad: List<Pt>): Pt = Pt(quad.sumOf { it.x } / quad.size, quad.sumOf { it.y } / quad.size)

    /** Whether [p] lies inside the convex [quad] (either winding). */
    fun contains(quad: List<Pt>, p: Pt): Boolean {
        var sign = 0
        for (i in quad.indices) {
            val a = quad[i]
            val b = quad[(i + 1) % quad.size]
            val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
            if (abs(cross) < EPS) continue
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    fun contains(quad: List<Pt>, box: Box): Boolean = box.corners.all { contains(quad, it) }

    /** Binary search for the largest t in [0, 1] with [ok] true (ok(0) is assumed true). */
    private inline fun largestFraction(ok: (Double) -> Boolean): Double {
        if (ok(1.0)) return 1.0
        var lo = 0.0
        var hi = 1.0
        repeat(24) {
            val mid = (lo + hi) / 2
            if (ok(mid)) lo = mid else hi = mid
        }
        return lo
    }

    /**
     * [box] moved and shrunk just enough to fit inside [quad]: first its centre is
     * pulled towards the picture's centre if it lies outside, then it shrinks around
     * its centre. A box that already fits comes back unchanged.
     */
    fun fitInside(box: Box, quad: List<Pt>): Box {
        if (contains(quad, box)) return box
        var b = box
        val c = centroid(quad)
        if (!contains(quad, Pt(b.centerX, b.centerY))) {
            val dx = c.x - b.centerX
            val dy = c.y - b.centerY
            // Smallest move that brings the centre inside, plus a margin.
            var lo = 0.0
            var hi = 1.0
            repeat(24) {
                val mid = (lo + hi) / 2
                if (contains(quad, Pt(b.centerX + dx * mid, b.centerY + dy * mid))) hi = mid else lo = mid
            }
            val t = min(1.0, hi + 0.02)
            b = b.offset(dx * t, dy * t)
        }
        val f = largestFraction { contains(quad, b.scaledAbout(it)) }
        return b.scaledAbout(f)
    }

    /** The largest box of [ratio] (or the picture's own shape when null) centred on the picture. */
    fun largestBox(quad: List<Pt>, ratio: Double?): Box {
        val bb = bounds(quad)
        val c = centroid(quad)
        val r = ratio ?: (bb.width / bb.height)
        val w = max(bb.width, bb.height * r)
        val start = Box.centered(c.x, c.y, w, w / r)
        val f = largestFraction { contains(quad, start.scaledAbout(it)) }
        return start.scaledAbout(f)
    }

    /** The aspect ratio a preset means for this picture (Original follows the rotated image). */
    fun ratioFor(preset: AspectPreset, w: Int, h: Int, quarterTurns: Int): Double? = when (preset) {
        AspectPreset.ORIGINAL -> if (quarterTurns % 2 == 0) w.toDouble() / h else h.toDouble() / w
        else -> preset.ratio
    }

    /** Moves the box by ([dx], [dy]) as far as the picture allows, sliding along edges. */
    fun move(box: Box, dx: Double, dy: Double, quad: List<Pt>): Box {
        val full = box.offset(dx, dy)
        if (contains(quad, full)) return full
        val fx = largestFraction { contains(quad, box.offset(dx * it, 0.0)) }
        val afterX = box.offset(dx * fx, 0.0)
        val fy = largestFraction { contains(quad, afterX.offset(0.0, dy * it)) }
        return afterX.offset(0.0, dy * fy)
    }

    /**
     * Drags [handle] of [start] by ([dx], [dy]) (the total since the drag began). With a
     * [ratio] the box keeps its shape; edges then grow it around the other axis's
     * centre. The result never gets smaller than [MIN_SIZE] or leaves [quad].
     */
    fun resize(start: Box, handle: CropHandle, dx: Double, dy: Double, ratio: Double?, quad: List<Pt>): Box {
        if (handle == CropHandle.MOVE) return move(start, dx, dy, quad)
        val candidate = { t: Double -> resizeRaw(start, handle, dx * t, dy * t, ratio) }
        val full = candidate(1.0)
        if (contains(quad, full)) return full
        val f = largestFraction { contains(quad, candidate(it)) }
        return candidate(f)
    }

    private fun resizeRaw(b: Box, handle: CropHandle, dx: Double, dy: Double, ratio: Double?): Box {
        val minSize = MIN_SIZE
        var left = b.left
        var top = b.top
        var right = b.right
        var bottom = b.bottom
        when (handle) {
            CropHandle.TOP_LEFT -> { left += dx; top += dy }
            CropHandle.TOP -> top += dy
            CropHandle.TOP_RIGHT -> { right += dx; top += dy }
            CropHandle.RIGHT -> right += dx
            CropHandle.BOTTOM_RIGHT -> { right += dx; bottom += dy }
            CropHandle.BOTTOM -> bottom += dy
            CropHandle.BOTTOM_LEFT -> { left += dx; bottom += dy }
            CropHandle.LEFT -> left += dx
            CropHandle.MOVE -> Unit
        }
        // Keep a minimum size by stopping the moving side(s).
        if (right - left < minSize) {
            if (handle in setOf(CropHandle.TOP_LEFT, CropHandle.LEFT, CropHandle.BOTTOM_LEFT)) left = right - minSize else right = left + minSize
        }
        if (bottom - top < minSize) {
            if (handle in setOf(CropHandle.TOP_LEFT, CropHandle.TOP, CropHandle.TOP_RIGHT)) top = bottom - minSize else bottom = top + minSize
        }
        if (ratio == null) return Box(left, top, right, bottom)
        var w = right - left
        var h = bottom - top
        return when (handle) {
            CropHandle.LEFT, CropHandle.RIGHT -> {
                h = w / ratio
                val cy = b.centerY
                Box(left, cy - h / 2, right, cy + h / 2)
            }
            CropHandle.TOP, CropHandle.BOTTOM -> {
                w = h * ratio
                val cx = b.centerX
                Box(cx - w / 2, top, cx + w / 2, bottom)
            }
            else -> {
                // Corners: follow whichever side changed more, anchored at the opposite corner.
                if (w / h > ratio) h = w / ratio else w = h * ratio
                if (w < minSize) { w = minSize; h = w / ratio }
                if (h < minSize) { h = minSize; w = h * ratio }
                when (handle) {
                    CropHandle.TOP_LEFT -> Box(b.right - w, b.bottom - h, b.right, b.bottom)
                    CropHandle.TOP_RIGHT -> Box(b.left, b.bottom - h, b.left + w, b.bottom)
                    CropHandle.BOTTOM_LEFT -> Box(b.right - w, b.top, b.right, b.top + h)
                    else -> Box(b.left, b.top, b.left + w, b.top + h)
                }
            }
        }
    }

    /** The crop box turned with the picture by one clockwise (or counter-clockwise) quarter turn. */
    fun rotateBox(box: Box, clockwise: Boolean): Box =
        if (clockwise) Box(-box.bottom, box.left, -box.top, box.right) else Box(box.top, -box.right, box.bottom, -box.left)

    /** The crop box mirrored with the picture. */
    fun flipBox(box: Box, horizontal: Boolean): Box =
        if (horizontal) Box(-box.right, box.top, -box.left, box.bottom) else Box(box.left, -box.bottom, box.right, -box.top)

    /** Pixel size of the saved image for [box] on a [w]×[h] source, capped at [maxPx] on the longer side. */
    fun outputSize(box: Box, w: Int, h: Int, maxPx: Int = Int.MAX_VALUE): Pair<Int, Int> {
        val s = max(w, h).toDouble()
        var ow = box.width * s
        var oh = box.height * s
        val longest = max(ow, oh)
        if (longest > maxPx) {
            ow *= maxPx / longest
            oh *= maxPx / longest
        }
        return ow.roundToInt().coerceAtLeast(1) to oh.roundToInt().coerceAtLeast(1)
    }

    /** Source pixels → output pixels for the saved image of size [outW]×[outH]. */
    fun outputTransform(w: Int, h: Int, edit: CropEdit, outW: Int, outH: Int): Homography =
        Homography.scale(outW / edit.crop.width, outH / edit.crop.height)
            .after(Homography.translate(-edit.crop.left, -edit.crop.top))
            .after(transform(w, h, edit))

    /** The handle under a touch at [p] (screen pixels) for a box shown at [box], or null if none is close. */
    fun handleAt(box: Box, p: Pt, touchRadius: Double): CropHandle? {
        fun near(x: Double, y: Double) = abs(p.x - x) <= touchRadius && abs(p.y - y) <= touchRadius
        val cornerHandles = listOf(
            CropHandle.TOP_LEFT to Pt(box.left, box.top),
            CropHandle.TOP_RIGHT to Pt(box.right, box.top),
            CropHandle.BOTTOM_RIGHT to Pt(box.right, box.bottom),
            CropHandle.BOTTOM_LEFT to Pt(box.left, box.bottom),
        )
        cornerHandles.firstOrNull { near(it.second.x, it.second.y) }?.let { return it.first }
        val withinX = p.x > box.left && p.x < box.right
        val withinY = p.y > box.top && p.y < box.bottom
        return when {
            withinX && abs(p.y - box.top) <= touchRadius -> CropHandle.TOP
            withinX && abs(p.y - box.bottom) <= touchRadius -> CropHandle.BOTTOM
            withinY && abs(p.x - box.left) <= touchRadius -> CropHandle.LEFT
            withinY && abs(p.x - box.right) <= touchRadius -> CropHandle.RIGHT
            withinX && withinY -> CropHandle.MOVE
            else -> null
        }
    }

    /** A first edit for a picture: the whole image (free), or the largest centred box of [preset]. */
    fun initialEdit(w: Int, h: Int, preset: AspectPreset): CropEdit {
        val base = CropEdit(crop = Box(0.0, 0.0, 0.0, 0.0), aspect = preset)
        val q = quad(w, h, base)
        val box = if (preset == AspectPreset.FREE) bounds(q) else largestBox(q, ratioFor(preset, w, h, 0))
        return base.copy(crop = box)
    }

    /**
     * Converts a square crop saved by versions before 1.2 (fractions of the source
     * image: left, top and size of the shorter side) to an edit.
     */
    fun fromLegacySquare(left: Float, top: Float, size: Float, w: Int, h: Int): CropEdit {
        val s = max(w, h).toDouble()
        val (a, b) = halfSize(w, h)
        val side = size * min(w, h) / s
        val l = left * w / s - a
        val t = top * h / s - b
        return CropEdit(crop = Box(l, t, l + side, t + side), aspect = AspectPreset.SQUARE)
    }
}
