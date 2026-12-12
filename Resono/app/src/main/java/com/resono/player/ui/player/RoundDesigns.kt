package com.resono.player.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.resono.player.domain.model.RoundStyle
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where the round cover sits in a round design: centre and diameter, as fractions of the side. */
internal class RoundGeometry(val cx: Float, val cy: Float, val diameter: Float, /** Degrees a second the cover turns. */ val spin: Float)

internal fun roundGeometry(style: RoundStyle): RoundGeometry = when (style) {
    RoundStyle.TURNTABLE -> RoundGeometry(0.45f, 0.5f, 0.37f, spin = 200f) // 33⅓ rpm
    RoundStyle.HEADPHONES -> RoundGeometry(0.5f, 0.53f, 0.54f, spin = 0f)
    RoundStyle.WAVE -> RoundGeometry(0.5f, 0.5f, 0.42f, spin = 90f)
    RoundStyle.INSTRUMENTS -> RoundGeometry(0.5f, 0.5f, 0.44f, spin = 0f)
}

/**
 * Round Artwork: the cover, cut round, in the middle of an animated design. [time] drives the
 * motion (it stands still while paused); [level] and [bands] (five bands, bass to treble) make
 * parts move with the music; [progress] (0..1 through the song) moves the turntable's arm
 * inwards. Nothing reaches further than [room] beyond the design.
 */
@Composable
internal fun RoundArtwork(
    style: RoundStyle,
    side: Dp,
    isPlaying: Boolean,
    time: State<Float>,
    level: State<Float>,
    bands: State<FloatArray>?,
    progress: () -> Float,
    colors: DesignColors,
    room: DesignRoom,
    art: ArtSlot,
    modifier: Modifier = Modifier,
) {
    val g = roundGeometry(style)
    val density = LocalDensity.current
    val roomPx = with(density) { RoomPx(room.x.toPx(), room.top.toPx(), room.bottom.toPx()) }
    // The tonearm lowers onto the record when playing and lifts off when paused.
    val arm = animateFloatAsState(if (isPlaying) 1f else 0f, tween(900, easing = FastOutSlowInEasing), label = "tonearm")
    val icons = if (style == RoundStyle.INSTRUMENTS) {
        listOf(
            rememberVectorPainter(Icons.Rounded.Piano),
            rememberVectorPainter(Icons.Rounded.Mic),
            rememberVectorPainter(Icons.Rounded.Radio),
            rememberVectorPainter(Icons.Rounded.Speaker),
            rememberVectorPainter(Icons.Rounded.MusicNote),
        )
    } else {
        emptyList()
    }
    val diameter = side * g.diameter
    Box(
        modifier
            .size(side)
            .drawBehind {
                val t = time.value
                val l = level.value.coerceIn(0f, 1f)
                when (style) {
                    RoundStyle.TURNTABLE -> turntableBehind(t, colors, roomPx, g)
                    RoundStyle.HEADPHONES -> headphonesBehind(t, l, colors, g)
                    RoundStyle.WAVE -> waveBehind(t, l, colors, roomPx, g)
                    RoundStyle.INSTRUMENTS -> instrumentsBehind(t, colors, g)
                }
            }
            .drawWithContent {
                drawContent()
                val t = time.value
                val l = level.value.coerceIn(0f, 1f)
                when (style) {
                    RoundStyle.TURNTABLE -> turntableOver(t, arm.value, progress().coerceIn(0f, 1f), colors, g)
                    RoundStyle.HEADPHONES -> headphonesOver(t, l, colors, g)
                    RoundStyle.WAVE -> spindle(Offset(size.width * g.cx, size.height * g.cy), size.minDimension * 0.012f)
                    RoundStyle.INSTRUMENTS -> instrumentsOver(t, l, bands?.value, colors, icons)
                }
            },
    ) {
        art(
            Modifier
                .offset(side * g.cx - diameter / 2, side * g.cy - diameter / 2)
                .size(diameter)
                .graphicsLayer { rotationZ = (g.spin * time.value) % 360f },
            CircleShape,
        )
    }
}

private fun polar(center: Offset, radius: Float, radians: Float) = Offset(center.x + radius * cos(radians), center.y + radius * sin(radians))

