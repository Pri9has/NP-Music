package com.resono.player.ui.player

import com.resono.player.i18n.t
import android.content.Context
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.artworkModel
import com.resono.player.ui.components.rememberArtworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// region Cover

/**
 * The plain or dynamic cover at [side], sliding on track changes and cross-fading
 * between kinds. With [premium] (Plain Cover + Lyrics) the plain cover is framed
 * and gently animated.
 */
@Composable
internal fun CoverArt(
    songId: Long,
    trackIndex: Int,
    dynamic: Boolean,
    premium: Boolean,
    isPlaying: Boolean,
    side: Dp,
    settings: AppSettings,
    glowColor: Color,
    spectrum: State<SpectrumFrame>?,
    tint: Color,
    /** Long-pressing the cover opens its edit menu (crop, replace, restore). */
    onLongPress: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val longPress by rememberUpdatedState(onLongPress)
    val kind = when {
        dynamic && spectrum != null -> CoverKind.DYNAMIC
        premium -> CoverKind.PREMIUM
        else -> CoverKind.PLAIN
    }
    Crossfade(
        targetState = kind,
        animationSpec = tween(320),
        label = "coverKind",
        modifier = if (onLongPress != null) {
            Modifier.pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    longPress?.invoke()
                })
            }
        } else {
            Modifier
        },
    ) { shown ->
        AnimatedContent(
            targetState = songId to trackIndex,
            contentKey = { it.first },
            transitionSpec = {
                val dir = if (targetState.second >= initialState.second) 1 else -1
                (slideInHorizontally(tween(320)) { it * dir / 3 } + fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.94f))
                    .togetherWith(slideOutHorizontally(tween(260)) { -it * dir / 3 } + fadeOut(tween(220)))
            },
            label = "artwork",
        ) { (id, _) ->
            val coverModifier = Modifier.size(side)
            when {
                shown == CoverKind.DYNAMIC && spectrum != null -> DynamicCover(
                    songId = id,
                    style = settings.coverStyle,
                    glowColor = glowColor,
                    frame = spectrum,
                    modifier = coverModifier,
                )
                shown == CoverKind.PREMIUM -> PremiumCover(songId = id, side = side, isPlaying = isPlaying, tint = tint)
                else -> {
                    val corner = minOf(28.dp, side * 0.09f)
                    ArtworkImage(
                        songId = id,
                        modifier = coverModifier
                            .aspectRatio(1f)
                            .shadow(24.dp, RoundedCornerShape(corner), ambientColor = tint, spotColor = tint),
                        shape = RoundedCornerShape(corner),
                        placeholderIconSize = minOf(96.dp, side * 0.3f),
                    )
                }
            }
        }
    }
}

private enum class CoverKind { PLAIN, DYNAMIC, PREMIUM }

/** One soft particle drifting around the cover. All values are fractions or rates, fixed per particle. */
private class Particle(
    val angle: Float,
    val radius: Float,
    val speed: Float,
    val size: Float,
    val alpha: Float,
    val twinkle: Float,
    val phase: Float,
    val color: Int,
)

private val PARTICLES: List<Particle> = Random(7).let { r ->
    List(22) {
        Particle(
            angle = r.nextFloat() * 2f * PI.toFloat(),
            radius = 0.56f + r.nextFloat() * 0.26f,
            speed = (0.03f + r.nextFloat() * 0.05f) * if (r.nextBoolean()) 1f else -1f,
            size = 1.1f + r.nextFloat() * 1.8f,
            alpha = 0.18f + r.nextFloat() * 0.34f,
            twinkle = 0.6f + r.nextFloat() * 1.2f,
            phase = r.nextFloat() * 2f * PI.toFloat(),
            color = r.nextInt(3),
        )
    }
}

private const val TWO_PI = 6.2831855f

/**
 * Plain Cover + Lyrics presentation: the complete artwork (never cropped or
 * stretched) in a thin passe-partout frame tinted from the cover's own colours,
 * with a soft ambient glow, drifting particles and a slow breathing motion.
 * Animation runs only while music plays and the screen is visible.
 */
