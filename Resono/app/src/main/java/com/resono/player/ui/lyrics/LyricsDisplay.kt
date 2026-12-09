package com.resono.player.ui.lyrics

import android.graphics.Bitmap
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resono.player.data.artwork.Artwork
import com.resono.player.data.lyrics.LyricsTiming
import com.resono.player.domain.model.LyricLine
import com.resono.player.domain.model.LyricsAlign
import com.resono.player.domain.model.LyricsBackground
import com.resono.player.domain.model.LyricsDisplayStyle
import com.resono.player.domain.model.LyricsFont
import com.resono.player.domain.model.LyricsHighlight
import com.resono.player.domain.model.ColorMath
import com.resono.player.domain.model.LyricsSettings
import com.resono.player.domain.model.ParsedLyrics
import com.resono.player.ui.player.loadArtworkBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

/** Lyrics settings turned into concrete Compose values for the current theme. */
class ResolvedLyricsStyle(
    val settings: LyricsSettings,
    val family: FontFamily,
    val weight: FontWeight,
    val text: Color,
    val active: Color,
    val inactive: Color,
    val accent: Color,
) {
    val align: TextAlign = when (settings.align) {
        LyricsAlign.START -> TextAlign.Start
        LyricsAlign.CENTER -> TextAlign.Center
        LyricsAlign.END -> TextAlign.End
    }
    val horizontal: Alignment.Horizontal = when (settings.align) {
        LyricsAlign.START -> Alignment.Start
        LyricsAlign.CENTER -> Alignment.CenterHorizontally
        LyricsAlign.END -> Alignment.End
    }
    val origin: TransformOrigin = when (settings.align) {
        LyricsAlign.START -> TransformOrigin(0f, 0.5f)
        LyricsAlign.CENTER -> TransformOrigin.Center
        LyricsAlign.END -> TransformOrigin(1f, 0.5f)
    }
    val highlight: LyricsHighlight get() = settings.highlight

    /** Glow strength for a highlighted element under the GLOW highlight effect. */
    fun highlightGlow(highlighted: Boolean): Float = if (highlighted && highlight == LyricsHighlight.GLOW) 1f else 0f

    /** Milliseconds for an animation, scaled by the user's animation speed. */
    fun duration(baseMs: Int): Int = (baseMs / settings.animationSpeed.coerceIn(0.25f, 4f)).toInt()

    /** [glow] is a 0–1 strength, scaled by the user's glow intensity (0 = no glow). */
    fun textStyle(scale: Float = 1f, color: Color, glow: Float = 0f, bolder: Boolean = false): TextStyle {
        val size = settings.sizeSp * scale
        val g = (glow * settings.glowIntensity).coerceIn(0f, 1.5f)
        return TextStyle(
            fontFamily = family,
            fontWeight = if (bolder) FontWeight(maxOf(weight.weight, 700)) else weight,
            fontSize = size.sp,
            lineHeight = (size * 1.22f).sp,
            textAlign = align,
            color = color,
            shadow = if (g > 0.01f) Shadow(color.copy(alpha = (0.35f + 0.6f * g).coerceAtMost(1f)), Offset.Zero, blurRadius = size * (0.3f + 1.1f * g)) else null,
        )
    }

    /** Gap between lyric lines, from the line-spacing setting. */
    val lineGap get() = (settings.sizeSp * (settings.lineSpacing - 0.85f)).coerceAtLeast(2f).dp
}

