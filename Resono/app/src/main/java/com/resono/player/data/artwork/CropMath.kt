package com.resono.player.data.artwork

import kotlin.math.min
import kotlin.math.roundToInt

/** A square crop in source-image pixels. */
data class CropRect(val left: Int, val top: Int, val size: Int)

/**
 * A square crop independent of image resolution: [left] and [top] are fractions of
 * the image width and height, [size] is a fraction of the shorter side.
 */
data class NormalizedCrop(val left: Float, val top: Float, val size: Float)

/** Where the image sits in the square crop frame: zoom (1 = just covers it) and offset in frame pixels. */
data class CropTransform(val zoom: Float, val offsetX: Float, val offsetY: Float)

/**
 * Maths for the artwork crop editor (pure Kotlin, unit-tested). The frame is a
 * square of [frame] pixels; the image is drawn at `coverScale × zoom`, with its
 * top-left corner at the offset (always ≤ 0, so the image covers the frame).
 */
object CropMath {
    const val MAX_ZOOM = 5f

    /** Scale at which the image just covers the frame. */
    fun coverScale(width: Int, height: Int, frame: Float): Float = frame / min(width, height).coerceAtLeast(1)

    /** Keeps an offset within the range where the image still covers the frame. */
    fun clampOffset(offset: Float, imageSize: Float, frame: Float): Float =
        offset.coerceIn(min(0f, frame - imageSize), 0f)

    /** Clamps zoom and both offsets for an image of [width]×[height]. */
    fun clamp(t: CropTransform, width: Int, height: Int, frame: Float): CropTransform {
        val zoom = t.zoom.coerceIn(1f, MAX_ZOOM)
        val s = coverScale(width, height, frame) * zoom
        return CropTransform(
            zoom = zoom,
            offsetX = clampOffset(t.offsetX, width * s, frame),
            offsetY = clampOffset(t.offsetY, height * s, frame),
        )
    }

    /** Centred, unzoomed placement. */
    fun centered(width: Int, height: Int, frame: Float): CropTransform {
        val s = coverScale(width, height, frame)
        return CropTransform(1f, (frame - width * s) / 2f, (frame - height * s) / 2f)
    }

    /**
     * Zooms by [factor] around [focusX],[focusY] (frame pixels) and pans by
     * [panX],[panY], keeping the point under the fingers in place.
     */
    fun transform(
        t: CropTransform,
        width: Int,
        height: Int,
        frame: Float,
        focusX: Float,
        focusY: Float,
        panX: Float,
        panY: Float,
        factor: Float,
    ): CropTransform {
        val newZoom = (t.zoom * factor).coerceIn(1f, MAX_ZOOM)
        val applied = newZoom / t.zoom
        val moved = CropTransform(
            zoom = newZoom,
            offsetX = focusX - (focusX - t.offsetX) * applied + panX,
            offsetY = focusY - (focusY - t.offsetY) * applied + panY,
        )
        return clamp(moved, width, height, frame)
    }

    /** The crop square, in source pixels, shown by [t]. */
    fun cropRect(t: CropTransform, width: Int, height: Int, frame: Float): CropRect {
        val s = coverScale(width, height, frame) * t.zoom
        val size = (frame / s).roundToInt().coerceIn(1, min(width, height))
        val left = (-t.offsetX / s).roundToInt().coerceIn(0, width - size)
        val top = (-t.offsetY / s).roundToInt().coerceIn(0, height - size)
        return CropRect(left, top, size)
    }

    fun normalize(rect: CropRect, width: Int, height: Int): NormalizedCrop = NormalizedCrop(
        left = rect.left / width.toFloat(),
        top = rect.top / height.toFloat(),
        size = rect.size / min(width, height).toFloat(),
    )

    fun denormalize(crop: NormalizedCrop, width: Int, height: Int): CropRect {
        val size = (crop.size * min(width, height)).roundToInt().coerceIn(1, min(width, height))
        return CropRect(
            left = (crop.left * width).roundToInt().coerceIn(0, width - size),
            top = (crop.top * height).roundToInt().coerceIn(0, height - size),
            size = size,
        )
    }

    /** The placement that shows a previously saved crop again. */
    fun fromCrop(crop: NormalizedCrop, width: Int, height: Int, frame: Float): CropTransform {
        val rect = denormalize(crop, width, height)
        val zoom = (min(width, height) / rect.size.toFloat()).coerceIn(1f, MAX_ZOOM)
        val s = coverScale(width, height, frame) * zoom
        return clamp(CropTransform(zoom, -rect.left * s, -rect.top * s), width, height, frame)
    }
}
