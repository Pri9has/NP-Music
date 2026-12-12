package com.resono.player.ui.player

import com.resono.player.domain.model.DisplayKind
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.derivedStateOf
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
import com.resono.player.domain.model.FrameStyle
import com.resono.player.domain.model.RoundStyle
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
 * The cover at [side]: plain, dynamic, in a frame design ([frame]) or in a round design
 * ([round]), sliding on track changes and cross-fading between kinds. Frame and round
 * designs are animated while music plays; [room] is how far their glows may reach.
 */
@Composable
internal fun CoverArt(
    songId: Long,
    trackIndex: Int,
    dynamic: Boolean,
    frame: FrameStyle?,
    round: RoundStyle?,
    isPlaying: Boolean,
    side: Dp,
    settings: AppSettings,
    glowColor: Color,
    spectrum: State<SpectrumFrame>?,
    tint: Color,
    room: DesignRoom = DesignRoom.NONE,
    /** A glow in the cover's colour around frames (with the Original background). */
    ambient: Boolean = false,
    title: String = "",
    level: State<Float>? = null,
    progress: () -> Float = { 0f },
    /** Long-pressing the cover opens its edit menu (crop, replace, restore). */
    onLongPress: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val longPress by rememberUpdatedState(onLongPress)
    val kind = when {
        dynamic && spectrum != null -> CoverKind.DYNAMIC
        round != null -> CoverKind.ROUND
        frame != null -> CoverKind.FRAMED
        else -> CoverKind.PLAIN
    }
    val time = rememberAmbientTime(running = isPlaying && (kind == CoverKind.FRAMED || kind == CoverKind.ROUND))
    val beat = level ?: ZERO_STATE
    val bands = remember(spectrum) { spectrum?.let { frame -> derivedStateOf { frame.value.levels } } }
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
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
            val placeholder = minOf(96.dp, side * 0.3f)
            when {
                shown == CoverKind.DYNAMIC && spectrum != null -> DynamicCover(
                    songId = id,
                    style = settings.coverStyle,
                    glowColor = glowColor,
                    frame = spectrum,
                    modifier = coverModifier,
                )
                shown == CoverKind.FRAMED && frame != null -> {
                    val colors = rememberDesignColors(id, tint, ink, accent)
                    FramedCover(
                        style = frame,
                        side = side,
                        time = time,
                        level = beat,
                        colors = colors,
                        room = room,
                        ambient = ambient,
                        title = title,
                        art = { modifier, shape ->
                            val shadow = frame == FrameStyle.GLASS || frame == FrameStyle.NEON || frame == FrameStyle.AURORA
                            ArtworkImage(
                                songId = id,
                                modifier = if (shadow) modifier.shadow(16.dp, shape, ambientColor = colors.first, spotColor = colors.first) else modifier,
                                shape = shape,
                                placeholderIconSize = placeholder,
                            )
                        },
                    )
                }
                shown == CoverKind.ROUND && round != null -> {
                    val colors = rememberDesignColors(id, tint, ink, accent)
                    RoundArtwork(
                        style = round,
                        side = side,
                        isPlaying = isPlaying,
                        time = time,
                        level = beat,
                        bands = bands,
                        progress = progress,
                        colors = colors,
                        room = room,
                        art = { modifier, shape -> ArtworkImage(songId = id, modifier = modifier, shape = shape, placeholderIconSize = placeholder * 0.6f) },
                    )
                }
                else -> {
                    val corner = minOf(28.dp, side * 0.09f)
                    ArtworkImage(
                        songId = id,
                        modifier = coverModifier
                            .aspectRatio(1f)
                            .shadow(24.dp, RoundedCornerShape(corner), ambientColor = tint, spotColor = tint),
                        shape = RoundedCornerShape(corner),
                        placeholderIconSize = placeholder,
                    )
                }
            }
        }
    }
}

private enum class CoverKind { PLAIN, DYNAMIC, FRAMED, ROUND }

