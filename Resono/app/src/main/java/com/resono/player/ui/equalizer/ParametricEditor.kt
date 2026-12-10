package com.resono.player.ui.equalizer

import com.resono.player.i18n.t
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resono.player.audio.dsp.BiquadCoefficients
import com.resono.player.audio.dsp.EqDesign
import com.resono.player.audio.dsp.FilterType
import com.resono.player.audio.dsp.ParametricBand
import com.resono.player.audio.dsp.ParametricEq
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val CURVE_MAX_DB = 18f
private const val CURVE_FS = 48_000

/**
 * The parametric EQ graph. Each band is a numbered point: drag it to set frequency and
 * gain, tap empty space to add a band there, double-tap a point to flatten it. The
 * live spectrum of what is playing sits behind the curve.
 *
 * Touches that start away from a point are left to the page, so scrolling over the
 * graph still scrolls.
 */
@Composable
internal fun ParametricCurve(
    bands: List<ParametricBand>,
    selected: Int,
    bassDb: Float,
    trebleDb: Float,
    enabled: Boolean,
    spectrum: LiveSpectrum,
    onSelect: (Int) -> Unit,
    onChange: (Int, ParametricBand) -> Unit,
    onAdd: (frequency: Float, gainDb: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val accent = if (enabled) scheme.primary else scheme.onSurfaceVariant
    val ink = scheme.onSurface
    val nodeFill = scheme.surfaceContainerHighest
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val latestBands by rememberUpdatedState(bands)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestChange by rememberUpdatedState(onChange)
    val latestAdd by rememberUpdatedState(onAdd)

    val frequencies = remember {
        val count = 200
        DoubleArray(count) { i -> 20.0 * 10.0.pow(i * 3.0 / (count - 1)) }
    }
    val bandCurves = remember(bands) { bands.map { ParametricEq.response(it, frequencies, CURVE_FS) } }
    val toneCurve = remember(bassDb, trebleDb) {
        val fs = CURVE_FS.toDouble()
        val shelves = buildList {
            if (abs(bassDb) >= 0.05f) add(BiquadCoefficients.lowShelf(fs, EqDesign.BASS_SHELF_HZ, bassDb.toDouble()))
            if (abs(trebleDb) >= 0.05f) add(BiquadCoefficients.highShelf(fs, EqDesign.TREBLE_SHELF_HZ, trebleDb.toDouble()))
        }
        DoubleArray(frequencies.size) { i -> shelves.sumOf { it.magnitudeDb(frequencies[i], fs) } }
    }
    val total = remember(bandCurves, toneCurve) {
        DoubleArray(frequencies.size) { i -> toneCurve[i] + bandCurves.sumOf { it[i] } }
    }

    val minLog = log10(20.0)
    val maxLog = log10(20_000.0)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(250.dp)
            .semantics { contentDescription = t("Parametric equalizer with {0} bands", bands.size) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val radius = 30.dp.toPx()
                val padY = 14.dp.toPx()
                fun xOf(f: Float) = ((log10(f.toDouble()) - minLog) / (maxLog - minLog)).toFloat() * size.width
                fun yOf(db: Float) = size.height / 2f - db / CURVE_MAX_DB * (size.height / 2f - padY)
                fun freqAt(x: Float) = 10.0.pow(minLog + (x / size.width).coerceIn(0f, 1f) * (maxLog - minLog)).toFloat()
                fun gainAt(y: Float): Float {
                    val db = (size.height / 2f - y) / (size.height / 2f - padY) * CURVE_MAX_DB
                    return ((db * 2f).roundToInt() / 2f).coerceIn(-ParametricEq.MAX_GAIN_DB, ParametricEq.MAX_GAIN_DB)
                }
                fun nodeAt(p: Offset): Int {
                    var best = -1
                    var bestDistance = radius
                    latestBands.forEachIndexed { i, b ->
                        val y = if (b.type.hasGain) yOf(b.gainDb) else yOf(0f)
                        val d = hypot(p.x - xOf(b.frequency), p.y - y)
                        if (d < bestDistance) {
                            bestDistance = d
                            best = i
                        }
                    }
                    return best
                }
                var lastTapNode = -1
                var lastTapAt = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val hit = nodeAt(down.position)
                    val slop = viewConfiguration.touchSlop
                    var dragging = false
                    if (hit >= 0) {
                        down.consume()
                        latestSelect(hit)
                    }
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!dragging) {
                                if (hit >= 0) {
                                    val now = change.uptimeMillis
                                    val band = latestBands.getOrNull(hit)
                                    if (hit == lastTapNode && now - lastTapAt < viewConfiguration.doubleTapTimeoutMillis && band != null) {
                                        if (band.type.hasGain) latestChange(hit, band.copy(gainDb = 0f))
                                        lastTapNode = -1
                                    } else {
                                        lastTapNode = hit
                                        lastTapAt = now
                                    }
                                } else if (latestBands.size < ParametricEq.MAX_BANDS) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestAdd(freqAt(change.position.x), gainAt(change.position.y))
                                }
                            }
                            break
                        }
                        val moved = (change.position - down.position).getDistance()
                        if (hit < 0) {
                            if (moved > slop) break // the page is scrolling
                            continue
                        }
                        if (!dragging && moved > slop) {
                            dragging = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        if (dragging && change.positionChanged()) {
                            change.consume()
                            val band = latestBands.getOrNull(hit) ?: break
                            latestChange(
                                hit,
                                band.copy(
                                    frequency = freqAt(change.position.x).let { snapFrequency(it) },
                                    gainDb = if (band.type.hasGain) gainAt(change.position.y) else band.gainDb,
                                ),
                            )
                        }
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val padY = 14.dp.toPx()
        fun xOf(f: Double) = ((log10(f) - minLog) / (maxLog - minLog)).toFloat() * w
        fun yOf(db: Double) = h / 2f - (db.toFloat().coerceIn(-CURVE_MAX_DB, CURVE_MAX_DB) / CURVE_MAX_DB) * (h / 2f - padY)

        drawLiveSpectrum(spectrum, ::xOf, ink)
        drawEqGrid(::xOf, ::yOf, ink, measurer)

        // Each band's own shape; the selected one is filled.
        bandCurves.forEachIndexed { i, curve ->
            val isSelected = i == selected
            val path = curvePath(frequencies, curve, ::xOf, ::yOf)
            if (isSelected) {
                val fill = Path().apply {
                    addPath(path)
                    lineTo(w, yOf(0.0))
                    lineTo(0f, yOf(0.0))
                    close()
                }
                drawPath(fill, accent.copy(alpha = 0.14f))
            }
            drawPath(
                path,
                if (isSelected) accent.copy(alpha = 0.7f) else ink.copy(alpha = 0.22f),
                style = Stroke(width = if (isSelected) 1.5.dp.toPx() else 1.dp.toPx()),
            )
        }

        // The combined response (with the tone shelves).
        val totalPath = curvePath(frequencies, total, ::xOf, ::yOf)
        val glow = Path().apply {
            addPath(totalPath)
            lineTo(w, yOf(0.0))
            lineTo(0f, yOf(0.0))
            close()
        }
        drawPath(glow, Brush.verticalGradient(listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.02f), accent.copy(alpha = 0.22f))))
        drawPath(totalPath, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

        // Points: unselected first so the selected one is on top.
        val order = bands.indices.sortedBy { if (it == selected) 1 else 0 }
        for (i in order) {
            val b = bands[i]
            val center = Offset(xOf(b.frequency.toDouble()), if (b.type.hasGain) yOf(b.gainDb.toDouble()) else yOf(0.0))
            val isSelected = i == selected
            val r = if (isSelected) 13.dp.toPx() else 10.dp.toPx()
            if (isSelected) drawCircle(accent.copy(alpha = 0.22f), radius = r * 1.75f, center = center)
            drawCircle(if (isSelected) accent else nodeFill, radius = r, center = center)
            drawCircle(
                if (b.enabled) (if (isSelected) accent else ink.copy(alpha = 0.6f)) else ink.copy(alpha = 0.3f),
                radius = r,
                center = center,
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = if (b.enabled) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                ),
            )
            val label = measurer.measure(
                "${i + 1}",
                TextStyle(
                    fontSize = if (isSelected) 12.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isSelected -> scheme.onPrimary
                        b.enabled -> ink
                        else -> ink.copy(alpha = 0.4f)
                    },
                ),
            )
            drawText(label, topLeft = Offset(center.x - label.size.width / 2f, center.y - label.size.height / 2f))
        }
    }
}