@Composable
fun rememberResolvedStyle(settings: LyricsSettings): ResolvedLyricsStyle {
    val scheme = MaterialTheme.colorScheme
    val backgroundArgb = scheme.background.toArgb().toLong() and 0xFFFFFFFFL
    // Automatic colours already follow the background; a fixed colour the user picked is
    // nudged only if it would almost vanish on it (say, white lyrics on a white background).
    fun color(value: Long, minContrast: Double): Color = when (value) {
        LyricsSettings.COLOR_ACCENT -> scheme.primary
        LyricsSettings.COLOR_AUTO -> scheme.onBackground
        LyricsSettings.COLOR_AUTO_DIM -> scheme.onBackground.copy(alpha = 0.4f)
        else -> {
            val picked = Color(value)
            val fixed = ColorMath.ensureContrast(picked.toArgb().toLong() or 0xFF000000L, backgroundArgb or 0xFF000000L, minContrast)
            Color(fixed).copy(alpha = picked.alpha)
        }
    }
    val family = remember(settings.font) {
        when (settings.font) {
            LyricsFont.DEFAULT -> FontFamily.Default
            LyricsFont.SERIF -> FontFamily.Serif
            LyricsFont.MONOSPACE -> FontFamily.Monospace
            LyricsFont.CURSIVE -> FontFamily.Cursive
            LyricsFont.CONDENSED -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
            LyricsFont.CASUAL -> FontFamily(Typeface.create("casual", Typeface.NORMAL))
        }
    }
    return ResolvedLyricsStyle(
        settings = settings,
        family = family,
        weight = FontWeight(settings.weight.value),
        text = color(settings.textColor, 3.0),
        active = color(settings.activeColor, 3.0),
        inactive = color(settings.inactiveColor, 1.8),
        accent = scheme.primary,
    )
}

/**
 * Frame-accurate playback position while this is composed. Reads every display
 * frame while playing and only four times a second while paused, to save battery.
 */
@Composable
fun rememberLivePosition(isPlaying: Boolean, read: () -> Long): State<Long> {
    val state = remember { mutableLongStateOf(read()) }
    val reader by rememberUpdatedState(read)
    val playing by rememberUpdatedState(isPlaying)
    LaunchedEffect(Unit) {
        while (true) {
            if (playing) {
                withFrameNanos { state.longValue = reader() }
            } else {
                state.longValue = reader()
                delay(250)
            }
        }
    }
    return state
}

/**
 * Renders lyrics in the user's chosen style. [position] is the playback position
 * with the song's timing offset already applied.
 */
@Composable
fun LyricsDisplay(
    lyrics: ParsedLyrics,
    settings: LyricsSettings,
    position: State<Long>,
    modifier: Modifier = Modifier,
    artworkSongId: Long? = null,
    artworkVersion: Long = 0L,
    /** Loudness of the music (0–1) for Neon Pulse, from the real-time analyser; null when not running. */
    loudness: State<Float>? = null,
    /**
     * Height at the bottom of this area that the player interface may cover. The
     * current line is kept above it, so lyrics never move when the interface hides.
     */
    bottomInset: Dp = 0.dp,
    onLineClick: ((LyricLine) -> Unit)? = null,
) {
    val style = rememberResolvedStyle(settings)
    Box(modifier) {
        LyricsBackgroundLayer(settings.background, artworkSongId, artworkVersion, style, Modifier.matchParentSize())
        when {
            !lyrics.synced -> PlainLyrics(lyrics, style, bottomInset)
            settings.style == LyricsDisplayStyle.SOCIAL -> SocialLyrics(lyrics, style, position, bottomInset)
            settings.style == LyricsDisplayStyle.CINEMATIC -> CinematicLyrics(lyrics, style, position, bottomInset)
            settings.style == LyricsDisplayStyle.ZOOM -> ZoomLyrics(lyrics, style, position, bottomInset)
            else -> ScrollingLyrics(lyrics, style, position, kind = settings.style, loudness = loudness, bottomInset = bottomInset, onLineClick = onLineClick)
        }
    }
}

// region Background

@Composable
private fun LyricsBackgroundLayer(background: LyricsBackground, songId: Long?, version: Long, style: ResolvedLyricsStyle, modifier: Modifier) {
    val shape = RoundedCornerShape(24.dp)
    when (background) {
        LyricsBackground.NONE -> Unit
        LyricsBackground.DIM -> Box(modifier.background(Color.Black.copy(alpha = 0.38f), shape))
        LyricsBackground.GRADIENT -> Box(
            modifier.background(
                Brush.verticalGradient(listOf(style.accent.copy(alpha = 0.30f), Color.Transparent, style.accent.copy(alpha = 0.18f))),
                shape,
            ),
        )
        LyricsBackground.ARTWORK -> ArtworkBlur(songId, version, modifier.clip(shape))
    }
}

