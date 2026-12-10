package com.resono.player.ui.equalizer

import com.resono.player.i18n.t
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resono.player.audio.dsp.ReverbParams
import com.resono.player.audio.dsp.ReverbPreset
import com.resono.player.audio.dsp.ReverbPresets
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
internal fun ReverbTab(
    params: ReverbParams,
    presetName: String,
    masterEnabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    onChange: (ReverbParams) -> Unit,
    onPreset: (ReverbPreset) -> Unit,
) {
    val active = masterEnabled && params.enabled
    val controlsAlpha = if (active) 1f else 0.55f

    Panel {
        PanelHeader(
            title = t("Reverb"),
            subtitle = t("Places your music in a room, from a small studio to a cathedral."),
            checked = params.enabled,
            onCheckedChange = onEnabled,
        )
        Spacer(Modifier.height(14.dp))
        ReverbShape(params, Modifier.fillMaxWidth().height(140.dp).alpha(controlsAlpha))
        Caption(
            if (active) {
                t("The first bar is your music; after the pre-delay come the first echoes, then the tail fades away.")
            } else {
                t("Switch on to start, or pick a space below.")
            },
        )
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(ReverbPresets.all, key = { it.name }) { preset ->
            PresetChip(preset.name, selected = presetName == preset.name && params.enabled) { onPreset(preset) }
        }
        item(key = "custom") {
            PresetChip(ReverbPresets.CUSTOM, selected = presetName == ReverbPresets.CUSTOM && params.enabled) {
                if (!params.enabled) onEnabled(true)
            }
        }
    }

    Panel(Modifier.alpha(controlsAlpha)) {
        Text(t("Settings"), style = MaterialTheme.typography.titleMedium)
        LabeledSlider(
            t("Amount"), "${(params.mix * 100).roundToInt()}%", params.mix, 0f..1f,
            { onChange(params.copy(mix = it)) },
            snap = { (it * 100).roundToInt() / 100f },
        )
        LabeledSlider(
            t("Room size"),
            String.format(Locale.US, "%d%% · %.1f s", (params.roomSize * 100).roundToInt(), params.decaySeconds),
            params.roomSize, 0f..1f,
            { onChange(params.copy(roomSize = it)) },
            snap = { (it * 100).roundToInt() / 100f },
        )
        val dampingLabel = when {
            params.damping < 0.25f -> t("Bright")
            params.damping < 0.6f -> t("Balanced")
            else -> t("Warm")
        }
        LabeledSlider(
            t("Damping"), "$dampingLabel · ${(params.damping * 100).roundToInt()}%", params.damping, 0f..1f,
            { onChange(params.copy(damping = it)) },
            snap = { (it * 100).roundToInt() / 100f },
        )
        LabeledSlider(
            t("Pre-delay"), t("{0} ms", params.preDelayMs.roundToInt()), params.preDelayMs, 0f..ReverbParams.MAX_PREDELAY_MS,
            { onChange(params.copy(preDelayMs = it)) },
            snap = { it.roundToInt().toFloat() },
        )
        LabeledSlider(
            t("Width"), if (params.width < 0.02f) t("Centre") else "${(params.width * 100).roundToInt()}%", params.width, 0f..1f,
            { onChange(params.copy(width = it)) },
            snap = { (it * 100).roundToInt() / 100f },
        )
        Caption("Bass is kept out of the reverb so low notes stay tight. A little goes a long way: 15–25% suits most music.")
    }
}

/**
 * A picture of the reverb over time: the dry sound, the pre-delay gap, early echoes,
 * and the tail decaying over the reverb time. High frequencies (the lighter layer) die
 * away faster as damping rises.
 */