/** Rounds a dragged frequency to a tidy value (1 Hz below 100 Hz, 10 Hz below 1 kHz, …). */
private fun snapFrequency(f: Float): Float {
    val step = when {
        f < 100f -> 1f
        f < 1_000f -> 5f
        f < 10_000f -> 50f
        else -> 100f
    }
    return ((f / step).roundToInt() * step).coerceIn(ParametricEq.MIN_FREQ, ParametricEq.MAX_FREQ)
}

private fun curvePath(frequencies: DoubleArray, db: DoubleArray, xOf: (Double) -> Float, yOf: (Double) -> Float) = Path().apply {
    frequencies.forEachIndexed { i, f -> if (i == 0) moveTo(xOf(f), yOf(db[i])) else lineTo(xOf(f), yOf(db[i])) }
}

/** dB lines (±6, ±12) and frequency lines, labelled inside the graph. */
internal fun DrawScope.drawEqGrid(
    xOf: (Double) -> Float,
    yOf: (Double) -> Float,
    ink: Color,
    measurer: androidx.compose.ui.text.TextMeasurer,
) {
    val grid = ink.copy(alpha = 0.09f)
    val labelStyle = TextStyle(fontSize = 9.sp, color = ink.copy(alpha = 0.45f))
    listOf(-12.0, -6.0, 0.0, 6.0, 12.0).forEach { db ->
        val y = yOf(db)
        drawLine(
            grid, Offset(0f, y), Offset(size.width, y),
            strokeWidth = if (db == 0.0) 1.5.dp.toPx() else 1.dp.toPx(),
            pathEffect = if (db == 0.0) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )
        if (db != 0.0) {
            val text = measurer.measure(if (db > 0) "+${db.toInt()}" else "${db.toInt()}", labelStyle)
            drawText(text, topLeft = Offset(4.dp.toPx(), y - text.size.height - 1f))
        }
    }
    listOf(50.0 to "50", 100.0 to "100", 200.0 to "200", 500.0 to "500", 1_000.0 to "1k", 2_000.0 to "2k", 5_000.0 to "5k", 10_000.0 to "10k").forEach { (f, label) ->
        val x = xOf(f)
        drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        val text = measurer.measure(label, labelStyle)
        drawText(text, topLeft = Offset(x + 3.dp.toPx(), size.height - text.size.height - 2.dp.toPx()))
    }
}

