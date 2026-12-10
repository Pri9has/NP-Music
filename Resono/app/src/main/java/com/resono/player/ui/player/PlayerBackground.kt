package com.resono.player.ui.player

import com.resono.player.i18n.t
import android.app.Activity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.resono.player.domain.model.BackgroundContrast
import com.resono.player.domain.model.BackgroundType
import com.resono.player.domain.model.ColorMath
import com.resono.player.domain.model.DARK_SHADES
import com.resono.player.domain.model.GRADIENT_PRESETS
import com.resono.player.domain.model.GradientDirection
import com.resono.player.domain.model.GradientStyle
import com.resono.player.domain.model.LIGHT_SHADES
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.domain.model.SOLID_COLORS
import com.resono.player.ui.components.ArtworkImage
import kotlin.math.hypot
import kotlin.math.max

/** A Compose colour as the 0xAARRGGBB Long the domain maths uses. */
internal fun Color.argbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL

/** What to paint for a custom background: its settings plus (possibly animating) colours. */
@Immutable
internal class BackgroundPaint(
    val background: NowPlayingBackground,
    val colors: List<Color>,
    val veil: Color,
    val veilAlpha: Float,
) {
    companion object {
        /** A still (non-animated) paint, for previews and swatches; null for Original. */
        fun of(background: NowPlayingBackground, contrast: BackgroundContrast?): BackgroundPaint? {
            if (background.isOriginal || contrast == null) return null
            return BackgroundPaint(background, background.colors.map { Color(it) }, Color(contrast.veil), contrast.veilAlpha)
        }
    }
}

/** Text, icon and accent colours for [background], or null for Original (the theme's own). */
@Composable
internal fun rememberBackgroundContrast(background: NowPlayingBackground, accent: Color): BackgroundContrast? =
    remember(background, accent) { ColorMath.contrastFor(background, accent.argbLong()) }

/** The paint for a custom background, with colours gliding to new values (null for Original). */
@Composable
internal fun rememberBackgroundPaint(background: NowPlayingBackground, contrast: BackgroundContrast?): BackgroundPaint? {
    if (background.isOriginal || contrast == null) return null
    val targets = background.colors
    val spec = tween<Color>(450)
    val c0 by animateColorAsState(Color(targets[0]), spec, label = "bg0")
    val c1 by animateColorAsState(Color(targets.getOrElse(1) { targets.last() }), spec, label = "bg1")
    val c2 by animateColorAsState(Color(targets.getOrElse(2) { targets.last() }), spec, label = "bg2")
    val c3 by animateColorAsState(Color(targets.getOrElse(3) { targets.last() }), spec, label = "bg3")
    val veilAlpha by animateFloatAsState(contrast.veilAlpha, tween(450), label = "bgVeil")
    return BackgroundPaint(background, listOf(c0, c1, c2, c3).take(targets.size), Color(contrast.veil), veilAlpha)
}

/**
 * Paints [paint] as if this draw area were a [full]-sized screen shifted up by
 * [offsetY] (so a strip at the bottom shows exactly the screen's bottom), clipped to
 * the area's bounds.
 */
internal fun DrawScope.drawBackgroundPaint(paint: BackgroundPaint, full: Size = size, offsetY: Float = 0f) {
    val colors = paint.colors
    if (colors.isEmpty()) return
    clipRect {
        translate(top = -offsetY) {
            val (start, end) = gradientLine(paint.background.direction, full)
            when {
                colors.size == 1 -> drawRect(colors[0], size = full)
                paint.background.style == GradientStyle.LINEAR -> drawRect(Brush.linearGradient(colors, start, end), size = full)
                paint.background.style == GradientStyle.RADIAL -> drawRect(
                    Brush.radialGradient(colors, center = start, radius = hypot(end.x - start.x, end.y - start.y).coerceAtLeast(1f)),
                    size = full,
                )
                else -> drawSoftGlow(colors, start, end, full)
            }
            if (paint.veilAlpha > 0.001f) drawRect(paint.veil.copy(alpha = paint.veilAlpha), size = full)
        }
    }
}

private fun gradientLine(direction: GradientDirection, full: Size): Pair<Offset, Offset> = when (direction) {
    GradientDirection.TOP_BOTTOM -> Offset(full.width / 2f, 0f) to Offset(full.width / 2f, full.height)
    GradientDirection.LEFT_RIGHT -> Offset(0f, full.height / 2f) to Offset(full.width, full.height / 2f)
    GradientDirection.DIAGONAL_DOWN -> Offset.Zero to Offset(full.width, full.height)
    GradientDirection.DIAGONAL_UP -> Offset(0f, full.height) to Offset(full.width, 0f)
}

