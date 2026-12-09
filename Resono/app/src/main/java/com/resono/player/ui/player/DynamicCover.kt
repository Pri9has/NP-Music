package com.resono.player.ui.player

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.resono.player.appContainer
import com.resono.player.audio.dsp.SpectrumAnalyzer
import com.resono.player.data.artwork.Artwork
import com.resono.player.ui.components.artworkModel
import com.resono.player.domain.model.CoverStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** Smoothed visualiser state for one frame. */
class SpectrumFrame(
    /** Five band levels 0..1, bass to treble. */
    val levels: FloatArray,
    /** Overall loudness 0..1. */
    val amplitude: Float,
    /** 0 when paused (panels rest in their default shape), 1 while playing. */
    val activity: Float,
) {
    companion object {
        val REST = SpectrumFrame(FloatArray(SpectrumAnalyzer.BANDS), 0f, 0f)
    }
}

/**
 * Reads the real-time spectrum for the audio audible right now on every display
 * frame and smooths it (fast attack, slower release). Analysis is switched on only
 * while this is composed, [active] (the cover is on screen) and the screen is resumed.
 */
@Composable
fun rememberSpectrumFrame(isPlaying: Boolean, speed: Float, active: Boolean = true): State<SpectrumFrame> {
    val container = LocalContext.current.appContainer
    val analyzer = container.spectrum
    val clock = container.audioClock
    val frame = remember { mutableStateOf(SpectrumFrame.REST) }
    val playing by rememberUpdatedState(isPlaying)
    val playbackSpeed by rememberUpdatedState(speed)

    if (!active) {
        // Hidden (e.g. the lyrics page is showing): no analysis and no per-frame work.
        LaunchedEffect(Unit) { frame.value = SpectrumFrame.REST }
        return frame
    }

    LifecycleResumeEffect(analyzer) {
        analyzer.acquire()
        onPauseOrDispose { analyzer.release() }
    }

    LaunchedEffect(analyzer) {
        val levels = FloatArray(SpectrumAnalyzer.BANDS)
        val target = FloatArray(SpectrumAnalyzer.BANDS + 1)
        var amplitude = 0f
        var activity = 0f
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
                val live = playing && analyzer.sample(clock, playbackSpeed, target)
                for (i in levels.indices) {
                    val t = if (live) target[i] else 0f
                    val tau = if (t > levels[i]) 0.045f else 0.20f
                    levels[i] += (t - levels[i]) * (1f - exp(-dt / tau))
                }
                val loud = if (live) target[SpectrumAnalyzer.BANDS] else 0f
                amplitude += (loud - amplitude) * (1f - exp(-dt / if (loud > amplitude) 0.05f else 0.25f))
                activity += ((if (playing) 1f else 0f) - activity) * (1f - exp(-dt / 0.3f))
                frame.value = SpectrumFrame(levels.copyOf(), amplitude, activity)
            }
        }
    }
    return frame
}

/**
 * Dynamic Cover Art: the album artwork shown through five vertical panels whose
 * heights follow five frequency bands of the music (bass in the centre). The
 * artwork is continuous across panels, as if seen through windows.
 */
@Composable
fun DynamicCover(
    songId: Long,
    style: CoverStyle,
    glowColor: Color,
    frame: State<SpectrumFrame>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var art by remember(songId) { mutableStateOf<ImageBitmap?>(null) }
    var ambient by remember(songId) { mutableStateOf<ImageBitmap?>(null) }
    val model = artworkModel(songId)
    LaunchedEffect(model) {
        val bitmap = loadArtworkBitmap(context, model) ?: return@LaunchedEffect
        art = bitmap.asImageBitmap()
        ambient = withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(bitmap, 12, 12, true).asImageBitmap() }
    }
    val scheme = MaterialTheme.colorScheme
    val placeholder = remember(scheme.primary, scheme.surfaceVariant) {
        Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.primary.copy(alpha = 0.55f)))
    }
    Canvas(modifier) {
        drawDynamicCover(frame.value, style, art, ambient, glowColor, placeholder)
    }
}

internal suspend fun loadArtworkBitmap(context: Context, artwork: Artwork): Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(artwork)
        .size(900)
        .allowHardware(false)
        .build()
    val result = context.imageLoader.execute(request)
    return (result as? SuccessResult)?.drawable?.toBitmap()
}

/** Panel heights (fraction of the cover) while paused. */
private val REST_SHAPE = floatArrayOf(0.60f, 0.76f, 0.92f, 0.76f, 0.60f)

/** Band driving each panel, left to right: presence, low-mid, bass, mid, treble. */
private val PANEL_BAND = intArrayOf(3, 1, 0, 2, 4)