/** The cover's three main colours (animated between songs), the text colour and the accent. */
@Composable
internal fun rememberDesignColors(songId: Long, tint: Color, ink: Color, accent: Color): DesignColors {
    val palette = rememberArtworkPalette(songId)
    val first by animateColorAsState(palette.getOrNull(0) ?: tint, tween(800), label = "designColor1")
    val second by animateColorAsState(palette.getOrNull(1) ?: lerp(tint, Color.White, 0.4f), tween(800), label = "designColor2")
    val third by animateColorAsState(palette.getOrNull(2) ?: lerp(tint, accent, 0.5f), tween(800), label = "designColor3")
    return remember(first, second, third, ink, accent) { DesignColors(first, second, third, ink, accent) }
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
 * The Display Mode panel, reached by swiping horizontally on the cover/lyrics area. Four
 * choices: Plain Cover, Dynamic Cover, Round Artwork and Lyrics Only. The selected cover
 * choice has a tick to show lyrics below it. Done (or swiping back) returns to the player.
 */
@Composable
internal fun ModePanel(
    selected: NowPlayingMode?,
    topInset: Dp,
    bottomInset: Dp,
    onSelect: (NowPlayingMode) -> Unit,
    onDone: () -> Unit = {},
    background: NowPlayingBackground? = null,
    tint: Color = Color.Unspecified,
    onOpenBackground: () -> Unit = {},
    frameStyle: FrameStyle = FrameStyle.GLASS,
    roundStyle: RoundStyle = RoundStyle.TURNTABLE,
    designColors: DesignColors? = null,
    onFrameStyle: (FrameStyle) -> Unit = {},
    onRoundStyle: (RoundStyle) -> Unit = {},
) {
    val withLyrics = selected?.showsLyrics == true && selected?.kind?.canAddLyrics == true
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = topInset + 8.dp, bottom = bottomInset + 8.dp)
            .selectableGroup(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t("Display mode"), style = MaterialTheme.typography.titleLarge)
                Text(
                    t("Swipe back to return to the player"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onDone) { Text(t("Done")) }
        }
        Spacer(Modifier.height(14.dp))
        DisplayKind.entries.forEach { kind ->
            KindOption(
                kind = kind,
                selected = selected?.kind == kind,
                withLyrics = withLyrics,
                // A new choice keeps the lyrics as they are (off when coming from Lyrics Only).
                onClick = { if (selected?.kind != kind) onSelect(kind.mode(withLyrics)) },
                onLyrics = { on -> onSelect(kind.mode(on)) },
            )
            Spacer(Modifier.height(8.dp))
        }
        if (background != null && selected != null) {
            Spacer(Modifier.height(10.dp))
            BackgroundEntry(selected.kind, background, tint, onOpenBackground)
        }
        if (designColors != null && selected != null && (selected.framed || selected.round)) {
            Spacer(Modifier.height(18.dp))
            Text(
                if (selected.round) t("Round design") else t("Frame design"),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(10.dp))
            if (selected.round) {
                RoundDesignPicker(roundStyle, designColors, onRoundStyle)
            } else {
                FrameDesignPicker(frameStyle, designColors, onFrameStyle)
            }
        }
    }
}

/** Opens the background panel for the selected kind; shows what it uses now. */
@Composable
private fun BackgroundEntry(kind: DisplayKind, background: NowPlayingBackground, tint: Color, onClick: () -> Unit) {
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
                t("{0} · for {1}", background.summary(), t(kind.label)),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        Icon(Icons.Rounded.Palette, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}

/** One of the four choices; the selected cover choice shows the "Show lyrics" tick. */
@Composable
private fun KindOption(kind: DisplayKind, selected: Boolean, withLyrics: Boolean, onClick: () -> Unit, onLyrics: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val background by animateColorAsState(
        if (selected) scheme.primary.copy(alpha = 0.16f) else scheme.onSurface.copy(alpha = 0.05f),
        tween(220),
        label = "optionBg",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (selected) Modifier.border(1.dp, scheme.primary.copy(alpha = 0.55f), shape) else Modifier),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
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
                KindGlyph(kind, lyrics = selected && withLyrics, if (selected) scheme.primary else scheme.onSurfaceVariant, Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t(kind.label), style = MaterialTheme.typography.titleSmall)
                Text(t(kind.description), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = t("Selected"), tint = scheme.primary)
            }
        }
        AnimatedVisibility(visible = selected && kind.canAddLyrics) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = withLyrics, role = Role.Checkbox, onValueChange = onLyrics)
                    .padding(start = 72.dp, end = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = withLyrics, onCheckedChange = null)
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(t("Show lyrics"), style = MaterialTheme.typography.bodyMedium)
                    Text(t("Synced lyrics below the artwork"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Small drawn icons: a cover, the dynamic panels, a round record, or lyric lines; with lyric lines below when on. */
@Composable
private fun KindGlyph(kind: DisplayKind, lyrics: Boolean, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val side = if (lyrics) w * 0.56f else w * 0.84f
        val top = if (lyrics) 0f else h * 0.08f
        when (kind) {
            DisplayKind.PLAIN -> glyphCover(color, top = top, side = side, dynamic = false)
            DisplayKind.DYNAMIC -> glyphCover(color, top = top, side = side, dynamic = true)
            DisplayKind.ROUND -> {
                val r = side / 2f
                val c = Offset(w / 2f, top + r)
                drawCircle(color, r, c, style = Stroke(1.8.dp.toPx()))
                drawCircle(color, r * 0.32f, c)
            }
            DisplayKind.LYRICS -> glyphLines(color, listOf(h * 0.2f to 0.92f, h * 0.5f to 0.64f, h * 0.8f to 0.8f))
        }
        if (lyrics && kind.canAddLyrics) glyphLines(color, listOf(h * 0.74f to 0.86f, h * 0.94f to 0.6f))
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