@Composable
private fun ReverbShape(params: ReverbParams, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    val ink = scheme.onSurface
    val measurer = rememberTextMeasurer()
    val decay = params.decaySeconds
    Canvas(modifier.semantics { contentDescription = t("Reverb decay {0} seconds", "%.1f".format(decay)) }) {
        val w = size.width
        val h = size.height
        val baseline = h - 16.dp.toPx()
        val span = maxOf(1.5f, ceil(decay * 1.15f * 2f) / 2f) // seconds shown, in half-second steps
        val left = 6.dp.toPx()
        fun x(t: Float) = left + t / span * (w - left - 4.dp.toPx())
        val labelStyle = TextStyle(fontSize = 9.sp, color = ink.copy(alpha = 0.45f))

        // Time axis.
        drawLine(ink.copy(alpha = 0.12f), Offset(0f, baseline), Offset(w, baseline), strokeWidth = 1.dp.toPx())
        var t = 0f
        while (t <= span + 0.001f) {
            val tx = x(t)
            drawLine(ink.copy(alpha = 0.12f), Offset(tx, baseline), Offset(tx, baseline + 3.dp.toPx()), strokeWidth = 1.dp.toPx())
            val label = if (t == 0f) "0" else if (t % 1f == 0f) "${t.toInt()} s" else String.format(Locale.US, "%.1f", t)
            val text = measurer.measure(label, labelStyle)
            drawText(text, topLeft = Offset((tx - text.size.width / 2f).coerceIn(0f, w - text.size.width), baseline + 4.dp.toPx()))
            t += if (span > 4f) 1f else 0.5f
        }

        val usable = baseline - 6.dp.toPx()
        // Dry sound.
        drawLine(ink.copy(alpha = 0.7f), Offset(x(0f), baseline), Offset(x(0f), baseline - usable), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)

        val pre = params.preDelayMs / 1000f
        val level = (0.25f + 0.75f * params.mix.coerceIn(0f, 1f)) * usable * 0.85f
        // Pre-delay bracket.
        if (pre > 0.004f) {
            val y = baseline - level - 10.dp.toPx()
            drawLine(
                accent.copy(alpha = 0.6f), Offset(x(0f) + 3.dp.toPx(), y), Offset(x(pre), y),
                strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
            val text = measurer.measure(t("{0} ms", params.preDelayMs.roundToInt()), labelStyle.copy(color = accent))
            drawText(text, topLeft = Offset(x(pre) + 4.dp.toPx(), y - text.size.height / 2f))
        }

        // Early echoes: a few spikes in the first ~80 ms, growing denser.
        val offsets = floatArrayOf(0.004f, 0.011f, 0.017f, 0.026f, 0.034f, 0.045f, 0.053f, 0.066f, 0.078f)
        offsets.forEachIndexed { i, o ->
            val et = pre + o * (0.6f + params.roomSize)
            val height = level * (0.95f - i * 0.07f)
            drawLine(accent.copy(alpha = 0.75f), Offset(x(et), baseline), Offset(x(et), baseline - height), strokeWidth = 1.5.dp.toPx())
        }

        // Tail: −60 dB at the decay time, drawn on a dB scale so it reads as a slope.
        val start = pre + 0.02f
        fun envelope(time: Float, length: Float): Float {
            val db = -60f * ((time - start) / length).coerceAtLeast(0f)
            return (1f + db / 60f).coerceIn(0f, 1f).pow(1.4f)
        }
        val highDecay = decay * (1f - 0.65f * params.damping)
        listOf(decay to accent.copy(alpha = 0.38f), highDecay to ink.copy(alpha = 0.16f)).forEach { (length, color) ->
            val path = Path().apply {
                moveTo(x(start), baseline)
                var tt = start
                val end = minOf(span, start + length)
                while (tt <= end) {
                    lineTo(x(tt), baseline - level * envelope(tt, length))
                    tt += span / 160f
                }
                lineTo(x(end), baseline)
                close()
            }
            drawPath(path, Brush.verticalGradient(listOf(color, color.copy(alpha = color.alpha * 0.25f)), startY = baseline - level, endY = baseline))
        }
        val outline = Path().apply {
            var tt = start
            moveTo(x(tt), baseline - level)
            val end = minOf(span, start + decay)
            while (tt <= end) {
                lineTo(x(tt), baseline - level * envelope(tt, decay))
                tt += span / 160f
            }
        }
        drawPath(outline, accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

        val title = measurer.measure(
            String.format(Locale.US, "Decay %.1f s", decay),
            TextStyle(fontSize = 11.sp, color = accent),
        )
        drawText(title, topLeft = Offset(w - title.size.width - 4.dp.toPx(), 2.dp.toPx()))
    }
}
