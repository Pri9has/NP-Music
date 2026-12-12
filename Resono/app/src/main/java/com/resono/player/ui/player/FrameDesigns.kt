package com.resono.player.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.resono.player.domain.model.FrameStyle
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Where the artwork sits in a frame design, as fractions of the design's side. The design is
 * [width] wide (centred) and always the full side tall; the artwork is square and never cropped.
 */
internal class FrameGeometry(val width: Float, val left: Float, val top: Float, val bottom: Float, val corner: Float) {
    val art: Float get() = 1f - top - bottom
}

internal fun frameGeometry(style: FrameStyle): FrameGeometry = when (style) {
    FrameStyle.GLASS -> FrameGeometry(1f, 0.04f, 0.04f, 0.04f, 0.075f)
    FrameStyle.NEON -> FrameGeometry(1f, 0.065f, 0.065f, 0.065f, 0.055f)
    FrameStyle.GALLERY -> FrameGeometry(1f, 0.125f, 0.125f, 0.125f, 0.004f)
    FrameStyle.INSTANT -> FrameGeometry(0.86f, 0.05f, 0.05f, 0.19f, 0.006f)
    FrameStyle.FILM -> FrameGeometry(1f, 0.14f, 0.14f, 0.14f, 0.012f)
    FrameStyle.AURORA -> FrameGeometry(1f, 0.055f, 0.055f, 0.055f, 0.07f)
}

/**
 * The plain cover in a frame design ([style]), animated by [time] (seconds; it stands still
 * when the time does) and, for Neon, by the music's [level]. Glows and particles reach at most
 * [room] beyond the design, so they fade out inside the player instead of being cut off.
 * [ambient] adds a glow in the cover's colour (used only with the Original background).
 */
