package com.resono.player.ui.components

import com.resono.player.i18n.t
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resono.player.domain.model.AlphabetIndex
import com.resono.player.domain.model.FastScrollMath
import kotlinx.coroutines.channels.Channel
import kotlin.math.roundToInt

private val RAIL_WIDTH = 22.dp
private val BAR_WIDTH = 18.dp
private val RAIL_PADDING = 6.dp
private val BAR_PADDING = 10.dp
private val THUMB_HEIGHT = 44.dp
private val BUBBLE_SIZE = 60.dp

/**
 * Jumps from the A–Z rail and the fast-scroll bar go through one conflated channel,
 * so a fast drag never queues up scrolls: only the latest position is applied.
 */
@Stable
private class ListJumper(val state: LazyListState) {
    val requests = Channel<Int>(Channel.CONFLATED)
    fun jumpTo(index: Int) {
        requests.trySend(index)
    }
}

@Composable
private fun rememberListJumper(state: LazyListState): ListJumper {
    val jumper = remember(state) { ListJumper(state) }
    LaunchedEffect(jumper) {
        for (index in jumper.requests) state.scrollToItem(index.coerceAtLeast(0))
    }
    return jumper
}

/** The letter shown large while scrubbing. [fromEnd] places it beside the fast-scroll bar. */
private data class Bubble(val label: String, val y: Float, val fromEnd: Boolean)

private class BubbleHolder {
    var value: Bubble? = null
}

/**
 * A song list with the dictionary-style A–Z rail on the left (hidden when [alphabet]
 * is null, i.e. the list isn't sorted by a name) and a slim fast-scroll bar on the
 * right. Each owns its own edge, consumes its own touches and feeds the same list
 * state, so they never fight each other, the list's own scrolling or the tab pager.
 * [headerCount] is the number of items before the first song.
 */