/** The cover's colours softly stretched behind the lyrics (a tiny bitmap scaled up), darkened for contrast. */
@Composable
private fun ArtworkBlur(songId: Long?, version: Long, modifier: Modifier) {
    val context = LocalContext.current
    var tiny by remember(songId, version) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(songId, version) {
        if (songId == null || songId < 0) return@LaunchedEffect
        val bitmap = loadArtworkBitmap(context, Artwork(songId, version)) ?: return@LaunchedEffect
        tiny = withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(bitmap, 10, 10, true).asImageBitmap() }
    }
    Canvas(modifier) {
        tiny?.let {
            drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
        }
        drawRect(Color.Black.copy(alpha = 0.45f))
    }
}

// endregion

/** Softly fades lyrics out at the top and bottom edges instead of cutting them off. */
private fun Modifier.fadingEdges(top: Float = 0.06f, bottom: Float = 0.12f): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, top to Color.Black, 1f - bottom to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }

// region Plain (unsynced)

@Composable
private fun PlainLyrics(lyrics: ParsedLyrics, style: ResolvedLyricsStyle, bottomInset: Dp) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .fadingEdges(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 24.dp + bottomInset),
        horizontalAlignment = style.horizontal,
    ) {
        itemsIndexed(lyrics.lines) { _, line ->
            Text(
                line.text,
                style = style.textStyle(scale = 0.8f, color = style.text),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = style.lineGap / 2),
            )
        }
    }
}

// endregion

// region Smooth scroll & karaoke

@Composable
private fun ScrollingLyrics(
    lyrics: ParsedLyrics,
    style: ResolvedLyricsStyle,
    position: State<Long>,
    kind: LyricsDisplayStyle,
    loudness: State<Float>?,
    bottomInset: Dp,
    onLineClick: ((LyricLine) -> Unit)?,
) {
    val active by remember(lyrics) { derivedStateOf { lyrics.indexAt(position.value) } }
    val listState = rememberLazyListState()
    val dragging by listState.interactionSource.collectIsDraggedAsState()
    // Auto-scroll pauses while the user scrolls and for 3 s afterwards.
    var lastUserScroll by remember { mutableLongStateOf(0L) }
    var userHasScrolled by remember { mutableStateOf(false) }
    LaunchedEffect(dragging) {
        if (dragging) userHasScrolled = true else if (userHasScrolled) lastUserScroll = SystemClock.uptimeMillis()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The current line sits in the upper third of the part not covered by the player interface.
        val visible = (maxHeight - bottomInset).coerceAtLeast(maxHeight * 0.2f)
        val topPad = visible * 0.3f
        val bottomPad = maxHeight * 0.6f
        LaunchedEffect(active, lyrics) {
            if (active < 0 || dragging || SystemClock.uptimeMillis() - lastUserScroll < 3_000) return@LaunchedEffect
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active }
            if (info != null) {
                listState.animateScrollBy(info.offset.toFloat(), tween(style.duration(520), easing = FastOutSlowInEasing))
            } else {
                listState.scrollToItem(active)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdges(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = topPad, bottom = bottomPad),
        ) {
            itemsIndexed(lyrics.lines) { index, line ->
                LyricLineItem(
                    line = line,
                    distance = if (active < 0) index + 1 else index - active,
                    lineEndMs = lyrics.endOf(index),
                    kind = kind,
                    style = style,
                    position = position,
                    loudness = loudness,
                    onClick = onLineClick?.let { click -> { click(line) } },
                )
            }
        }
    }
}