private fun DrawScope.spindle(center: Offset, radius: Float) {
    drawCircle(Color(0xFFDADADF), radius, center)
    drawCircle(Color(0xFF77777D), radius, center, style = Stroke(1f))
}

/** Black vinyl from [inner] to [outer] radius: grooves and a light that stays put while it spins. */
private fun DrawScope.vinyl(center: Offset, inner: Float, outer: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0xFF1B1B1E), Color(0xFF060607)), center, outer), outer, center)
    var r = inner + outer * 0.03f
    var i = 0
    while (r < outer - outer * 0.02f) {
        drawCircle(Color.White.copy(alpha = if (i % 3 == 0) 0.075f else 0.035f), r, center, style = Stroke(1f))
        r += outer * 0.021f
        i++
    }
    drawCircle(
        Brush.sweepGradient(
            0f to Color.Transparent,
            0.07f to Color.White.copy(alpha = 0.11f),
            0.15f to Color.Transparent,
            0.5f to Color.Transparent,
            0.57f to Color.White.copy(alpha = 0.08f),
            0.65f to Color.Transparent,
            1f to Color.Transparent,
            center = center,
        ),
        outer,
        center,
    )
}

// region Turntable

private val SILVER = listOf(Color(0xFFE3E3E8), Color(0xFF9C9CA3), Color(0xFFD0D0D6))

/** The deck: plate, platter and record. The cover is the record's label. */
private fun DrawScope.turntableBehind(t: Float, c: DesignColors, room: RoomPx, g: RoundGeometry) {
    val u = size.minDimension
    val plate = Rect(Offset.Zero, size)
    val drop = min(u * 0.02f, room.bottom)
    if (drop > 1f) {
        for (i in 1..3) {
            val d = drop * i / 3f
            roundRect(plate.translate(0f, d).inflate(d * 0.3f), u * 0.05f + d, Color.Black.copy(alpha = 0.10f))
        }
    }
    roundRect(plate, u * 0.05f, Brush.linearGradient(listOf(Color(0xFF38383E), Color(0xFF1C1C20), Color(0xFF121215)), Offset.Zero, Offset(size.width, size.height)))
    roundRect(plate.deflate(u * 0.006f), u * 0.046f, Color.White.copy(alpha = 0.07f), stroke = u * 0.004f)
    // Vents along the bottom right.
    for (i in 0 until 6) {
        val y = u * 0.905f + i * u * 0.011f
        drawLine(Color.Black.copy(alpha = 0.55f), Offset(u * 0.62f, y), Offset(u * 0.94f, y), strokeWidth = u * 0.004f)
    }
    val center = Offset(u * g.cx, u * g.cy)
    val record = u * 0.40f
    val label = u * g.diameter / 2f
    drawCircle(Color(0xFF09090B), u * 0.425f, center)
    drawCircle(Brush.sweepGradient(listOf(Color(0xFF5E5E64), Color(0xFF2A2A2E), Color(0xFF6E6E74), Color(0xFF2A2A2E), Color(0xFF5E5E64)), center), u * 0.425f, center, style = Stroke(u * 0.008f))
    vinyl(center, label, record)
    // A faint mark on the record that turns with it, so the spin shows in the grooves too.
    rotate((t * 200f) % 360f, center) {
        val r = record * 0.88f
        drawArc(Color.White.copy(alpha = 0.10f), -18f, 36f, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(u * 0.012f, cap = StrokeCap.Round))
    }
    drawCircle(c.first, label + u * 0.009f, center)
}