/** One chip per band ("2 · 250 Hz") plus "Add band". */
@Composable
internal fun BandChips(
    bands: List<ParametricBand>,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(bands) { i, band ->
            FilterChip(
                selected = i == selected,
                onClick = { onSelect(i) },
                enabled = enabled,
                leadingIcon = {
                    FilterShapeIcon(
                        band.type,
                        color = if (i == selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(width = 18.dp, height = 12.dp),
                    )
                },
                label = {
                    Text(
                        "${i + 1} · ${ParametricEq.shortFrequency(band.frequency)}",
                        maxLines = 1,
                        color = if (band.enabled || i == selected) androidx.compose.ui.graphics.Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
        if (bands.size < ParametricEq.MAX_BANDS) {
            item(key = "add") {
                AssistChip(
                    onClick = onAdd,
                    enabled = enabled,
                    label = { Text(t("Add band")) },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

/** A tiny drawing of a filter's shape, used on chips and the type picker. */
@Composable
internal fun FilterShapeIcon(type: FilterType, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val mid = h * 0.62f
        val high = h * 0.12f
        val low = h * 0.95f
        val path = Path()
        when (type) {
            FilterType.BELL -> {
                path.moveTo(0f, mid)
                path.lineTo(w * 0.25f, mid)
                path.cubicTo(w * 0.40f, mid, w * 0.40f, high, w * 0.5f, high)
                path.cubicTo(w * 0.60f, high, w * 0.60f, mid, w * 0.75f, mid)
                path.lineTo(w, mid)
            }
            FilterType.LOW_SHELF -> {
                path.moveTo(0f, high)
                path.lineTo(w * 0.28f, high)
                path.cubicTo(w * 0.48f, high, w * 0.52f, mid, w * 0.72f, mid)
                path.lineTo(w, mid)
            }
            FilterType.HIGH_SHELF -> {
                path.moveTo(0f, mid)
                path.lineTo(w * 0.28f, mid)
                path.cubicTo(w * 0.48f, mid, w * 0.52f, high, w * 0.72f, high)
                path.lineTo(w, high)
            }
            FilterType.LOW_CUT -> {
                path.moveTo(w * 0.08f, low)
                path.cubicTo(w * 0.28f, low * 0.75f, w * 0.34f, mid, w * 0.5f, mid)
                path.lineTo(w, mid)
            }
            FilterType.HIGH_CUT -> {
                path.moveTo(0f, mid)
                path.lineTo(w * 0.5f, mid)
                path.cubicTo(w * 0.66f, mid, w * 0.72f, low * 0.75f, w * 0.92f, low)
            }
        }
        drawPath(path, color, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Every setting of the selected band. */
@Composable
internal fun BandEditor(
    index: Int,
    band: ParametricBand,
    enabled: Boolean,
    onChange: (ParametricBand) -> Unit,
    onRemove: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("Band {0}", index + 1), style = MaterialTheme.typography.titleMedium)
            Text(
                "${t(band.type.label)} · ${ParametricEq.formatFrequency(band.frequency)}" +
                    if (band.type.hasGain) " · ${formatGain(band.gainDb)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        IconToggleButton(checked = band.enabled, onCheckedChange = { onChange(band.copy(enabled = it)) }, enabled = enabled) {
            Icon(
                Icons.Rounded.PowerSettingsNew,
                contentDescription = if (band.enabled) t("Turn band off") else t("Turn band on"),
                tint = if (band.enabled) scheme.primary else scheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(Icons.Rounded.Delete, contentDescription = t("Remove band"))
        }
    }

    // Filter type
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterType.entries.forEach { type ->
            val isSelected = type == band.type
            Surface(
                onClick = { onChange(changeType(band, type)) },
                enabled = enabled,
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceContainerHighest,
                border = if (isSelected) BorderStroke(1.5.dp, scheme.primary) else null,
                modifier = Modifier.weight(1f),
            ) {
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    FilterShapeIcon(
                        type,
                        color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(width = 30.dp, height = 18.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t(type.label).replace(" ", "\n"),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }

    LogSlider(
        label = t("Frequency"),
        valueLabel = ParametricEq.formatFrequency(band.frequency),
        value = band.frequency,
        min = ParametricEq.MIN_FREQ,
        max = ParametricEq.MAX_FREQ,
        onChange = { onChange(band.copy(frequency = snapFrequency(it))) },
        enabled = enabled,
        nudge = 2f.pow(1f / 12f), // a semitone
    )
    LabeledSlider(
        label = t("Gain"),
        valueLabel = if (band.type.hasGain) formatGain(band.gainDb) else "—",
        value = if (band.type.hasGain) band.gainDb else 0f,
        range = -ParametricEq.MAX_GAIN_DB..ParametricEq.MAX_GAIN_DB,
        onChange = { onChange(band.copy(gainDb = it)) },
        enabled = enabled && band.type.hasGain,
        snap = { (it * 2).roundToInt() / 2f },
    )
    val qLabel = when (band.type) {
        FilterType.BELL -> t("Q (width)")
        FilterType.LOW_SHELF, FilterType.HIGH_SHELF -> t("Slope")
        FilterType.LOW_CUT, FilterType.HIGH_CUT -> t("Resonance")
    }
    val qValue = when (band.type) {
        FilterType.BELL -> String.format(Locale.US, "%.2f · %.1f oct", band.q, ParametricEq.octavesForQ(band.q))
        else -> String.format(Locale.US, "%.2f", band.q)
    }
    LogSlider(
        label = qLabel,
        valueLabel = qValue,
        value = band.q,
        min = ParametricEq.MIN_Q,
        max = ParametricEq.MAX_Q,
        onChange = { onChange(band.copy(q = (it * 100).roundToInt() / 100f)) },
        enabled = enabled,
        nudge = 1.12f,
    )
}

/** Switching type keeps frequency and gain, and moves Q to the new type's natural default. */
private fun changeType(band: ParametricBand, type: FilterType): ParametricBand {
    if (type == band.type) return band
    val q = when (type) {
        FilterType.BELL -> if (band.type == FilterType.BELL) band.q else 1f
        else -> 0.71f
    }
    return band.copy(type = type, q = q)
}

internal fun formatGain(db: Float): String = when {
    abs(db) < 0.05f -> t("0 dB")
    else -> String.format(Locale.US, "%+.1f dB", db)
}

/**
 * Where to put a new band: the middle (on a log scale) of the widest frequency gap,
 * so it lands somewhere useful rather than on top of another band.
 */
internal fun freeFrequency(bands: List<ParametricBand>): Float {
    val points = (listOf(ParametricEq.MIN_FREQ, ParametricEq.MAX_FREQ) + bands.map { it.frequency }).sorted()
    var best = 1_000f
    var widest = 0.0
    for (i in 1 until points.size) {
        val gap = log10(points[i].toDouble() / points[i - 1])
        if (gap > widest) {
            widest = gap
            best = sqrt(points[i].toDouble() * points[i - 1]).toFloat()
        }
    }
    return snapFrequency(best)
}