@Composable
private fun LyricLineItem(
    line: LyricLine,
    /** Lines from the current one: 0 = current, negative = already sung. */
    distance: Int,
    lineEndMs: Long,
    kind: LyricsDisplayStyle,
    style: ResolvedLyricsStyle,
    position: State<Long>,
    loudness: State<Float>?,
    onClick: (() -> Unit)?,
) {
    val isActive = distance == 0
    val ms = style.duration(320)
    val color by animateColorAsState(if (isActive) style.active else style.inactive, tween(ms), label = "lineColor")
    val scale by animateFloatAsState(
        if (isActive || style.highlight != LyricsHighlight.SCALE) 1f else 0.88f,
        tween(ms),
        label = "lineScale",
    )
    val pill by animateFloatAsState(if (isActive && style.highlight == LyricsHighlight.PILL) 1f else 0f, tween(ms), label = "pill")
    // Smooth Focus fades lines with distance; Typewriter keeps lines still to come faint.
    val targetAlpha = when (kind) {
        LyricsDisplayStyle.SMOOTH_SCROLL -> if (isActive) 1f else (1f - 0.2f * abs(distance)).coerceAtLeast(0.22f)
        LyricsDisplayStyle.TYPEWRITER -> if (distance > 0) 0.2f else 1f
        else -> 1f
    }
    val alpha by animateFloatAsState(targetAlpha, tween(style.duration(420)), label = "lineAlpha")

    val text: AnnotatedString = when {
        isActive && kind == LyricsDisplayStyle.KARAOKE && line.words.size > 1 -> karaokeText(line, lineEndMs, style, position)
        isActive && kind == LyricsDisplayStyle.TYPEWRITER && line.text.isNotBlank() -> typewriterText(line, lineEndMs, style, position)
        else -> AnnotatedString(line.text.ifBlank { "♪" })
    }
    val textStyle = if (isActive && kind == LyricsDisplayStyle.NEON) {
        style.textStyle(color = color, glow = neonGlow(line, style, position, loudness))
    } else {
        style.textStyle(color = color, glow = style.highlightGlow(isActive))
    }
    Text(
        text,
        style = textStyle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = style.lineGap / 2)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                transformOrigin = style.origin
            }
            .background(style.accent.copy(alpha = 0.18f * pill), RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = if (style.highlight == LyricsHighlight.PILL) 10.dp else 0.dp, vertical = 4.dp),
    )
}

/**
 * Word-level karaoke from enhanced-LRC word timestamps: sung words take the active
 * colour, and the word being sung blends in over its own duration (from its start
 * to the next word's start, both taken from the lyrics).
 */
@Composable
private fun karaokeText(line: LyricLine, lineEndMs: Long, style: ResolvedLyricsStyle, position: State<Long>): AnnotatedString {
    // (word being sung, fill step 0–12): quantised so this recomposes ~12 times per word, not every frame.
    val state by remember(line, lineEndMs) {
        derivedStateOf {
            val pos = position.value
            val sung = line.words.indexOfLast { it.startMs <= pos }
            val progress = if (sung < 0) 0f else {
                val start = line.words[sung].startMs
                val end = line.words.getOrNull(sung + 1)?.startMs ?: lineEndMs
                ((pos - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
            }
            sung to (progress * 12).toInt()
        }
    }
    val (sung, step) = state
    return remember(line, sung, step, style.active, style.inactive) {
        buildAnnotatedString {
            line.words.forEachIndexed { i, word ->
                val c = when {
                    i < sung -> style.active
                    i == sung -> lerp(style.inactive, style.active, 0.35f + 0.65f * step / 12f)
                    else -> style.inactive
                }
                withStyle(SpanStyle(color = c)) {
                    append(word.text)
                    if (!word.text.endsWith(' ') && i < line.words.lastIndex) append(' ')
                }
            }
        }
    }
}

/**
 * Typewriter: the current line is revealed character by character. With word
 * timestamps each word is typed during its own slot; otherwise the line types out
 * from its start over a short time based on its length. Unrevealed characters are
 * kept (transparent) so the line never re-wraps while typing.
 */
@Composable
private fun typewriterText(line: LyricLine, lineEndMs: Long, style: ResolvedLyricsStyle, position: State<Long>): AnnotatedString {
    val text = line.text
    val speed = style.settings.animationSpeed
    // (characters revealed, cursor visible): recomposes only when one of them changes.
    val state by remember(line, lineEndMs, speed) {
        derivedStateOf {
            val pos = position.value
            val revealed = LyricsTiming.typedCount(line, lineEndMs, pos, speed)
            revealed to (revealed < text.length || (pos / 530) % 2 == 0L)
        }
    }
    val (revealed, cursorOn) = state
    return remember(text, revealed, cursorOn, style.active) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = style.active)) { append(text, 0, revealed) }
            withStyle(SpanStyle(color = if (cursorOn) style.active else Color.Transparent)) { append('▍') }
            withStyle(SpanStyle(color = Color.Transparent)) { append(text, revealed, text.length) }
        }
    }
}