/** Spindle, controls and the tonearm (resting off the record while paused). */
private fun DrawScope.turntableOver(t: Float, arm: Float, progress: Float, c: DesignColors, g: RoundGeometry) {
    val u = size.minDimension
    spindle(Offset(u * g.cx, u * g.cy), u * 0.012f)
    // Power light and the two speed buttons.
    val led = Offset(u * 0.075f, u * 0.93f)
    drawCircle(c.accent.copy(alpha = 0.3f * arm), u * 0.03f, led)
    drawCircle(lerp(Color(0xFF3A3A3F), c.accent.vivid(), arm), u * 0.011f, led)
    for (k in 0..1) {
        val topLeft = Offset(u * (0.14f + k * 0.085f), u * 0.915f)
        drawRoundRect(Color(0xFF2E2E33), topLeft, Size(u * 0.065f, u * 0.03f), CornerRadius(u * 0.008f))
        drawLine(Color.White.copy(alpha = 0.18f), topLeft + Offset(u * 0.008f, u * 0.004f), topLeft + Offset(u * 0.057f, u * 0.004f), strokeWidth = 1f)
    }
    // Rests at 86°, plays from 97° (outer grooves) to 112° (near the label) over the song.
    val degrees = 86f + (11f + 15f * progress) * arm + 0.4f * sin(t * TAU / 3f) * arm
    val rad = Math.toRadians(degrees.toDouble()).toFloat()
    val dir = Offset(cos(rad), sin(rad))
    val pivot = Offset(u * 0.86f, u * 0.17f)
    val length = u * 0.50f
    val head = pivot + dir * length
    // Shadow of the arm on the record.
    val shade = Offset(u * 0.012f, u * 0.016f)
    drawLine(Color.Black.copy(alpha = 0.35f), pivot + shade, head + shade, strokeWidth = u * 0.018f, cap = StrokeCap.Round)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFC4C4CA), Color(0xFF55555C)), pivot, u * 0.065f), u * 0.065f, pivot)
    drawCircle(Color(0xFF2A2A2E), u * 0.04f, pivot)
    // Counterweight behind the pivot.
    val back = pivot - dir * (u * 0.10f)
    drawLine(Color(0xFF9A9AA0), pivot, back, strokeWidth = u * 0.016f, cap = StrokeCap.Round)
    rotate(degrees, back) {
        drawRoundRect(
            Brush.verticalGradient(SILVER, back.y - u * 0.03f, back.y + u * 0.03f),
            Offset(back.x - u * 0.035f, back.y - u * 0.03f),
            Size(u * 0.07f, u * 0.06f),
            CornerRadius(u * 0.01f),
        )
    }
    // The arm, with a highlight along it.
    drawLine(Brush.linearGradient(SILVER, pivot, head), pivot, head, strokeWidth = u * 0.016f, cap = StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.45f), pivot + Offset(-dir.y, dir.x) * (u * 0.003f), head + Offset(-dir.y, dir.x) * (u * 0.003f), strokeWidth = u * 0.003f)
    drawCircle(Color(0xFFCFCFD5), u * 0.022f, pivot)
    // The headshell with its cartridge.
    rotate(degrees + 18f, head) {
        drawRoundRect(Color(0xFF2B2B30), Offset(head.x - u * 0.02f, head.y - u * 0.028f), Size(u * 0.075f, u * 0.056f), CornerRadius(u * 0.008f))
        drawRoundRect(c.accent.vivid(), Offset(head.x + u * 0.012f, head.y - u * 0.018f), Size(u * 0.032f, u * 0.036f), CornerRadius(u * 0.004f))
        drawLine(Color(0xFFBDBDC3), Offset(head.x + u * 0.05f, head.y - u * 0.02f), Offset(head.x + u * 0.075f, head.y - u * 0.045f), strokeWidth = u * 0.006f, cap = StrokeCap.Round)
    }
}

// endregion

// region Headphones

/** A striped sunset disc behind the cover, its stripes drifting and thickening with the beat. */
private fun DrawScope.headphonesBehind(t: Float, level: Float, c: DesignColors, g: RoundGeometry) {
    val u = size.minDimension
    val center = Offset(u * g.cx, u * g.cy)
    val disc = u * 0.37f
    val glow = disc * 1.25f
    drawCircle(Brush.radialGradient(listOf(c.vividFirst.copy(alpha = 0.32f), Color.Transparent), center, glow), glow, center)
    clipPath(Path().apply { addOval(Rect(center, disc)) }) {
        val count = 16
        val pitch = disc * 2f / count
        val shift = (t * u * 0.025f) % pitch
        for (i in -1..count) {
            val y = center.y - disc + i * pitch + shift
            val f = ((y - (center.y - disc)) / (disc * 2f)).coerceIn(0f, 1f)
            val color = if (f < 0.5f) lerp(c.vividFirst, c.vividSecond, f * 2f) else lerp(c.vividSecond, c.vividThird, (f - 0.5f) * 2f)
            val thick = pitch * (0.42f + 0.2f * level)
            drawRect(color, Offset(center.x - disc, y - thick / 2f), Size(disc * 2f, thick))
        }
    }
    drawCircle(c.ink.copy(alpha = 0.9f), u * g.diameter / 2f + u * 0.012f, center)
}