private fun DrawScope.drawDynamicCover(
    f: SpectrumFrame,
    style: CoverStyle,
    art: ImageBitmap?,
    ambient: ImageBitmap?,
    glow: Color,
    placeholder: Brush,
) {
    val full = min(size.width, size.height)
    val side = full * 0.86f // leaves margins for the side level bars
    val origin = Offset((size.width - side) / 2f, (size.height - side) / 2f)
    val panels = REST_SHAPE.size
    val gap = side * 0.03f
    val w = (side - gap * (panels - 1)) / panels
    val radius = if (style == CoverStyle.CLASSIC) w * 0.16f else w * 0.26f

    if (style != CoverStyle.CLASSIC && ambient != null) {
        drawAmbient(ambient, origin, side, (0.55f + 0.35f * f.amplitude) * (0.6f + 0.4f * f.activity))
    }
    drawSideLevels(f, style, origin, side, full, glow)

    for (i in 0 until panels) {
        val level = f.levels[PANEL_BAND[i]]
        val activeHeight = 0.40f + 0.58f * level
        val heightFraction = REST_SHAPE[i] + (activeHeight - REST_SHAPE[i]) * f.activity
        val h = side * heightFraction
        val left = origin.x + i * (w + gap)
        val top = origin.y + (side - h) / 2f
        val rect = Rect(left, top, left + w, top + h)
        val path = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(radius))) }

        if (style == CoverStyle.GLOW) {
            // Layered strokes make a soft halo; strength follows loudness and this band.
            val intensity = (0.25f + 0.75f * (0.6f * f.amplitude + 0.4f * level)) * (0.45f + 0.55f * f.activity)
            drawPath(path, glow.copy(alpha = 0.07f * intensity), style = Stroke(width = 18.dp.toPx()))
            drawPath(path, glow.copy(alpha = 0.12f * intensity), style = Stroke(width = 10.dp.toPx()))
            drawPath(path, glow.copy(alpha = 0.24f * intensity), style = Stroke(width = 5.dp.toPx()))
        }

        clipPath(path) {
            if (art != null) drawArtwork(art, origin, side) else drawRect(placeholder, origin, Size(side, side))
            if (style != CoverStyle.CLASSIC) {
                // Frosted-glass sheen across the top of each panel.
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                        startY = top,
                        endY = top + h * 0.45f,
                    ),
                    topLeft = rect.topLeft,
                    size = rect.size,
                )
            }
        }

        when (style) {
            CoverStyle.CLASSIC -> drawPath(path, Color.White.copy(alpha = 0.9f), style = Stroke(width = 1.dp.toPx()))
            CoverStyle.ARTWORK -> drawPath(
                path,
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.32f)),
                    startY = top,
                    endY = top + h,
                ),
                style = Stroke(width = 1.3.dp.toPx()),
            )
            CoverStyle.GLOW -> {
                val edge = lerp(glow, Color.White, 0.55f)
                drawPath(path, edge.copy(alpha = 0.75f + 0.25f * f.amplitude), style = Stroke(width = 1.6.dp.toPx()))
            }
        }
    }
}

/**
 * Draws the whole artwork fitted inside the cover square (never cropped or
 * stretched), so the panels show one continuous image. Non-square covers get
 * dark bars, which the panels reveal like the rest of the picture.
 */
private fun DrawScope.drawArtwork(art: ImageBitmap, origin: Offset, side: Float) {
    drawRect(LETTERBOX, origin, Size(side, side))
    val scale = min(side / art.width, side / art.height)
    val w = art.width * scale
    val h = art.height * scale
    drawImage(
        image = art,
        dstOffset = IntOffset((origin.x + (side - w) / 2f).roundToInt(), (origin.y + (side - h) / 2f).roundToInt()),
        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
        filterQuality = FilterQuality.Medium,
    )
}

private val LETTERBOX = Color(0xFF0E0E12)

/** Soft light from the artwork's colours behind the panels (a tiny bitmap stretched, faded at the edges). */
private fun DrawScope.drawAmbient(ambient: ImageBitmap, origin: Offset, side: Float, strength: Float) {
    val spread = side * 0.28f
    val left = origin.x - spread
    val top = origin.y - spread
    val extent = side + spread * 2
    val bounds = Rect(left, top, left + extent, top + extent)
    drawIntoCanvas { canvas ->
        canvas.saveLayer(bounds, Paint())
        drawImage(
            image = ambient,
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize(extent.roundToInt(), extent.roundToInt()),
            alpha = strength.coerceIn(0f, 1f),
            filterQuality = FilterQuality.Low,
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color.Black, Color.Black.copy(alpha = 0.55f), Color.Transparent),
                center = bounds.center,
                radius = extent / 2f,
            ),
            topLeft = bounds.topLeft,
            size = bounds.size,
            blendMode = BlendMode.DstIn,
        )
        canvas.restore()
    }
}

/** Level bars in the side margins: dots for Classic, light lines for the others. */
private fun DrawScope.drawSideLevels(f: SpectrumFrame, style: CoverStyle, origin: Offset, side: Float, full: Float, glow: Color) {
    val margin = (full - side) / 2f
    val bars = 4
    val spacing = margin / (bars + 0.5f)
    val centreY = origin.y + side / 2f
    val color = when (style) {
        CoverStyle.GLOW -> glow
        else -> Color.White
    }
    for (k in 0 until bars) {
        // Inner bars follow the low bands, outer bars the high bands.
        val position = k / (bars - 1f) * (SpectrumAnalyzer.BANDS - 1)
        val lo = position.toInt().coerceAtMost(SpectrumAnalyzer.BANDS - 2)
        val frac = position - lo
        val level = f.levels[lo] * (1 - frac) + f.levels[lo + 1] * frac
        val h = side * (0.05f + 0.34f * level * f.activity) * (1f - k * 0.12f)
        val alpha = (0.32f - k * 0.06f).coerceAtLeast(0.08f)
        val offsets = floatArrayOf(origin.x - spacing * (k + 1), origin.x + side + spacing * (k + 1))
        for (x in offsets) {
            if (style == CoverStyle.CLASSIC) {
                val dot = 1.6.dp.toPx()
                val step = dot * 3.2f
                val count = (h / step).toInt().coerceAtLeast(1)
                for (d in 0 until count) {
                    val y = centreY - (count - 1) * step / 2f + d * step
                    drawCircle(color.copy(alpha = alpha + 0.2f), radius = dot, center = Offset(x, y))
                }
            } else {
                drawLine(
                    color.copy(alpha = alpha),
                    Offset(x, centreY - h / 2f),
                    Offset(x, centreY + h / 2f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