/**
 * Neon Pulse glow strength. The pulse comes from the music: the analyser's loudness
 * when it is running, and in any case a flash at each word (or line) start taken
 * from the lyrics' own timestamps.
 */
@Composable
private fun neonGlow(line: LyricLine, style: ResolvedLyricsStyle, position: State<Long>, loudness: State<Float>?): Float {
    val decayMs = 380f / style.settings.animationSpeed.coerceIn(0.25f, 4f)
    val glow by remember(line, decayMs, loudness) {
        derivedStateOf {
            val pos = position.value
            val onset = line.words.lastOrNull { it.startMs <= pos }?.startMs ?: line.startMs
            val flash = exp(-((pos - onset).coerceAtLeast(0)) / decayMs)
            val level = loudness?.value ?: 0f
            // Quantised to 1/32 steps to avoid redundant redraws.
            ((0.75f + 0.75f * max(flash, level)) * 32).toInt() / 32f
        }
    }
    return glow
}

// endregion

// region Social

@Composable
private fun SocialLyrics(lyrics: ParsedLyrics, style: ResolvedLyricsStyle, position: State<Long>, bottomInset: Dp) {
    val active by remember(lyrics) { derivedStateOf { lyrics.indexAt(position.value) } }
    val d = style.duration(380)
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = style.horizontal,
    ) {
        AnimatedContent(
            targetState = active,
            transitionSpec = {
                (fadeIn(tween(d)) + slideInVertically(tween(d)) { it / 3 } + scaleIn(tween(d), initialScale = 0.9f))
                    .togetherWith(fadeOut(tween(d / 2)) + slideOutVertically(tween(d / 2)) { -it / 4 })
            },
            contentAlignment = Alignment.Center,
            label = "socialLine",
        ) { index ->
            val line = lyrics.lines.getOrNull(index)
            if (line == null || line.text.isBlank()) {
                Text("♪", style = style.textStyle(scale = 1.2f, color = style.active), modifier = Modifier.fillMaxWidth())
            } else {
                SocialWords(line, style, position)
            }
        }
        Spacer(Modifier.height(20.dp))
        val next = lyrics.lines.getOrNull(active + 1)?.text?.takeIf { it.isNotBlank() }
        if (next != null) {
            Text(next, style = style.textStyle(scale = 0.62f, color = style.inactive), maxLines = 2, modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SocialWords(line: LyricLine, style: ResolvedLyricsStyle, position: State<Long>) {
    val timed = line.words.size > 1
    val words = remember(line) {
        if (timed) line.words.map { it.text.trim() } else line.text.split(' ').filter { it.isNotBlank() }
    }
    // With word timestamps words appear as they are sung. Without them they pop in
    // quickly as the line starts: a visual effect, not a claim about timing.
    var revealed by remember(line) { mutableIntStateOf(0) }
    if (!timed) {
        LaunchedEffect(line) {
            for (i in 1..words.size) {
                revealed = i
                delay(style.duration(70).toLong())
            }
        }
    }
    val current by remember(line) {
        derivedStateOf { if (timed) line.words.indexOfLast { it.startMs <= position.value } else -1 }
    }
    val d = style.duration(260)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, style.horizontal),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        words.forEachIndexed { i, word ->
            val visible = if (timed) i <= current else i < revealed
            val isCurrent = timed && i == current
            val alpha by animateFloatAsState(if (visible) 1f else if (timed) 0.3f else 0f, tween(d), label = "wordAlpha")
            val pop by animateFloatAsState(
                if (visible) 1f else 0.7f,
                spring(dampingRatio = 0.55f, stiffness = 420f * style.settings.animationSpeed),
                label = "wordPop",
            )
            val emphasis = if (isCurrent && style.highlight == LyricsHighlight.SCALE) 1.1f else 1f
            Text(
                word,
                style = style.textStyle(
                    scale = 1.2f,
                    color = if (visible) style.active else style.inactive,
                    glow = style.highlightGlow(isCurrent),
                    bolder = true,
                ),
                modifier = Modifier
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = pop * emphasis
                        scaleY = pop * emphasis
                        translationY = (1f - pop) * 28f
                    }
                    .background(
                        if (isCurrent && style.highlight == LyricsHighlight.PILL) style.accent.copy(alpha = 0.35f) else Color.Transparent,
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = if (style.highlight == LyricsHighlight.PILL) 4.dp else 0.dp),
            )
        }
    }
}