/** Headphones over the cover: the cups pulse and spread a little with the beat; the cable sways. */
private fun DrawScope.headphonesOver(t: Float, level: Float, c: DesignColors, g: RoundGeometry) {
    val u = size.minDimension
    val center = Offset(u * g.cx, u * g.cy)
    val body = c.ink
    val cushion = lerp(c.ink, Color.Black, 0.6f)
    val bandRadius = u * 0.405f
    val band = Rect(center, bandRadius)
    drawArc(body, 200f, 140f, false, band.topLeft, band.size, style = Stroke(u * 0.045f, cap = StrokeCap.Round))
    val pad = Rect(center, bandRadius - u * 0.026f)
    drawArc(cushion.copy(alpha = 0.7f), 206f, 128f, false, pad.topLeft, pad.size, style = Stroke(u * 0.012f, cap = StrokeCap.Round))
    val shine = Rect(center, bandRadius + u * 0.011f)
    drawArc(Color.White.copy(alpha = 0.28f), 220f, 100f, false, shine.topLeft, shine.size, style = Stroke(u * 0.005f, cap = StrokeCap.Round))
    val spread = u * 0.01f * level
    val pulse = 1f + 0.07f * level
    for (sideSign in intArrayOf(-1, 1)) {
        val endAngle = Math.toRadians(if (sideSign < 0) 200.0 else 340.0).toFloat()
        val end = polar(center, bandRadius, endAngle)
        val cup = Offset(center.x + sideSign * (u * 0.40f + spread), center.y + u * 0.06f)
        drawLine(lerp(body, Color.Gray, 0.35f), end, Offset(cup.x, cup.y - u * 0.115f), strokeWidth = u * 0.022f, cap = StrokeCap.Round)
        rotate(-sideSign * 6f, cup) {
            scale(pulse, cup) {
                roundRect(Rect(cup - Offset(u * 0.06f, u * 0.125f), Size(u * 0.12f, u * 0.25f)), u * 0.055f, body)
                val inner = Offset(cup.x - sideSign * u * 0.06f, cup.y)
                roundRect(Rect(inner - Offset(u * 0.022f, u * 0.105f), Size(u * 0.044f, u * 0.21f)), u * 0.022f, cushion)
                drawCircle(c.accent.vivid(), u * 0.026f, cup + Offset(sideSign * u * 0.015f, 0f), style = Stroke(u * 0.008f))
                drawLine(Color.White.copy(alpha = 0.3f), cup + Offset(sideSign * u * 0.045f, -u * 0.08f), cup + Offset(sideSign * u * 0.045f, u * 0.08f), strokeWidth = u * 0.004f, cap = StrokeCap.Round)
            }
        }
    }
    val start = Offset(center.x - u * 0.40f, center.y + u * 0.185f)
    val sway = sin(t * TAU / 4f) * u * 0.02f
    val bottom = min(size.height * 0.985f, start.y + u * 0.27f)
    val cable = Path().apply {
        moveTo(start.x, start.y)
        cubicTo(start.x - u * 0.03f + sway, start.y + u * 0.08f, start.x + u * 0.07f, start.y + u * 0.12f, start.x + u * 0.05f + sway, bottom)
    }
    drawPath(cable, body.copy(alpha = 0.85f), style = Stroke(u * 0.008f, cap = StrokeCap.Round))
}

// endregion

// region Sound wave

/**
 * A sound wave running in from the left, its swings growing taller and closer together as it
 * reaches the record (which spins), and fading out to the right. It grows with the music.
 */