@Composable
fun IndexedSongList(
    state: LazyListState,
    alphabet: AlphabetIndex?,
    headerCount: Int,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    content: LazyListScope.() -> Unit,
) {
    val jumper = rememberListJumper(state)
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var bubble by remember { mutableStateOf<Bubble?>(null) }
    // Keeps the last letter on screen while the bubble fades out.
    val lastBubble = remember { BubbleHolder() }
    bubble?.let { lastBubble.value = it }

    BoxWithConstraints(modifier) {
        val railWidth = if (alphabet != null) RAIL_WIDTH else 0.dp
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railWidth, end = BAR_WIDTH),
            contentPadding = contentPadding,
            content = content,
        )

        if (alphabet != null) {
            AlphabetRail(
                alphabet = alphabet,
                state = state,
                headerCount = headerCount,
                onPick = { section, y ->
                    alphabet.targetFor(section)?.let { target ->
                        jumper.jumpTo(target + headerCount)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        bubble = Bubble(alphabet.sections[section].label, y, fromEnd = false)
                    }
                },
                onRelease = { bubble = null },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(railWidth)
                    .fillMaxHeight(),
            )
        }

        FastScrollBar(
            state = state,
            onScrub = { index, y ->
                jumper.jumpTo(index)
                val label = alphabet?.labelAt(index - headerCount)
                bubble = label?.let { Bubble(it, y, fromEnd = true) }
            },
            onRelease = { bubble = null },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(BAR_WIDTH)
                .fillMaxHeight(),
        )

        // The large letter beside the finger while scrubbing.
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        AnimatedVisibility(
            visible = bubble != null,
            enter = fadeIn(tween(90)) + scaleIn(tween(120), initialScale = 0.7f),
            exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.85f),
            modifier = Modifier.offset {
                val b = bubble ?: lastBubble.value
                val size = BUBBLE_SIZE.toPx()
                val x = if (b?.fromEnd == true) maxWidthPx - BAR_WIDTH.toPx() - 14.dp.toPx() - size else railWidth.toPx() + 14.dp.toPx()
                val y = ((b?.y ?: 0f) - size / 2f).coerceIn(0f, (maxHeightPx - size).coerceAtLeast(0f))
                IntOffset(x.roundToInt(), y.roundToInt())
            },
        ) {
            Box(
                Modifier
                    .size(BUBBLE_SIZE)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    (bubble ?: lastBubble.value)?.label.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/**
 * The vertical A–Z rail. Tap a letter to jump, or drag along it to scrub; letters
 * with no songs are dimmed and skipped. The section at the top of the list is
 * highlighted (or the one under the finger while dragging).
 */
@Composable
private fun AlphabetRail(
    alphabet: AlphabetIndex,
    state: LazyListState,
    headerCount: Int,
    onPick: (section: Int, y: Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val pick by rememberUpdatedState(onPick)
    val release by rememberUpdatedState(onRelease)
    var touched by remember { mutableIntStateOf(-1) }
    val visibleSection by remember(alphabet, headerCount) {
        derivedStateOf { alphabet.sectionAt((state.firstVisibleItemIndex - headerCount).coerceAtLeast(0)) }
    }
    val current = if (touched >= 0) touched else visibleSection
    val active by animateFloatAsState(if (touched >= 0) 1f else 0f, tween(180), label = "railActive")
    val count = alphabet.sections.size

    BoxWithConstraints(
        modifier
            .semantics { contentDescription = t("Alphabet index") }
            .pointerInput(alphabet) {
                val pad = RAIL_PADDING.toPx()
                fun entryAt(y: Float) = FastScrollMath.entryAt(y - pad, size.height - 2 * pad, count)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var last = -1
                    fun handle(y: Float) {
                        val entry = entryAt(y)
                        if (entry == last) return
                        last = entry
                        if (alphabet.sections[entry].enabled) {
                            touched = entry
                            pick(entry, y)
                        }
                    }
                    handle(down.position.y)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        handle(change.position.y)
                        change.consume()
                    }
                    touched = -1
                    release()
                }
            },
    ) {
        val entryHeight = (maxHeight - RAIL_PADDING * 2) / count.coerceAtLeast(1)
        val fontSize = with(density) { (entryHeight * 0.72f).toSp() }.value.coerceIn(6f, 11f).sp
        // A faint pill behind the rail while it's being touched.
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(scheme.onSurface.copy(alpha = 0.06f * active)),
        )
        Column(Modifier.fillMaxSize().padding(vertical = RAIL_PADDING)) {
            alphabet.sections.forEachIndexed { i, section ->
                val highlighted = i == current
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (highlighted) {
                        Box(
                            Modifier
                                .size(minOf(entryHeight + 2.dp, 18.dp))
                                .clip(CircleShape)
                                .background(scheme.primary.copy(alpha = 0.18f)),
                        )
                    }
                    Text(
                        section.label,
                        fontSize = fontSize,
                        lineHeight = fontSize,
                        fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            highlighted -> scheme.primary
                            section.enabled -> scheme.onSurfaceVariant
                            else -> scheme.onSurfaceVariant.copy(alpha = 0.28f)
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * A slim scroll indicator that is also a scrubber: tap anywhere on it to jump there,
 * or drag the thumb. It brightens while the list moves and is hidden when everything
 * fits on screen. The thumb is drawn from the list state in the draw phase, so
 * scrolling never recomposes the list.
 */
@Composable
private fun FastScrollBar(
    state: LazyListState,
    onScrub: (index: Int, y: Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier,
) {
    val canScroll by remember(state) { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    if (!canScroll) return
    val scheme = MaterialTheme.colorScheme
    val scrubTo by rememberUpdatedState(onScrub)
    val release by rememberUpdatedState(onRelease)
    var dragging by remember { mutableStateOf(false) }
    val emphasis by animateFloatAsState(
        if (dragging || state.isScrollInProgress) 1f else 0f,
        tween(if (dragging || state.isScrollInProgress) 120 else 700),
        label = "barEmphasis",
    )
    Canvas(
        modifier
            .semantics { contentDescription = t("Fast scroll") }
            .pointerInput(state) {
                val pad = BAR_PADDING.toPx()
                val thumb = THUMB_HEIGHT.toPx()
                fun scrub(y: Float) {
                    val travel = (size.height - 2 * pad - thumb).coerceAtLeast(1f)
                    val fraction = ((y - pad - thumb / 2f) / travel).coerceIn(0f, 1f)
                    val info = state.layoutInfo
                    val index = FastScrollMath.indexFor(fraction, info.totalItemsCount, state.visibleCountEstimate())
                    scrubTo(index, y)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    dragging = true
                    scrub(down.position.y)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        scrub(change.position.y)
                        change.consume()
                    }
                    dragging = false
                    release()
                }
            },
    ) {
        val pad = BAR_PADDING.toPx()
        val thumb = THUMB_HEIGHT.toPx()
        val x = size.width - 7.dp.toPx()
        drawLine(
            scheme.onSurface.copy(alpha = 0.08f + 0.08f * emphasis),
            Offset(x, pad),
            Offset(x, size.height - pad),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val info = state.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull()
        val fraction = FastScrollMath.fraction(
            firstIndex = state.firstVisibleItemIndex,
            firstOffsetPx = state.firstVisibleItemScrollOffset,
            itemSizePx = first?.size ?: 0,
            totalCount = info.totalItemsCount,
            visibleCount = state.visibleCountEstimate(),
        )
        val top = pad + fraction * (size.height - 2 * pad - thumb)
        val w = (4f + 2f * emphasis).dp.toPx()
        drawRoundRect(
            scheme.primary.copy(alpha = 0.5f + 0.5f * emphasis),
            topLeft = Offset(x - w / 2f, top),
            size = Size(w, thumb),
            cornerRadius = CornerRadius(w / 2f),
        )
    }
}

/** How many items fit in the viewport, from the average height of those on screen. */
private fun LazyListState.visibleCountEstimate(): Int {
    val info = layoutInfo
    val items = info.visibleItemsInfo
    if (items.isEmpty()) return 0
    val average = items.sumOf { it.size } / items.size.toFloat()
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    return if (average > 0f) (viewport / average).toInt().coerceAtLeast(1) else items.size
}