/** "Soft glow": a calm blend of all colours with a large glow of each one along the direction. */
private fun DrawScope.drawSoftGlow(colors: List<Color>, start: Offset, end: Offset, full: Size) {
    val average = Color(ColorMath.average(colors.map { it.argbLong() }))
    drawRect(Brush.linearGradient(colors.map { lerp(it, average, 0.45f) }, start, end), size = full)
    val radius = max(full.width, full.height) * 0.62f
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = hypot(dx, dy).coerceAtLeast(1f)
    // Perpendicular to the direction, so glows sit alternately left and right of it.
    val px = -dy / length
    val py = dx / length
    colors.forEachIndexed { i, c ->
        val t = if (colors.size == 1) 0.5f else i / (colors.size - 1f)
        val side = (if (i % 2 == 0) 1f else -1f) * full.width * 0.18f
        val center = Offset(start.x + dx * t + px * side, start.y + dy * t + py * side)
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.85f), c.copy(alpha = 0f)), center, radius), radius, center)
    }
}

/** The theme's original Now Playing background: its colour with the cover's tint fading down from the top. */
internal fun DrawScope.drawOriginalBackground(base: Color, tint: Color) {
    drawRect(base)
    drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = 0.42f), tint.copy(alpha = 0.10f), base)))
}

/**
 * The full-screen background: Original (theme + cover tint) or the custom paint.
 * Switching between them cross-fades; colour changes glide.
 */
@Composable
internal fun NowPlayingBackgroundLayer(paint: BackgroundPaint?, tint: Color, base: Color, modifier: Modifier = Modifier) {
    // The last custom paint, so it can fade out after switching back to Original (not state: read only while drawing).
    val last = remember { PaintHolder() }
    if (paint != null) last.paint = paint
    Crossfade(targetState = paint != null, animationSpec = tween(500), modifier = modifier, label = "background") { custom ->
        Canvas(Modifier.fillMaxSize()) {
            val shown = paint ?: last.paint
            if (custom && shown != null) drawBackgroundPaint(shown) else drawOriginalBackground(base, tint)
        }
    }
}

private class PaintHolder {
    var paint: BackgroundPaint? = null
}

/**
 * The scrim behind the floating song info and controls. For custom backgrounds it is
 * the background itself fading in from the top of the strip, so it blends with any
 * gradient; for Original it is the theme colour, as before. [screenHeight] is the
 * full screen height in pixels (the strip sits at its bottom).
 */
internal fun DrawScope.drawInterfaceScrim(paint: BackgroundPaint?, base: Color, screenHeight: Float) {
    val mask = listOf(0f to 0f, 0.16f to 0.78f, 0.4f to 0.92f, 1f to 1f)
    if (paint == null) {
        drawRect(Brush.verticalGradient(*mask.map { (at, a) -> at to base.copy(alpha = a) }.toTypedArray()))
        return
    }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        drawBackgroundPaint(paint, Size(size.width, screenHeight), offsetY = (screenHeight - size.height).coerceAtLeast(0f))
        drawRect(
            Brush.verticalGradient(*mask.map { (at, a) -> at to Color.Black.copy(alpha = a) }.toTypedArray()),
            blendMode = BlendMode.DstIn,
        )
        canvas.restore()
    }
}

/**
 * The colour scheme used on top of a custom background: text, icons and controls
 * switch between dark and light for contrast, the accent is adjusted to stay
 * visible, and menus get matching light or dark surfaces.
 */
internal fun ColorScheme.forBackground(c: BackgroundContrast): ColorScheme {
    val content = Color(c.content)
    val variant = Color(c.contentVariant)
    val base = Color(c.base)
    val accent = Color(c.accent)
    val themeIsDark = background.luminance() < 0.5f
    val surface = when {
        c.darkContent -> Color(0xFFFFFFFF)
        themeIsDark -> this.surface
        else -> Color(0xFF16161D)
    }
    val surfaceHigh = when {
        c.darkContent -> Color(0xFFF0F0F3)
        themeIsDark -> surfaceContainerHigh
        else -> Color(0xFF22222B)
    }
    val outline = variant.copy(alpha = 0.45f).compositeOver(base)
    return copy(
        primary = accent,
        onPrimary = Color(c.onAccent),
        primaryContainer = accent.copy(alpha = 0.18f).compositeOver(surface),
        onPrimaryContainer = content,
        secondary = accent,
        onSecondary = Color(c.onAccent),
        tertiary = accent,
        background = base,
        onBackground = content,
        surface = surface,
        onSurface = content,
        surfaceVariant = surfaceHigh,
        onSurfaceVariant = variant,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHigh,
        outline = outline,
        outlineVariant = outline,
    )
}

/**
 * Keeps the status and navigation bar icons readable on the Now Playing background
 * (dark icons on light backgrounds) and restores the theme's choice on leaving.
 */
@Composable
internal fun SystemBarsForBackground(lightBackground: Boolean, themeIsLight: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = lightBackground
        controller.isAppearanceLightNavigationBars = lightBackground
    }
    DisposableEffect(view, themeIsLight) {
        onDispose {
            val window = (view.context as? Activity)?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = themeIsLight
            controller.isAppearanceLightNavigationBars = themeIsLight
        }
    }
}