@Composable
private fun PremiumCover(songId: Long, side: Dp, isPlaying: Boolean, tint: Color) {
    val palette = rememberArtworkPalette(songId)
    val first by animateColorAsState(palette.getOrNull(0) ?: tint, tween(800), label = "frameColor1")
    val second by animateColorAsState(palette.getOrNull(1) ?: lerp(tint, Color.White, 0.4f), tween(800), label = "frameColor2")
    val time = rememberAmbientTime(running = isPlaying)
    val mat = side * 0.04f
    val corner = minOf(26.dp, side * 0.085f)
    val outerCorner = corner + mat
    Box(
        Modifier
            .size(side)
            .graphicsLayer {
                val t = time.value
                val breathe = 1f + 0.012f * sin(t * TWO_PI / 6.5f)
                scaleX = breathe
                scaleY = breathe
                translationY = 3.dp.toPx() * sin(t * TWO_PI / 9f)
            }
            .drawBehind {
                val t = time.value
                val unit = size.minDimension
                // Ambient glow in the cover's main colour, breathing with the cover.
                val pulse = 0.85f + 0.15f * sin(t * TWO_PI / 6.5f)
                val glowRadius = unit * 0.92f
                drawCircle(
                    Brush.radialGradient(
                        0f to first.copy(alpha = 0.40f * pulse),
                        0.55f to first.copy(alpha = 0.14f * pulse),
                        1f to Color.Transparent,
                        center = center,
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = center,
                )
                // Particles slowly circling the frame (behind the artwork).
                PARTICLES.forEach { p ->
                    val a = p.angle + p.speed * t
                    val r = unit * p.radius
                    val wave = sin(t * p.twinkle + p.phase)
                    val x = center.x + r * cos(a)
                    val y = center.y + r * sin(a) * 0.78f - unit * 0.015f * wave
                    val c = when (p.color) {
                        0 -> first
                        1 -> second
                        else -> Color.White
                    }
                    drawCircle(c.copy(alpha = p.alpha * (0.55f + 0.45f * wave)), radius = p.size.dp.toPx(), center = Offset(x, y))
                }
                // Frame: a faint glassy mat with a fine gradient edge.
                val cr = CornerRadius(outerCorner.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.05f), cornerRadius = cr)
                drawRoundRect(first.copy(alpha = 0.10f), cornerRadius = cr)
                drawRoundRect(
                    Brush.linearGradient(listOf(second.copy(alpha = 0.9f), first.copy(alpha = 0.35f), second.copy(alpha = 0.9f)), Offset.Zero, Offset(size.width, size.height)),
                    cornerRadius = cr,
                    style = Stroke(1.4.dp.toPx()),
                )
            },
    ) {
        ArtworkImage(
            songId = songId,
            modifier = Modifier
                .fillMaxSize()
                .padding(mat)
                .shadow(18.dp, RoundedCornerShape(corner), ambientColor = first, spotColor = first),
            shape = RoundedCornerShape(corner),
            placeholderIconSize = minOf(96.dp, side * 0.3f),
        )
        Box(
            Modifier
                .fillMaxSize()
                .padding(mat)
                .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(corner)),
        )
    }
}

/** Seconds of animation time; advances only while [running] and the screen is resumed. */
@Composable
private fun rememberAmbientTime(running: Boolean): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val active = running && resumed
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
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

/**
 * The cover's colours softly spread across the top of the screen (a tiny copy of
 * the artwork stretched out, fading downwards), behind Plain Cover + Lyrics.
 */
