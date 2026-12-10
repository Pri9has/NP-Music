package com.resono.player.ui.equalizer

import com.resono.player.i18n.t
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.resono.player.appContainer
import com.resono.player.audio.dsp.SpectrumAnalyzer
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** A rounded card that groups related controls. */
@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .then(modifier),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

/** Panel title with an optional explanation and an optional on/off switch. */
@Composable
internal fun PanelHeader(
    title: String,
    subtitle: String? = null,
    checked: Boolean? = null,
    onCheckedChange: (Boolean) -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (checked != null) {
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
internal fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(t(label), maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

/**
 * Pill-shaped segmented choice. [dots] marks options whose effect is switched on with
 * a small accent dot, so the tabs show at a glance what is shaping the sound.
 */
@Composable
internal fun PillTabs(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dots: List<Boolean> = emptyList(),
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val isSelected = i == selected
            val container by animateColorAsState(if (isSelected) scheme.primary else Color.Transparent, label = "tab")
            val content by animateColorAsState(if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant, label = "tabText")
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(container)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (dots.getOrNull(i) == true) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) scheme.onPrimary else scheme.primary),
                    )
                }
            }
        }
    }
}

/** Slider with a label and value; [snap] rounds the value the user picks. */
@Composable
internal fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    enabled: Boolean = true,
    snap: (Float) -> Float = { (it * 10).roundToInt() / 10f },
) {
    Column(Modifier.padding(top = 8.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(value = value.coerceIn(range), onValueChange = { onChange(snap(it)) }, valueRange = range, enabled = enabled)
    }
}

/**
 * A slider for values that span decades (frequency, Q, attack and release times):
 * equal distances on the track are equal ratios, so every part of the range is usable.
 * Optional − / + buttons nudge by a fixed ratio for fine work.
 */
@Composable
internal fun LogSlider(
    label: String,
    valueLabel: String,
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit,
    enabled: Boolean = true,
    nudge: Float? = null,
) {
    val lnMin = ln(min)
    val lnMax = ln(max)
    fun toPosition(v: Float) = ((ln(v.coerceIn(min, max)) - lnMin) / (lnMax - lnMin))
    fun fromPosition(p: Float) = kotlin.math.exp(lnMin + p * (lnMax - lnMin))
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (nudge != null) {
                NudgeButton(Icons.Rounded.Remove, t("Lower {0}", label), enabled) { onChange((value / nudge).coerceIn(min, max)) }
            }
            Slider(
                value = toPosition(value),
                onValueChange = { onChange(fromPosition(it)) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            if (nudge != null) {
                NudgeButton(Icons.Rounded.Add, t("Raise {0}", label), enabled) { onChange((value * nudge).coerceIn(min, max)) }
            }
        }
    }
}

@Composable
private fun NudgeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(36.dp)) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(18.dp))
    }
}

/** Thin label row under a graph (e.g. frequency or time marks). */
@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 6.dp),
    )
}

// region Live spectrum

/** The detailed live spectrum, refreshed every display frame while [active]. */
@Stable
internal class LiveSpectrum {
    val levels = FloatArray(SpectrumAnalyzer.FINE_BANDS)
    var visible by mutableStateOf(false)
        internal set

    /** Read inside a draw block to redraw on every new frame. */
    internal val frame = mutableLongStateOf(0L)
}

@Composable
internal fun rememberLiveSpectrum(active: Boolean): LiveSpectrum {
    val analyzer = LocalContext.current.appContainer.spectrum
    val spectrum = remember { LiveSpectrum() }
    DisposableEffect(active) {
        if (active) analyzer.acquireFine()
        onDispose { if (active) analyzer.releaseFine() }
    }
    LaunchedEffect(active) {
        if (!active) {
            spectrum.visible = false
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { it }
            spectrum.visible = analyzer.fineSpectrum(spectrum.levels)
            spectrum.frame.longValue++
        }
    }
    return spectrum
}

/**
 * Draws the live spectrum as a soft filled shape behind an EQ curve. Levels are tilted
 * by +3 dB per octave around 1 kHz so typical music looks level rather than sloping.
 */
internal fun DrawScope.drawLiveSpectrum(
    spectrum: LiveSpectrum,
    xOfFrequency: (Double) -> Float,
    color: Color,
) {
    spectrum.frame.longValue // redraw with each new frame
    if (!spectrum.visible) return
    val bands = spectrum.levels.size
    val w = size.width
    val h = size.height
    val top = -12f
    val floor = -84f
    val points = ArrayList<Offset>(bands)
    for (b in 0 until bands) {
        val f = SpectrumAnalyzer.FINE_MIN_HZ * (SpectrumAnalyzer.FINE_MAX_HZ / SpectrumAnalyzer.FINE_MIN_HZ).pow((b + 0.5) / bands)
        val tilted = spectrum.levels[b] + 3f * log2(f / 1_000.0).toFloat()
        val t = ((tilted - floor) / (top - floor)).coerceIn(0f, 1f)
        points += Offset(xOfFrequency(f).coerceIn(0f, w), h - t * h * 0.92f)
    }
    // The top edge as a smooth line through the band midpoints…
    val line = Path().apply {
        moveTo(0f, points.first().y)
        for (i in points.indices) {
            val p = points[i]
            if (i == 0) {
                lineTo(p.x, p.y)
            } else {
                val prev = points[i - 1]
                quadraticTo(prev.x, prev.y, (prev.x + p.x) / 2f, (prev.y + p.y) / 2f)
            }
        }
        lineTo(points.last().x, points.last().y)
        lineTo(w, points.last().y)
    }
    // …and the same line closed along the bottom for the fill.
    val fill = Path().apply {
        addPath(line)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.16f), color.copy(alpha = 0.03f))))
    drawPath(line, color.copy(alpha = 0.22f), style = Stroke(width = 1.dp.toPx()))
}

// endregion
