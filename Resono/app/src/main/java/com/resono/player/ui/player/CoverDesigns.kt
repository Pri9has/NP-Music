package com.resono.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

// Shared pieces of the frame designs (FrameDesigns.kt) and the round designs (RoundDesigns.kt).
// Everything here draws with plain Compose, so the designs can also be rendered in previews.

internal const val TAU = (2 * PI).toFloat()

/** The colours a design is drawn in: the cover's own, the background's text colour and the accent. */
@Immutable
internal class DesignColors(
    /** The cover's main colour. */
    val first: Color,
    val second: Color,
    val third: Color,
    /** Stands out on the background (the player's text colour). */
    val ink: Color,
    val accent: Color,
) {
    val vividFirst: Color = first.vivid()
    val vividSecond: Color = second.vivid()
    val vividThird: Color = third.vivid()
}

/**
 * How far a design may draw beyond its box before the player area ends, so glows and
 * particles fade out inside the screen instead of being cut off in a hard line.
 */
@Immutable
internal class DesignRoom(val x: Dp, val top: Dp, val bottom: Dp) {
    companion object {
        val NONE = DesignRoom(0.dp, 0.dp, 0.dp)
    }
}

/** [DesignRoom] in pixels, for drawing. */
internal class RoomPx(val x: Float, val top: Float, val bottom: Float) {
    /** The smallest reach on any side. */
    val any: Float get() = min(x, min(top, bottom))
}

/** The artwork's place in a design: what to draw in it and where (box-relative pixels). */
internal typealias ArtSlot = @Composable (modifier: Modifier, shape: Shape) -> Unit

/** A constant 0 for designs shown without music analysis. */
internal val ZERO_STATE: State<Float> = object : State<Float> {
    override val value: Float = 0f
}

/** Seconds since first shown, always running: for the small previews in the design pickers. */
@Composable
internal fun rememberPreviewTime(): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = -1L
        while (true) {
            withFrameNanos { now ->
                if (last > 0) time.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    return time
}

/** Stand-in artwork for design previews: a soft gradient in the cover's colours. */
internal fun previewArt(colors: DesignColors): ArtSlot = { modifier, shape ->
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(colors.vividFirst, colors.second, colors.third))),
    )
}

// region Colour helpers

/** The same hue, saturated and bright enough to glow (for neon, waves and rings). */
internal fun Color.vivid(minSaturation: Float = 0.55f, minValue: Float = 0.9f): Color {
    val r = red
    val g = green
    val b = blue
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    var hue = when {
        delta < 1e-4f -> 0f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    if (hue < 0f) hue += 360f
    // A grey cover gets a cool blue instead of a dull grey glow.
    val saturation = if (delta < 0.04f) minSaturation * 0.6f else max(if (maxC == 0f) 0f else delta / maxC, minSaturation)
    val value = max(maxC, minValue)
    return hsv(if (delta < 0.04f) 210f else hue, saturation.coerceAtMost(1f), value.coerceAtMost(1f), alpha)
}

internal fun hsv(hue: Float, saturation: Float, value: Float, alpha: Float = 1f): Color {
    val c = value * saturation
    val h = (hue % 360f) / 60f
    val x = c * (1f - kotlin.math.abs(h % 2f - 1f))
    val (r, g, b) = when {
        h < 1f -> Triple(c, x, 0f)
        h < 2f -> Triple(x, c, 0f)
        h < 3f -> Triple(0f, c, x)
        h < 4f -> Triple(0f, x, c)
        h < 5f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = value - c
    return Color(r + m, g + m, b + m, alpha)
}

// endregion

// region Geometry helpers

/**
 * A point at fraction [s] (0..1, clockwise from the top-left corner's end) of the outline of
 * [rect] with corner radius [r].
 */
internal fun pointOnRoundRect(rect: Rect, r: Float, s: Float): Offset {
    val w = rect.width - 2 * r
    val h = rect.height - 2 * r
    val arc = (PI.toFloat() / 2f) * r
    val total = 2 * w + 2 * h + 4 * arc
    var d = ((s % 1f + 1f) % 1f) * total
    fun corner(cx: Float, cy: Float, start: Float, along: Float): Offset {
        val a = start + along / r
        return Offset(cx + r * kotlin.math.cos(a), cy + r * kotlin.math.sin(a))
    }
    // Top edge.
    if (d < w) return Offset(rect.left + r + d, rect.top)
    d -= w
    if (d < arc) return corner(rect.right - r, rect.top + r, -PI.toFloat() / 2f, d)
    d -= arc
    if (d < h) return Offset(rect.right, rect.top + r + d)
    d -= h
    if (d < arc) return corner(rect.right - r, rect.bottom - r, 0f, d)
    d -= arc
    if (d < w) return Offset(rect.right - r - d, rect.bottom)
    d -= w
    if (d < arc) return corner(rect.left + r, rect.bottom - r, PI.toFloat() / 2f, d)
    d -= arc
    if (d < h) return Offset(rect.left, rect.bottom - r - d)
    d -= h
    return corner(rect.left + r, rect.top + r, PI.toFloat(), d.coerceAtMost(arc))
}

/** Sweep-gradient stops for [colors] turned by [turn] (0..1 of a full circle). */
internal fun turningStops(colors: List<Color>, turn: Float): Array<Pair<Float, Color>> {
    val n = colors.size
    val shift = ((turn % 1f) + 1f) % 1f
    val stops = colors.mapIndexed { i, c -> ((i.toFloat() / n + shift) % 1f) to c }.sortedBy { it.first }.toMutableList()
    // Close the circle: the colour at 0 and at 1 is the blend between the last and first stop.
    val last = stops.last()
    val first = stops.first()
    val span = (1f - last.first) + first.first
    val f = if (span <= 0f) 0f else (1f - last.first) / span
    val edge = androidx.compose.ui.graphics.lerp(last.second, first.second, f)
    stops.add(0, 0f to edge)
    stops.add(1f to edge)
    return stops.toTypedArray()
}

internal fun DrawScope.roundRect(rect: Rect, radius: Float, brush: Brush, alpha: Float = 1f, stroke: Float = 0f) {
    drawRoundRect(
        brush,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = CornerRadius(radius),
        alpha = alpha,
        style = if (stroke > 0f) androidx.compose.ui.graphics.drawscope.Stroke(stroke) else androidx.compose.ui.graphics.drawscope.Fill,
    )
}

internal fun DrawScope.roundRect(rect: Rect, radius: Float, color: Color, stroke: Float = 0f) {
    drawRoundRect(
        color,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = CornerRadius(radius),
        style = if (stroke > 0f) androidx.compose.ui.graphics.drawscope.Stroke(stroke) else androidx.compose.ui.graphics.drawscope.Fill,
    )
}

// endregion