// endregion

// region Cinematic

@Composable
private fun CinematicLyrics(lyrics: ParsedLyrics, style: ResolvedLyricsStyle, position: State<Long>, bottomInset: Dp) {
    val active by remember(lyrics) { derivedStateOf { lyrics.indexAt(position.value) } }
    val d = style.duration(700)
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = style.horizontal,
    ) {
        AnimatedContent(
            targetState = active,
            transitionSpec = {
                (fadeIn(tween(d)) + scaleIn(tween(d, easing = FastOutSlowInEasing), initialScale = 0.94f))
                    .togetherWith(fadeOut(tween((d * 0.7f).toInt())))
            },
            contentAlignment = Alignment.Center,
            label = "cinematicLine",
        ) { index ->
            val text = lyrics.lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() } ?: "♪"
            Text(
                text,
                style = style.textStyle(scale = 1.45f, color = style.active, glow = style.highlightGlow(true)),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(28.dp))
        val next = lyrics.lines.getOrNull(active + 1)?.text?.takeIf { it.isNotBlank() }
        Text(
            next ?: "",
            style = style.textStyle(scale = 0.7f, color = style.inactive),
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// endregion

// region Zoom Motion

/**
 * One centred line at a time. When the playback position reaches a new line it
 * zooms in while the previous line zooms out and fades away. Durations come from
 * the Zoom Motion settings (transition time, zoom-in and zoom-out speed).
 */
@Composable
private fun ZoomLyrics(lyrics: ParsedLyrics, style: ResolvedLyricsStyle, position: State<Long>, bottomInset: Dp) {
    val active by remember(lyrics) { derivedStateOf { lyrics.indexAt(position.value) } }
    val s = style.settings
    val base = s.zoomTransitionMs.coerceIn(150, 3_000)
    val enterMs = (base / s.zoomInSpeed.coerceIn(0.25f, 4f)).toInt()
    val exitMs = (base / s.zoomOutSpeed.coerceIn(0.25f, 4f)).toInt()
    Box(
        Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, bottom = bottomInset),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = active,
            transitionSpec = {
                (fadeIn(tween(enterMs, easing = LinearOutSlowInEasing)) + scaleIn(tween(enterMs, easing = FastOutSlowInEasing), initialScale = 0.55f))
                    .togetherWith(fadeOut(tween(exitMs, easing = FastOutLinearInEasing)) + scaleOut(tween(exitMs, easing = FastOutLinearInEasing), targetScale = 1.6f))
                    .using(SizeTransform(clip = false))
            },
            contentAlignment = Alignment.Center,
            label = "zoomLine",
        ) { index ->
            val text = lyrics.lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() } ?: "♪"
            Text(
                text,
                style = style.textStyle(scale = 1.25f, color = style.active, glow = 0.8f).copy(textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// endregion