@Composable
internal fun FramedCover(
    style: FrameStyle,
    side: Dp,
    time: State<Float>,
    level: State<Float>,
    colors: DesignColors,
    room: DesignRoom,
    ambient: Boolean,
    title: String,
    art: ArtSlot,
    modifier: Modifier = Modifier,
) {
    val g = frameGeometry(style)
    val density = LocalDensity.current
    val roomPx = with(density) { RoomPx(room.x.toPx(), room.top.toPx(), room.bottom.toPx()) }
    val artSide = side * g.art
    val artLeft = side * ((1f - g.width) / 2f + g.left)
    val artTop = side * g.top
    Box(
        modifier
            .size(side)
            .graphicsLayer {
                val t = time.value
                when (style) {
                    FrameStyle.GLASS -> {
                        val breathe = 1f + 0.012f * sin(t * TAU / 6.5f)
                        scaleX = breathe
                        scaleY = breathe
                        translationY = 3.dp.toPx() * sin(t * TAU / 9f)
                    }
                    FrameStyle.AURORA -> {
                        val breathe = 1f + 0.008f * sin(t * TAU / 5f)
                        scaleX = breathe
                        scaleY = breathe
                    }
                    FrameStyle.NEON -> {
                        val beat = 1f + 0.01f * level.value.coerceIn(0f, 1f)
                        scaleX = beat
                        scaleY = beat
                    }
                    // Hangs from its tape and sways a little.
                    FrameStyle.INSTANT -> {
                        transformOrigin = TransformOrigin(0.5f, 0.02f)
                        rotationZ = 1.6f * sin(t * TAU / 7f)
                    }
                    // Its sprocket holes are cut out of the strip, so it draws in a layer of its own.
                    FrameStyle.FILM -> {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    FrameStyle.GALLERY -> Unit
                }
            }
            .drawBehind { drawFrameBehind(style, time.value, level.value, colors, roomPx, g, ambient) }
            .drawWithContent {
                drawContent()
                drawFrameOver(style, time.value, colors, roomPx, g)
            },
    ) {
        art(Modifier.offset(artLeft, artTop).size(artSide), RoundedCornerShape(side * g.corner))
        if (style == FrameStyle.INSTANT && title.isNotBlank()) {
            val fontSize = with(density) { (side * 0.062f).toSp() }
            Text(
                title,
                modifier = Modifier
                    .offset(artLeft, artTop + artSide + side * 0.045f)
                    .width(artSide),
                color = Color(0xFF34322E),
                fontSize = fontSize,
                fontFamily = FontFamily.Cursive,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The artwork's rectangle inside a design box. */
private fun DrawScope.artRect(g: FrameGeometry): Rect {
    val unit = size.height
    val left = size.width * ((1f - g.width) / 2f) + unit * g.left
    val top = unit * g.top
    val s = unit * g.art
    return Rect(left, top, left + s, top + s)
}

private fun DrawScope.drawFrameBehind(style: FrameStyle, t: Float, level: Float, c: DesignColors, room: RoomPx, g: FrameGeometry, ambient: Boolean) {
    when (style) {
        FrameStyle.GLASS -> glassBehind(t, c, room, g, ambient)
        FrameStyle.NEON -> neonBehind(t, level, c, room, g)
        FrameStyle.GALLERY -> galleryBehind(c, room, g)
        FrameStyle.INSTANT -> instantBehind(room, g)
        FrameStyle.FILM -> filmBehind(t, c, g)
        FrameStyle.AURORA -> auroraBehind(t, c, room, g)
    }
}

private fun DrawScope.drawFrameOver(style: FrameStyle, t: Float, c: DesignColors, room: RoomPx, g: FrameGeometry) {
    when (style) {
        FrameStyle.GLASS -> {
            val art = artRect(g)
            roundRect(art, size.height * g.corner, Color.White.copy(alpha = 0.16f), stroke = 0.8.dp.toPx())
        }
        FrameStyle.NEON -> neonOver(t, c, g)
        FrameStyle.GALLERY -> galleryOver(t, g)
        FrameStyle.INSTANT -> instantOver(t, room, g)
        FrameStyle.FILM -> filmOver(t, g)
        FrameStyle.AURORA -> {
            val art = artRect(g)
            roundRect(art, size.height * g.corner, Color.White.copy(alpha = 0.22f), stroke = 0.8.dp.toPx())
        }
    }
}

// region Glass

private class Particle(val angle: Float, val reach: Float, val speed: Float, val size: Float, val alpha: Float, val twinkle: Float, val phase: Float, val color: Int)

private val PARTICLES: List<Particle> = Random(7).let { r ->
    List(22) {
        Particle(
            angle = r.nextFloat() * TAU,
            reach = 0.25f + r.nextFloat() * 0.7f,
            speed = (0.03f + r.nextFloat() * 0.05f) * if (r.nextBoolean()) 1f else -1f,
            size = 1.1f + r.nextFloat() * 1.8f,
            alpha = 0.18f + r.nextFloat() * 0.34f,
            twinkle = 0.6f + r.nextFloat() * 1.2f,
            phase = r.nextFloat() * TAU,
            color = r.nextInt(3),
        )
    }
}

/** The thin glassy mat with a glow in the cover's colour and particles drifting around it. */
private fun DrawScope.glassBehind(t: Float, c: DesignColors, room: RoomPx, g: FrameGeometry, ambient: Boolean) {
    val unit = size.minDimension
    val half = unit / 2f
    val vertical = min(room.top, room.bottom)
    if (ambient) {
        // Fades to nothing before the edge of the player area, so no band is left at the sides.
        val reach = min(room.x, vertical)
        if (reach > 2f) {
            val pulse = 0.85f + 0.15f * sin(t * TAU / 6.5f)
            val radius = half + reach
            drawCircle(
                Brush.radialGradient(
                    0f to c.first.copy(alpha = 0.40f * pulse),
                    (half / radius) to c.first.copy(alpha = 0.20f * pulse),
                    1f to Color.Transparent,
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
    PARTICLES.forEach { p ->
        val a = p.angle + p.speed * t
        val wave = sin(t * p.twinkle + p.phase)
        val x = center.x + (half + room.x * p.reach) * cos(a)
        val y = center.y + (half + vertical * p.reach) * sin(a) - unit * 0.012f * wave
        val color = when (p.color) {
            0 -> c.first
            1 -> c.second
            else -> Color.White
        }
        drawCircle(color.copy(alpha = p.alpha * (0.55f + 0.45f * wave)), radius = p.size.dp.toPx(), center = Offset(x, y))
    }
    val outer = Rect(Offset.Zero, size)
    val radius = unit * (g.corner + g.top)
    roundRect(outer, radius, Color.White.copy(alpha = 0.05f))
    roundRect(outer, radius, c.first.copy(alpha = 0.10f))
    roundRect(
        outer,
        radius,
        Brush.linearGradient(listOf(c.second.copy(alpha = 0.9f), c.first.copy(alpha = 0.35f), c.second.copy(alpha = 0.9f)), Offset.Zero, Offset(size.width, size.height)),
        stroke = 1.4.dp.toPx(),
    )
}

// endregion

// region Neon

private fun DrawScope.neonTube(g: FrameGeometry): Pair<Rect, Float> {
    val unit = size.minDimension
    val inset = unit * 0.022f
    return Rect(inset, inset, size.width - inset, size.height - inset) to unit * (g.corner + g.top - 0.022f)
}

private fun neonColor(t: Float, c: DesignColors): Color = lerp(c.vividFirst, c.vividSecond, (sin(t * TAU / 9f) + 1f) / 2f)

/** A glowing tube along the edge; the glow swells with the music. */
private fun DrawScope.neonBehind(t: Float, level: Float, c: DesignColors, room: RoomPx, g: FrameGeometry) {
    val unit = size.minDimension
    val (rect, r) = neonTube(g)
    val tube = neonColor(t, c)
    val flicker = 0.92f + 0.08f * sin(t * TAU * 0.7f) * sin(t * TAU * 1.9f)
    val glow = (0.65f + 0.6f * level.coerceIn(0f, 1f)) * flicker
    roundRect(rect, r, Color.Black.copy(alpha = 0.30f))
    // The widest glow reaches at most the room around the design.
    val widest = min(unit * 0.11f, 2f * (room.any + unit * 0.022f))
    listOf(1f to 0.06f, 0.62f to 0.11f, 0.36f to 0.2f, 0.18f to 0.38f).forEach { (w, a) ->
        roundRect(rect, r, tube.copy(alpha = (a * glow).coerceAtMost(1f)), stroke = widest * w)
    }
    roundRect(rect, r, lerp(tube, Color.White, 0.6f), stroke = unit * 0.0085f)
}

/** Two sparks running around the tube, the second fainter, opposite the first. */
private fun DrawScope.neonOver(t: Float, c: DesignColors, g: FrameGeometry) {
    val unit = size.minDimension
    val (rect, r) = neonTube(g)
    val tube = neonColor(t, c)
    val start = (t * 0.16f) % 1f
    for (k in 0 until 2) {
        val head = start + k * 0.5f
        val strength = if (k == 0) 1f else 0.55f
        for (i in 14 downTo 1) {
            val fade = 1f - i / 15f
            drawCircle(tube.copy(alpha = 0.5f * fade * strength), radius = unit * (0.004f + 0.006f * fade), center = pointOnRoundRect(rect, r, head - i * 0.006f))
        }
        val p = pointOnRoundRect(rect, r, head)
        drawCircle(tube.copy(alpha = 0.35f * strength), radius = unit * 0.035f, center = p)
        drawCircle(Color.White.copy(alpha = 0.95f * strength), radius = unit * 0.009f, center = p)
    }
}

// endregion

// region Gallery

private val GOLD = listOf(Color(0xFF6E4F1A), Color(0xFFC99B45), Color(0xFFF6E3A1), Color(0xFFB0832F), Color(0xFFE9CB7A), Color(0xFF7A5A1E))

/** A gilded moulding around a cream mat, like a framed print. */
private fun DrawScope.galleryBehind(c: DesignColors, room: RoomPx, g: FrameGeometry) {
    val unit = size.minDimension
    val outer = Rect(Offset.Zero, size)
    val r = unit * 0.01f
    val drop = min(unit * 0.02f, room.bottom)
    if (drop > 1f) {
        for (i in 1..3) {
            val d = drop * i / 3f
            roundRect(outer.translate(0f, d).inflate(d * 0.3f), r + d, Color.Black.copy(alpha = 0.10f))
        }
    }
    roundRect(outer, r, Brush.linearGradient(GOLD, Offset.Zero, Offset(size.width, size.height)))
    val moulding = unit * 0.075f
    roundRect(outer.deflate(unit * 0.003f), r, Color.Black.copy(alpha = 0.33f), stroke = unit * 0.006f)
    roundRect(outer.deflate(moulding * 0.32f), r * 0.6f, Color.White.copy(alpha = 0.38f), stroke = unit * 0.004f)
    roundRect(outer.deflate(moulding * 0.58f), r * 0.5f, Color.Black.copy(alpha = 0.25f), stroke = unit * 0.005f)
    // Little beads along the ridge.
    val ridge = outer.deflate(moulding * 0.45f)
    val beads = 22
    for (i in 0 until beads * 4) {
        val p = pointOnRoundRect(ridge, r * 0.5f, i / (beads * 4f))
        drawCircle(Color(0xFFFFF1C4).copy(alpha = 0.55f), radius = unit * 0.0035f, center = p)
    }
    val lip = outer.deflate(moulding)
    drawRect(Color(0xFF3E2C0C), lip.topLeft - Offset(unit * 0.004f, unit * 0.004f), Size(lip.width + unit * 0.008f, lip.height + unit * 0.008f))
    drawRect(lerp(Color(0xFFF2EDE2), c.first, 0.05f), lip.topLeft, lip.size)
    // The bevelled cut around the picture.
    val art = artRect(g)
    val bevel = art.inflate(unit * 0.009f)
    drawRect(Color.White, bevel.topLeft, bevel.size)
    drawLine(Color.Black.copy(alpha = 0.16f), bevel.topLeft, Offset(bevel.right, bevel.top), strokeWidth = unit * 0.003f)
    drawLine(Color.Black.copy(alpha = 0.16f), bevel.topLeft, Offset(bevel.left, bevel.bottom), strokeWidth = unit * 0.003f)
}

/** A shine passing diagonally over the gold (and faintly over the glass) every few seconds. */
private fun DrawScope.galleryOver(t: Float, g: FrameGeometry) {
    val unit = size.minDimension
    val period = 7f
    val travel = ((t % period) / period) * 1.7f - 0.35f
    if (travel < -0.3f || travel > 1.3f) return
    val along = travel * (size.width + size.height)
    val band = unit * 0.22f
    val shine = Brush.linearGradient(
        0f to Color.Transparent,
        0.5f to Color.White,
        1f to Color.Transparent,
        start = Offset((along - band) / 2f, (along - band) / 2f),
        end = Offset((along + band) / 2f, (along + band) / 2f),
    )
    val outer = Rect(Offset.Zero, size)
    val ring = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(outer)
        addRect(outer.deflate(unit * 0.075f))
    }
    clipPath(ring) { drawRect(shine, alpha = 0.55f) }
    val art = artRect(g)
    drawRect(shine, art.topLeft, art.size, alpha = 0.10f)
}

// endregion

// region Instant photo

private fun DrawScope.instantPaper(g: FrameGeometry): Rect {
    val width = size.width * g.width
    val left = (size.width - width) / 2f
    return Rect(left, 0f, left + width, size.height)
}

/** White photo paper with a soft shadow; the title is written below the picture. */
private fun DrawScope.instantBehind(room: RoomPx, g: FrameGeometry) {
    val unit = size.minDimension
    val paper = instantPaper(g)
    val r = unit * 0.008f
    val drop = min(unit * 0.03f, min(room.bottom, room.x + paper.left))
    if (drop > 1f) {
        for (i in 1..4) {
            val d = drop * i / 4f
            roundRect(paper.translate(d * 0.4f, d).inflate(d * 0.3f), r + d, Color.Black.copy(alpha = 0.07f))
        }
    }
    roundRect(paper, r, Brush.verticalGradient(listOf(Color(0xFFFCFBF7), Color(0xFFEDEAE2)), paper.top, paper.bottom))
    val art = artRect(g)
    drawRect(Color.Black.copy(alpha = 0.18f), art.inflate(unit * 0.003f).topLeft, art.inflate(unit * 0.003f).size)
}

/** A gloss over the photo and the strip of tape it hangs from. */
private fun DrawScope.instantOver(t: Float, room: RoomPx, g: FrameGeometry) {
    val unit = size.minDimension
    val art = artRect(g)
    val drift = 0.08f * sin(t * TAU / 11f)
    drawRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.18f),
            (0.42f + drift) to Color.Transparent,
            start = art.topLeft,
            end = Offset(art.right, art.bottom),
        ),
        art.topLeft,
        art.size,
    )
    val tapeWidth = unit * 0.24f
    val tapeHeight = unit * 0.075f
    val above = min(tapeHeight * 0.45f, room.top)
    rotate(-6f, pivot = Offset(size.width / 2f, 0f)) {
        val topLeft = Offset(size.width / 2f - tapeWidth / 2f, -above)
        drawRect(Color(0xCCE8DDC2), topLeft, Size(tapeWidth, tapeHeight))
        drawRect(Color.Black.copy(alpha = 0.08f), topLeft, Size(tapeWidth, tapeHeight), style = Stroke(1.dp.toPx()))
    }
}

// endregion

// region Film strip

private val FILM = Color(0xFF15130F)

/** A strip of film: neighbouring frames above and below, sprocket holes rolling down the sides. */
private fun DrawScope.filmBehind(t: Float, c: DesignColors, g: FrameGeometry) {
    val unit = size.minDimension
    val outer = Rect(Offset.Zero, size)
    roundRect(outer, unit * 0.012f, FILM)
    roundRect(outer, unit * 0.012f, Color.White.copy(alpha = 0.06f), stroke = unit * 0.004f)
    val art = artRect(g)
    val gap = unit * 0.04f
    val neighbour = Brush.verticalGradient(listOf(lerp(FILM, c.first, 0.35f), lerp(FILM, c.second, 0.25f)))
    drawRect(neighbour, Offset(art.left, art.top - gap - art.height), art.size, alpha = 0.85f)
    drawRect(neighbour, Offset(art.left, art.bottom + gap), art.size, alpha = 0.85f)
    val holeWidth = unit * 0.055f
    val holeHeight = unit * 0.04f
    val pitch = unit * 0.085f
    val offset = (t * unit * 0.11f) % pitch
    val columns = floatArrayOf(art.left / 2f, size.width - art.left / 2f)
    var y = -pitch + offset
    while (y < size.height + pitch) {
        for (x in columns) {
            drawRoundRect(
                Color.Black,
                topLeft = Offset(x - holeWidth / 2f, y - holeHeight / 2f),
                size = Size(holeWidth, holeHeight),
                cornerRadius = CornerRadius(holeHeight * 0.25f),
                blendMode = BlendMode.Clear,
            )
        }
        y += pitch
    }
}

/** The projector's flicker, a vignette and the odd scratch over the picture. */
private fun DrawScope.filmOver(t: Float, g: FrameGeometry) {
    val unit = size.minDimension
    val art = artRect(g)
    val flicker = (0.025f + 0.02f * sin(t * TAU * 3.1f) * sin(t * TAU * 1.7f + 1f)).coerceAtLeast(0f)
    drawRect(Color.White.copy(alpha = flicker), art.topLeft, art.size)
    drawRect(
        Brush.radialGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f), center = art.center, radius = art.width * 0.75f),
        art.topLeft,
        art.size,
    )
    if (sin(t * 2.3f) > 0.6f) {
        val x = art.left + art.width * (0.5f + 0.4f * sin(t * 0.9f))
        drawLine(Color.White.copy(alpha = 0.14f), Offset(x, art.top), Offset(x + unit * 0.01f, art.bottom), strokeWidth = 1f)
    }
}

// endregion

// region Aurora

/** A ring of the cover's colours that slowly turns, with a soft glow of the same colours. */
private fun DrawScope.auroraBehind(t: Float, c: DesignColors, room: RoomPx, g: FrameGeometry) {
    val unit = size.minDimension
    val inset = unit * 0.016f
    val rect = Rect(inset, inset, size.width - inset, size.height - inset)
    val r = unit * (g.corner + g.top - 0.016f)
    val ring = Brush.sweepGradient(*turningStops(listOf(c.vividFirst, c.vividSecond, c.vividThird, c.accent.vivid()), t * 0.07f), center = center)
    val widest = min(unit * 0.10f, 2f * (room.any + inset))
    val breathe = 0.8f + 0.2f * sin(t * TAU / 5f)
    listOf(1f to 0.07f, 0.6f to 0.12f, 0.3f to 0.22f).forEach { (w, a) ->
        roundRect(rect, r, ring, alpha = a * breathe, stroke = widest * w)
    }
    roundRect(rect, r, ring, stroke = unit * 0.02f)
    roundRect(rect.deflate(unit * 0.012f), (r - unit * 0.012f).coerceAtLeast(0f), Color.Black.copy(alpha = 0.22f))
}

// endregion
