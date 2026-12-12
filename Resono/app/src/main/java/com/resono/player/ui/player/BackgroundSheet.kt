package com.resono.player.ui.player

import com.resono.player.i18n.t
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.domain.model.BackgroundType
import com.resono.player.domain.model.ColorMath
import com.resono.player.domain.model.DARK_SHADES
import com.resono.player.domain.model.GRADIENT_PRESETS
import com.resono.player.domain.model.GradientDirection
import com.resono.player.domain.model.GradientPreset
import com.resono.player.domain.model.GradientStyle
import com.resono.player.domain.model.LIGHT_SHADES
import com.resono.player.domain.model.NamedColor
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.DisplayKind
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.domain.model.SOLID_COLORS
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The background panel: pick Original, Dark, White, Solid or Gradient for each display
 * mode separately, with a live preview. Changes show at once ([onPreview] lets the
 * player behind the sheet follow along) and are saved automatically.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BackgroundSheet(
    initialMode: NowPlayingMode,
    songId: Long?,
    tint: Color,
    onDismiss: () -> Unit,
    onPreview: (DisplayKind, NowPlayingBackground) -> Unit = { _, _ -> },
) {
    val container = LocalContext.current.appContainer
    val saved by container.settings.backgrounds.collectAsStateWithLifecycle(initialValue = null)
    // Edits per display kind (with or without lyrics share one); anything not edited shows what is saved.
    val drafts = remember { mutableStateMapOf<DisplayKind, NowPlayingBackground>() }
    var kind by remember { mutableStateOf(initialMode.kind) }
    val draft = drafts[kind] ?: DisplayKind.background(kind, saved)
    val preview by rememberUpdatedState(onPreview)
    // The preview shows the kind as it would be used: with lyrics if they are on now.
    val previewMode = if (kind == initialMode.kind) initialMode else kind.mode(withLyrics = initialMode.showsLyrics)

    fun update(background: NowPlayingBackground) {
        drafts[kind] = background
        preview(kind, background)
    }

    // Save shortly after the last change (a dragged colour doesn't write on every frame) and on closing.
    LaunchedEffect(Unit) {
        snapshotFlow { drafts.toMap() }.collectLatest { edits ->
            if (edits.isEmpty()) return@collectLatest
            delay(300)
            edits.forEach { (k, b) -> container.settings.setBackground(k, b) }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val edits = drafts.toMap()
            if (edits.isNotEmpty()) container.appScope.launch { edits.forEach { (k, b) -> container.settings.setBackground(k, b) } }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        // A light scrim, so the player behind shows the change live.
        scrimColor = Color.Black.copy(alpha = 0.16f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
        ) {
            Text(t("Background"), style = MaterialTheme.typography.titleLarge)
            Text(
                t("Each display mode keeps its own background. Original follows every song's cover."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DisplayKind.entries.forEach { k ->
                    val bg = drafts[k] ?: DisplayKind.background(k, saved)
                    FilterChip(
                        selected = k == kind,
                        onClick = { kind = k },
                        label = { Text(t(k.label)) },
                        leadingIcon = { BackgroundSwatch(bg, tint, 16.dp) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.Top) {
                BackgroundPreviewCard(
                    mode = previewMode,
                    background = draft,
                    songId = songId,
                    tint = tint,
                    modifier = Modifier
                        .width(112.dp)
                        .height(204.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    BackgroundType.entries.forEach { type ->
                        TypeOption(
                            type = type,
                            selected = draft.type == type,
                            swatch = draft.copy(type = type),
                            tint = tint,
                            onClick = { update(draft.copy(type = type)) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            when (draft.type) {
                BackgroundType.ORIGINAL -> Text(
                    t("The player takes its colours from each song's cover, as it always has."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BackgroundType.DARK -> ShadePicker(t("Dark shades"), DARK_SHADES, draft.dark) { update(draft.copy(dark = it)) }
                BackgroundType.WHITE -> ShadePicker(t("Light shades"), LIGHT_SHADES, draft.light) { update(draft.copy(light = it)) }
                BackgroundType.SOLID -> {
                    ShadePicker(t("Colours"), SOLID_COLORS, draft.solid) { update(draft.copy(solid = it)) }
                    Spacer(Modifier.height(14.dp))
                    SectionLabel(t("Your colour"))
                    ColorPicker(draft.solid) { update(draft.copy(solid = it)) }
                }
                BackgroundType.GRADIENT -> GradientEditor(draft, tint) { update(it) }
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    DisplayKind.entries.forEach { k ->
                        drafts[k] = draft
                        preview(k, draft)
                    }
                    container.events.show(t("Background applied to all display modes"))
                }) { Text(t("Use for all modes")) }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { update(NowPlayingBackground.DEFAULT) }, enabled = draft != NowPlayingBackground.DEFAULT) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("Reset to default"))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun TypeOption(type: BackgroundType, selected: Boolean, swatch: NowPlayingBackground, tint: Color, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) scheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackgroundSwatch(swatch, tint, 24.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            t(type.label),
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) scheme.primary else scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (selected) Icon(Icons.Rounded.Check, contentDescription = t("Selected"), tint = scheme.primary, modifier = Modifier.size(18.dp))
    }
}

/** Round swatches with the selected one ringed, and its name and code underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShadePicker(title: String, shades: List<NamedColor>, selected: Long, onPick: (Long) -> Unit) {
    SectionLabel(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shades.forEach { shade -> ColorDot(Color(shade.argb), shade.name, selected = shade.argb == selected, size = 38.dp) { onPick(shade.argb) } }
    }
    Spacer(Modifier.height(8.dp))
    val name = shades.firstOrNull { it.argb == selected }?.name ?: t("Custom")
    Text(
        "$name · ${ColorMath.hex(selected)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ColorDot(color: Color, name: String, selected: Boolean, size: Dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(size)
            .semantics { contentDescription = t(name) }
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .border(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.2f), CircleShape)
            .padding(if (selected) 4.dp else 0.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            val onColor = if (ColorMath.contrast(ColorMath.DARK_TEXT, color.argbLong()) > ColorMath.contrast(0xFFFFFFFFL, color.argbLong())) Color(ColorMath.DARK_TEXT) else Color.White
            Icon(Icons.Rounded.Check, contentDescription = null, tint = onColor, modifier = Modifier.size(16.dp))
        }
    }
}

/** Hue, saturation and value; kept separately so the hue survives at zero saturation. */
private data class Hsv(val h: Float, val s: Float, val v: Float) {
    fun argb(): Long = ColorMath.fromHsv(h, s, v)

    companion object {
        fun of(argb: Long) = ColorMath.toHsv(argb).let { Hsv(it[0], it[1], it[2]) }
    }
}

/** A saturation/brightness square and a hue bar; drag or tap either. */
@Composable
private fun ColorPicker(color: Long, onChange: (Long) -> Unit) {
    var hsv by remember { mutableStateOf(Hsv.of(color)) }
    // A swatch picked elsewhere moves the picker too.
    LaunchedEffect(color) { if (hsv.argb() != color) hsv = Hsv.of(color) }
    val change by rememberUpdatedState(onChange)
    fun set(next: Hsv) {
        hsv = next
        change(next.argb())
    }
    val hueColor = Color(ColorMath.fromHsv(hsv.h, 1f, 1f))
    val shape = RoundedCornerShape(14.dp)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(shape)
            .semantics { contentDescription = t("Saturation and brightness") }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun at(p: Offset) = set(
                        hsv.copy(
                            s = (p.x / size.width).coerceIn(0f, 1f),
                            v = 1f - (p.y / size.height).coerceIn(0f, 1f),
                        ),
                    )
                    at(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        at(c.position)
                        c.consume()
                    }
                }
            },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val p = Offset(hsv.s * size.width, (1f - hsv.v) * size.height)
        drawCircle(Color.White, radius = 9.dp.toPx(), center = p, style = Stroke(2.5.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.35f), radius = 10.5.dp.toPx(), center = p, style = Stroke(1.dp.toPx()))
    }
    Spacer(Modifier.height(10.dp))
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(CircleShape)
            .semantics { contentDescription = t("Hue") }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun at(p: Offset) = set(hsv.copy(h = (p.x / size.width).coerceIn(0f, 1f) * 359.9f))
                    at(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        at(c.position)
                        c.consume()
                    }
                }
            },
    ) {
        val hues = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color(ColorMath.fromHsv(it, 1f, 1f)) }
        drawRect(Brush.horizontalGradient(hues))
        val x = (hsv.h / 360f) * size.width
        val r = size.height / 2f - 3.dp.toPx()
        val cx = x.coerceIn(r + 3.dp.toPx(), size.width - r - 3.dp.toPx())
        drawCircle(hueColor, radius = r, center = Offset(cx, size.height / 2f))
        drawCircle(Color.White, radius = r, center = Offset(cx, size.height / 2f), style = Stroke(2.5.dp.toPx()))
    }
    Spacer(Modifier.height(6.dp))
    Text(ColorMath.hex(hsv.argb()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Presets, the colour stops (add, remove, reverse, edit), direction and style, each with gradient previews. */
@Composable
private fun GradientEditor(background: NowPlayingBackground, tint: Color, onChange: (NowPlayingBackground) -> Unit) {
    val stops = background.gradient
    var selected by remember { mutableIntStateOf(0) }
    val stop = selected.coerceIn(0, stops.lastIndex)

    SectionLabel(t("Presets"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GRADIENT_PRESETS.forEach { preset ->
            PresetChip(preset, background, selected = preset.colors == stops) {
                selected = 0
                onChange(background.copy(gradient = preset.colors))
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    SectionLabel(t("Colours"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        stops.forEachIndexed { i, c ->
            ColorDot(Color(c), t("Colour {0}", i + 1), selected = i == stop, size = 40.dp) { selected = i }
            Spacer(Modifier.width(10.dp))
        }
        if (stops.size < NowPlayingBackground.MAX_STOPS) {
            IconButton(onClick = {
                val added = ColorMath.blend(stops.last(), stops.first(), 0.5f)
                onChange(background.copy(gradient = stops + added))
                selected = stops.size
            }) { Icon(Icons.Rounded.Add, contentDescription = t("Add colour")) }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { onChange(background.copy(gradient = stops.reversed())) }) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = t("Reverse colours"))
        }
        if (stops.size > NowPlayingBackground.MIN_STOPS) {
            IconButton(onClick = {
                onChange(background.copy(gradient = stops.filterIndexed { i, _ -> i != stop }))
                selected = max(0, stop - 1)
            }) { Icon(Icons.Rounded.Close, contentDescription = t("Remove colour {0}", stop + 1)) }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (SOLID_COLORS + DARK_SHADES.take(2) + LIGHT_SHADES.take(2)).forEach { shade ->
            ColorDot(Color(shade.argb), shade.name, selected = shade.argb == stops[stop], size = 30.dp) {
                onChange(background.copy(gradient = stops.toMutableList().also { it[stop] = shade.argb }))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    ColorPicker(stops[stop]) { c ->
        onChange(background.copy(gradient = background.gradient.toMutableList().also { list -> list[min(stop, list.lastIndex)] = c }))
    }

    Spacer(Modifier.height(16.dp))
    SectionLabel(t("Direction · {0}", t(background.direction.label)))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GradientDirection.entries.forEach { d ->
            MiniGradient(background.copy(direction = d), selected = d == background.direction, label = null, arrow = d, onClick = { onChange(background.copy(direction = d)) })
        }
    }
    Spacer(Modifier.height(16.dp))
    SectionLabel(t("Style"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GradientStyle.entries.forEach { st ->
            MiniGradient(background.copy(style = st), selected = st == background.style, label = t(st.label), arrow = null, onClick = { onChange(background.copy(style = st)) })
        }
    }
}

@Composable
private fun PresetChip(preset: GradientPreset, current: NowPlayingBackground, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        MiniGradient(current.copy(gradient = preset.colors), selected = selected, label = null, arrow = null, onClick = onClick, width = 64.dp, height = 40.dp)
        Spacer(Modifier.height(4.dp))
        Text(t(preset.name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small gradient tile, drawn exactly as the player would draw it, optionally with a direction arrow. */
@Composable
private fun MiniGradient(
    background: NowPlayingBackground,
    selected: Boolean,
    label: String?,
    arrow: GradientDirection?,
    onClick: () -> Unit,
    width: Dp = 64.dp,
    height: Dp = 64.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = background.copy(type = BackgroundType.GRADIENT)
    val contrast = rememberBackgroundContrast(bg, scheme.primary)
    val paint = remember(bg, contrast) { BackgroundPaint.of(bg, contrast) }
    val shape = RoundedCornerShape(12.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(width, height)
                .clip(shape)
                .border(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.18f), shape)
                .semantics { contentDescription = label ?: arrow?.label ?: t("Gradient") }
                .clickable(onClick = onClick),
        ) {
            paint?.let { drawBackgroundPaint(it) }
            if (arrow != null && contrast != null) {
                val c = Color(contrast.content).copy(alpha = 0.9f)
                val (from, to) = when (arrow) {
                    GradientDirection.TOP_BOTTOM -> Offset(0.5f, 0.24f) to Offset(0.5f, 0.76f)
                    GradientDirection.LEFT_RIGHT -> Offset(0.24f, 0.5f) to Offset(0.76f, 0.5f)
                    GradientDirection.DIAGONAL_DOWN -> Offset(0.28f, 0.28f) to Offset(0.72f, 0.72f)
                    GradientDirection.DIAGONAL_UP -> Offset(0.28f, 0.72f) to Offset(0.72f, 0.28f)
                }
                val a = Offset(from.x * size.width, from.y * size.height)
                val b = Offset(to.x * size.width, to.y * size.height)
                val w = 2.2.dp.toPx()
                drawLine(c, a, b, strokeWidth = w, cap = StrokeCap.Round)
                // Arrow head: two short strokes back from the tip.
                val dx = b.x - a.x
                val dy = b.y - a.y
                val len = hypot(dx, dy).coerceAtLeast(1f)
                val ux = dx / len
                val uy = dy / len
                val head = 7.dp.toPx()
                drawLine(c, b, Offset(b.x - head * (ux + uy * 0.6f), b.y - head * (uy - ux * 0.6f)), strokeWidth = w, cap = StrokeCap.Round)
                drawLine(c, b, Offset(b.x - head * (ux - uy * 0.6f), b.y - head * (uy + ux * 0.6f)), strokeWidth = w, cap = StrokeCap.Round)
            }
        }
        if (label != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