private fun DrawScope.waveBehind(t: Float, level: Float, c: DesignColors, room: RoomPx, g: RoundGeometry) {
    val u = size.minDimension
    val center = Offset(u * g.cx, u * g.cy)
    val disc = u * 0.33f
    val label = u * g.diameter / 2f
    val color = c.vividFirst
    val left = -room.x
    val right = size.width + room.x
    val base = u * (0.03f + 0.07f * level)
    val wave = Path()
    var phase = -t * TAU * 1.1f
    var x = left
    val step = max(1.5f, u * 0.004f)
    var first = true
    while (x <= right) {
        val near = if (x <= center.x) exp(-((center.x - x) / (u * 0.45f)).let { it * it }) else exp(-((x - center.x) / (u * 0.6f)).let { it * it }) * 0.4f
        val amplitude = min(base * (0.15f + 3.2f * near), disc * 0.95f)
        val y = center.y + amplitude * sin(phase)
        if (first) wave.moveTo(x, y) else wave.lineTo(x, y)
        first = false
        val cycles = 2.2f + 9f * near
        phase += TAU * cycles * step / u
        x += step
    }
    val fade = Brush.horizontalGradient(0f to Color.Transparent, 0.1f to color, 0.9f to color, 1f to Color.Transparent, startX = left, endX = right)
    drawPath(wave, fade, alpha = 0.18f, style = Stroke(u * 0.03f, cap = StrokeCap.Round))
    drawPath(wave, fade, style = Stroke(u * 0.011f, cap = StrokeCap.Round))
    drawCircle(Color.Black.copy(alpha = 0.45f), disc + u * 0.01f, center + Offset(0f, u * 0.012f))
    vinyl(center, label, disc)
    drawCircle(color.copy(alpha = 0.6f), disc, center, style = Stroke(u * 0.006f))
    drawCircle(color.copy(alpha = 0.55f * level), disc + u * (0.02f + 0.05f * level), center, style = Stroke(u * 0.006f))
    drawCircle(color, label + u * 0.008f, center)
}

// endregion

// region Instruments

/** A spotlight, a dotted orbit and a bold ring around the cover. */
private fun DrawScope.instrumentsBehind(t: Float, c: DesignColors, g: RoundGeometry) {
    val u = size.minDimension
    val center = Offset(u * g.cx, u * g.cy)
    drawCircle(Brush.radialGradient(listOf(c.vividFirst.copy(alpha = 0.26f), Color.Transparent), center, u * 0.5f), u * 0.5f, center)
    val orbit = u * 0.375f
    for (k in 0 until 48) {
        drawCircle(c.ink.copy(alpha = 0.18f), u * 0.0035f, polar(center, orbit, k * TAU / 48f + t * 0.05f))
    }
    val cover = u * g.diameter / 2f
    drawCircle(c.ink.copy(alpha = 0.92f), cover + u * 0.035f, center)
    drawCircle(Color.Black.copy(alpha = 0.85f), cover + u * 0.018f, center)
    drawCircle(c.ink.copy(alpha = 0.85f), cover + u * 0.009f, center, style = Stroke(u * 0.004f))
}

/** Eight instruments circling the cover, each bouncing with one band of the music. */
private fun DrawScope.instrumentsOver(t: Float, level: Float, bands: FloatArray?, c: DesignColors, icons: List<Painter>) {
    val u = size.minDimension
    val center = Offset(u * 0.5f, u * 0.5f)
    val orbit = u * 0.375f
    val puddles = listOf(c.vividFirst, c.vividSecond, c.vividThird, c.accent.vivid())
    val ink = c.ink
    val detail = lerp(c.ink, Color.Black, 0.75f)
    for (i in 0 until 8) {
        val a = i * TAU / 8f + t * TAU * 0.02f - TAU / 4f
        val p = polar(center, orbit, a)
        val band = bands?.takeIf { it.isNotEmpty() }?.let { it[i % it.size] } ?: level
        val s = u * 0.15f * (1f + 0.18f * band.coerceIn(0f, 1f))
        drawCircle(puddles[i % puddles.size].copy(alpha = 0.22f), s * 0.62f, p)
        rotate(10f * sin(t * 1.4f + i), p) {
            when (i) {
                0 -> guitar(p, s, ink, detail)
                2 -> trumpet(p, s, ink)
                4 -> drum(p, s, ink, detail, c.accent.vivid())
                else -> {
                    val icon = icons.getOrNull(listOf(1, 3, 5, 6, 7).indexOf(i)) ?: return@rotate
                    translate(p.x - s / 2f, p.y - s / 2f) {
                        with(icon) { draw(Size(s, s), colorFilter = ColorFilter.tint(ink)) }
                    }
                }
            }
        }
    }
}