/** A round swatch showing a background (Original shows the cover-tint blend). */
@Composable
internal fun BackgroundSwatch(background: NowPlayingBackground, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val contrast = rememberBackgroundContrast(background, scheme.primary)
    val paint = remember(background, contrast) { BackgroundPaint.of(background, contrast) }
    Canvas(
        modifier
            .size(size)
            .clip(CircleShape)
            .border(1.dp, scheme.onSurface.copy(alpha = 0.18f), CircleShape),
    ) {
        if (paint != null) drawBackgroundPaint(paint) else drawOriginalBackground(scheme.background, tint)
    }
}

/**
 * A small phone-shaped preview of a display mode on a background, with the text,
 * lyrics and controls in the colours they will really get.
 */
@Composable
internal fun BackgroundPreviewCard(
    mode: NowPlayingMode,
    background: NowPlayingBackground,
    songId: Long?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val contrast = rememberBackgroundContrast(background, scheme.primary)
    val paint = rememberBackgroundPaint(background, contrast)
    val content = contrast?.let { Color(it.content) } ?: scheme.onBackground
    val variant = contrast?.let { Color(it.contentVariant) } ?: scheme.onSurfaceVariant
    val accent = contrast?.let { Color(it.accent) } ?: scheme.primary
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .clip(shape)
            .border(1.dp, scheme.outline.copy(alpha = 0.6f), shape),
    ) {
        NowPlayingBackgroundLayer(paint, tint, scheme.background, Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.width(26.dp).height(3.dp).background(variant.copy(alpha = 0.7f), CircleShape))
            Spacer(Modifier.height(10.dp))
            val coverSide = when {
                !mode.showsCover -> 0.dp
                mode.showsLyrics -> 42.dp
                else -> 72.dp
            }
            if (coverSide > 0.dp) {
                Box(Modifier.size(coverSide), contentAlignment = Alignment.Center) {
                    ArtworkImage(songId = songId, modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(8.dp), placeholderIconSize = 16.dp)
                    if (mode.dynamic) PreviewBars(accent, Modifier.fillMaxSize())
                }
            }
            if (mode.showsLyrics) {
                Spacer(Modifier.height(if (mode.showsCover) 8.dp else 6.dp))
                PreviewLyrics(content, variant, lines = if (mode.showsCover) 3 else 6, Modifier.fillMaxWidth().weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            // Title, artist, seek bar and play button.
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth(0.62f).height(4.dp).background(content, CircleShape))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(0.4f).height(3.dp).background(variant, CircleShape))
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth().height(2.dp)) {
                    Box(Modifier.weight(0.38f).fillMaxSize().background(accent, CircleShape))
                    Box(Modifier.weight(0.62f).fillMaxSize().background(content.copy(alpha = 0.18f), CircleShape))
                }
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(5.dp).background(content.copy(alpha = 0.8f), CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.size(16.dp).background(accent, CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.size(5.dp).background(content.copy(alpha = 0.8f), CircleShape))
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PreviewLyrics(content: Color, variant: Color, lines: Int, modifier: Modifier) {
    val widths = floatArrayOf(0.86f, 0.64f, 0.92f, 0.7f, 0.8f, 0.58f)
    Canvas(modifier) {
        val stroke = 3.4.dp.toPx()
        val gap = 9.dp.toPx()
        val total = gap * (lines - 1)
        val top = ((size.height - total) / 2f).coerceAtLeast(stroke)
        val active = (lines - 1) / 2
        for (i in 0 until lines) {
            val y = top + i * gap
            if (y > size.height - stroke) break
            val w = size.width * widths[i % widths.size]
            drawLine(
                if (i == active) content else variant.copy(alpha = 0.55f),
                Offset(0f, y),
                Offset(w, y),
                strokeWidth = if (i == active) stroke * 1.25f else stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun PreviewBars(accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        val heights = floatArrayOf(0.35f, 0.6f, 0.85f, 0.6f, 0.35f)
        val bar = size.width / 9f
        heights.forEachIndexed { i, h ->
            val x = size.width * (0.18f + i * 0.16f)
            val bh = size.height * h * 0.5f
            drawLine(accent.copy(alpha = 0.9f), Offset(x, size.height * 0.5f - bh / 2f), Offset(x, size.height * 0.5f + bh / 2f), strokeWidth = bar * 0.55f, cap = StrokeCap.Round)
        }
    }
}

/** Short description of a background for menus: "Dark · AMOLED Black", "Gradient · 3 colours". */
internal fun NowPlayingBackground.summary(): String = when (type) {
    BackgroundType.ORIGINAL -> t("Original · follows the cover")
    BackgroundType.DARK -> t("Dark · ") + (DARK_SHADES.firstOrNull { it.argb == dark }?.name?.let { t(it) } ?: ColorMath.hex(dark))
    BackgroundType.WHITE -> t("White · ") + (LIGHT_SHADES.firstOrNull { it.argb == light }?.name?.let { t(it) } ?: ColorMath.hex(light))
    BackgroundType.SOLID -> t("Solid · ") + (SOLID_COLORS.firstOrNull { it.argb == solid }?.name?.let { t(it) } ?: ColorMath.hex(solid))
    BackgroundType.GRADIENT -> t("Gradient · ") + (GRADIENT_PRESETS.firstOrNull { it.colors == gradient }?.name?.let { t(it) } ?: t("{0} colours", gradient.size))
}