@Composable
internal fun ArtworkBackdrop(songId: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val model = artworkModel(songId)
    var tiny by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(model) {
        val bitmap = loadArtworkBitmap(context, model)
        tiny = bitmap?.let { withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(it, 12, 12, true).asImageBitmap() } }
    }
    val strength = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) 0.35f else 0.55f
    Crossfade(targetState = tiny, animationSpec = tween(700), modifier = modifier, label = "backdrop") { image ->
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            if (image != null) {
                drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = strength, filterQuality = FilterQuality.Low)
                drawRect(
                    Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
}

// endregion

// region Display mode panel

/**
 * The Display Mode panel, reached by swiping horizontally on the cover/lyrics area.
 * Lists the five modes with the current one highlighted.
 */
@Composable
internal fun ModePanel(
    selected: NowPlayingMode?,
    topInset: Dp,
    bottomInset: Dp,
    onSelect: (NowPlayingMode) -> Unit,
    background: NowPlayingBackground? = null,
    tint: Color = Color.Unspecified,
    onOpenBackground: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = topInset + 8.dp, bottom = bottomInset + 8.dp)
            .selectableGroup(),
    ) {
        Text(t("Display mode"), style = MaterialTheme.typography.titleLarge)
        Text(
            t("Swipe back to return to the player"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        NowPlayingMode.entries.forEach { mode ->
            ModeOption(mode, selected = mode == selected, onClick = { onSelect(mode) })
            Spacer(Modifier.height(8.dp))
        }
        if (background != null && selected != null) {
            Spacer(Modifier.height(10.dp))
            BackgroundEntry(selected, background, tint, onOpenBackground)
        }
    }
}

/** Opens the background panel for the selected mode; shows what that mode uses now. */
@Composable
private fun BackgroundEntry(mode: NowPlayingMode, background: NowPlayingBackground, tint: Color, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.onSurface.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackgroundSwatch(background, if (tint.isSpecified) tint else scheme.primary, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t("Background"), style = MaterialTheme.typography.titleSmall)
            Text(
                t("{0} · for {1}", background.summary(), t(mode.label)),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        Icon(Icons.Rounded.Palette, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}

@Composable
private fun ModeOption(mode: NowPlayingMode, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val background by animateColorAsState(
        if (selected) scheme.primary.copy(alpha = 0.16f) else scheme.onSurface.copy(alpha = 0.05f),
        tween(220),
        label = "optionBg",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (selected) Modifier.border(1.dp, scheme.primary.copy(alpha = 0.55f), shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) scheme.primary.copy(alpha = 0.2f) else scheme.onSurface.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center,
        ) {
            ModeGlyph(mode, if (selected) scheme.primary else scheme.onSurfaceVariant, Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t(mode.label), style = MaterialTheme.typography.titleSmall)
            Text(t(mode.description), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (selected) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = t("Selected"), tint = scheme.primary)
        }
    }
}

/** Small drawn icons: a cover, the dynamic panels, cover + lyric lines, or lyric lines alone. */
@Composable
private fun ModeGlyph(mode: NowPlayingMode, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (mode) {
            NowPlayingMode.PLAIN_COVER -> glyphCover(color, top = h * 0.08f, side = w * 0.84f, dynamic = false)
            NowPlayingMode.DYNAMIC_COVER -> glyphCover(color, top = h * 0.08f, side = w * 0.84f, dynamic = true)
            NowPlayingMode.COVER_LYRICS -> {
                glyphCover(color, top = 0f, side = w * 0.56f, dynamic = false)
                glyphLines(color, listOf(h * 0.74f to 0.86f, h * 0.94f to 0.6f))
            }
            NowPlayingMode.DYNAMIC_LYRICS -> {
                glyphCover(color, top = 0f, side = w * 0.56f, dynamic = true)
                glyphLines(color, listOf(h * 0.74f to 0.86f, h * 0.94f to 0.6f))
            }
            NowPlayingMode.LYRICS_ONLY -> glyphLines(color, listOf(h * 0.2f to 0.92f, h * 0.5f to 0.64f, h * 0.8f to 0.8f))
        }
    }
}

private fun DrawScope.glyphCover(color: Color, top: Float, side: Float, dynamic: Boolean) {
    val left = (size.width - side) / 2f
    if (dynamic) {
        val heights = floatArrayOf(0.55f, 0.8f, 1f, 0.8f, 0.55f)
        val gap = side * 0.1f
        val bar = (side - gap * (heights.size - 1)) / heights.size
        heights.forEachIndexed { i, f ->
            val bh = side * f
            drawRoundRect(color, Offset(left + i * (bar + gap), top + (side - bh) / 2f), Size(bar, bh), CornerRadius(bar * 0.4f))
        }
    } else {
        drawRoundRect(color, Offset(left, top), Size(side, side), CornerRadius(side * 0.2f), style = Stroke(1.8.dp.toPx()))
        drawCircle(color, radius = side * 0.17f, center = Offset(size.width / 2f, top + side / 2f))
    }
}

private fun DrawScope.glyphLines(color: Color, lines: List<Pair<Float, Float>>) {
    val stroke = 1.9.dp.toPx()
    lines.forEach { (y, fraction) ->
        val length = size.width * fraction
        val x = (size.width - length) / 2f
        drawLine(color, Offset(x, y - stroke / 2f), Offset(x + length, y - stroke / 2f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

// endregion

// region Smart auto-hide

/** Whether the player interface is showing, driven by touches anywhere on the screen. */
@Stable
class AutoHideState internal constructor() {
    var visible by mutableStateOf(true)
        internal set

    /** One event per touch event: true while a finger is down. */
    internal val touches = MutableSharedFlow<Boolean>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Shows the interface and restarts the inactivity timer. */
    fun reveal() {
        touches.tryEmit(false)
    }
}

/**
 * While [enabled], the interface hides [delayMs] after the last touch is released
 * and shows again on the next touch. When disabled it simply stays visible.
 */
@Composable
internal fun rememberAutoHideState(enabled: Boolean, delayMs: Long = 2_000): AutoHideState {
    val state = remember { AutoHideState() }
    LaunchedEffect(enabled) {
        state.visible = true
        if (!enabled) return@LaunchedEffect
        state.touches.onStart { emit(false) }.collectLatest { pressed ->
            state.visible = true
            if (!pressed) {
                delay(delayMs)
                state.visible = false
            }
        }
    }
    return state
}

/**
 * Reports every touch on this element (and everything inside it) to [state] without
 * consuming it, so scrolling, swiping, seeking and buttons work exactly as before.
 */
internal fun Modifier.reportTouches(state: AutoHideState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            state.touches.tryEmit(event.changes.any { it.pressed })
        }
    }
}

/**
 * Fades and slides its content out and back in. Once fully hidden the content is
 * removed, so touches reach the lyrics underneath instead of invisible buttons;
 * because it floats over the lyrics, nothing else on screen moves.
 */
@Composable
internal fun AutoHideInterface(
    state: AutoHideState,
    modifier: Modifier = Modifier,
    /** 1 slides down while hiding (bottom elements), -1 slides up (the header). */
    slideFrom: Float = 1f,
    /** Drawn behind the content across the whole element; fades together with it. */
    scrim: (DrawScope.() -> Unit)? = null,
    /** Padding and other modifiers for the content inside the scrim. */
    contentModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val alpha by animateFloatAsState(
        if (state.visible) 1f else 0f,
        tween(if (state.visible) 260 else 520, easing = FastOutSlowInEasing),
        label = "interfaceAlpha",
    )
    if (state.visible || alpha > 0.01f) {
        Column(
            modifier
                .graphicsLayer {
                    this.alpha = alpha
                    translationY = (1f - alpha) * 14.dp.toPx() * slideFrom
                }
                .then(if (scrim != null) Modifier.drawBehind(scrim) else Modifier)
                .then(contentModifier),
            content = content,
        )
    }
}

/** True while TalkBack (touch exploration) is on; auto-hide is skipped then so controls stay reachable. */
@Composable
internal fun rememberTouchExplorationEnabled(context: Context): Boolean {
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var enabled by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}

// endregion