private fun DrawScope.guitar(p: Offset, s: Float, ink: Color, detail: Color) {
    rotate(-35f, p) {
        drawCircle(ink, s * 0.21f, p + Offset(0f, s * 0.2f))
        drawCircle(ink, s * 0.16f, p + Offset(0f, s * 0.0f))
        drawRect(ink, Offset(p.x - s * 0.03f, p.y - s * 0.42f), Size(s * 0.06f, s * 0.4f))
        drawRoundRect(ink, Offset(p.x - s * 0.05f, p.y - s * 0.5f), Size(s * 0.1f, s * 0.1f), CornerRadius(s * 0.02f))
        drawCircle(detail, s * 0.055f, p + Offset(0f, s * 0.08f))
        drawRect(detail, Offset(p.x - s * 0.07f, p.y + s * 0.25f), Size(s * 0.14f, s * 0.025f))
    }
}

private fun DrawScope.trumpet(p: Offset, s: Float, ink: Color) {
    val w = s * 0.035f
    drawLine(ink, p + Offset(-s * 0.45f, 0f), p + Offset(s * 0.16f, 0f), strokeWidth = w, cap = StrokeCap.Round)
    drawRoundRect(ink, p + Offset(-s * 0.22f, -s * 0.01f), Size(s * 0.34f, s * 0.15f), CornerRadius(s * 0.07f), style = Stroke(w))
    val bell = Path().apply {
        moveTo(p.x + s * 0.14f, p.y - s * 0.04f)
        lineTo(p.x + s * 0.46f, p.y - s * 0.17f)
        lineTo(p.x + s * 0.46f, p.y + s * 0.17f)
        lineTo(p.x + s * 0.14f, p.y + s * 0.04f)
        close()
    }
    drawPath(bell, ink)
    for (k in 0..2) {
        drawRect(ink, Offset(p.x - s * (0.12f - k * 0.08f), p.y - s * 0.15f), Size(s * 0.04f, s * 0.15f))
        drawCircle(ink, s * 0.028f, Offset(p.x - s * (0.10f - k * 0.08f), p.y - s * 0.17f))
    }
    drawCircle(ink, s * 0.04f, p + Offset(-s * 0.45f, 0f))
}

private fun DrawScope.drum(p: Offset, s: Float, ink: Color, detail: Color, accent: Color) {
    drawRect(ink, Offset(p.x - s * 0.3f, p.y - s * 0.02f), Size(s * 0.6f, s * 0.28f))
    drawOval(ink, Offset(p.x - s * 0.3f, p.y + s * 0.18f), Size(s * 0.6f, s * 0.16f))
    drawOval(detail, Offset(p.x - s * 0.3f, p.y - s * 0.1f), Size(s * 0.6f, s * 0.16f))
    drawOval(ink, Offset(p.x - s * 0.3f, p.y - s * 0.1f), Size(s * 0.6f, s * 0.16f), style = Stroke(s * 0.025f))
    for (k in 0..3) {
        val x = p.x - s * 0.22f + k * s * 0.147f
        drawLine(accent, Offset(x, p.y + s * 0.04f), Offset(x + s * 0.05f, p.y + s * 0.22f), strokeWidth = s * 0.02f)
    }
    drawLine(ink, p + Offset(-s * 0.34f, -s * 0.44f), p + Offset(s * 0.06f, -s * 0.06f), strokeWidth = s * 0.03f, cap = StrokeCap.Round)
    drawLine(ink, p + Offset(s * 0.34f, -s * 0.44f), p + Offset(-s * 0.06f, -s * 0.06f), strokeWidth = s * 0.03f, cap = StrokeCap.Round)
    drawCircle(ink, s * 0.035f, p + Offset(-s * 0.34f, -s * 0.44f))
    drawCircle(ink, s * 0.035f, p + Offset(s * 0.34f, -s * 0.44f))
}

// endregion
