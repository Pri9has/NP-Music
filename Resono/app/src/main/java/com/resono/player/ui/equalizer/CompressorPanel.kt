package com.resono.player.ui.equalizer

import com.resono.player.i18n.t
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resono.player.appContainer
import com.resono.player.audio.dsp.CompressorParams
import com.resono.player.audio.dsp.CompressorPresets
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val GRAPH_MIN_DB = -60f
private const val METER_RANGE_DB = 24f

/** Live compressor readings, smoothed for display. */
@Stable
internal class CompressorMeter {
    var reductionDb by mutableFloatStateOf(0f)
        internal set
    var inputDb by mutableFloatStateOf(-120f)
        internal set
    var live by mutableStateOf(false)
        internal set
}

/** Polls the audio thread's meters every frame while [active]; falls back to idle when nothing plays. */
@Composable
internal fun rememberCompressorMeter(active: Boolean): CompressorMeter {
    val meters = LocalContext.current.appContainer.dspMeters
    val meter = remember { CompressorMeter() }
    LaunchedEffect(active) {
        if (!active) {
            meter.live = false
            meter.reductionDb = 0f
            return@LaunchedEffect
        }
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
            last = now
            val fresh = System.nanoTime() - meters.updatedNanos < 250_000_000L
            meter.live = fresh
            val targetReduction = if (fresh) meters.gainReductionDb else 0f
            // Meter ballistics: falls (more reduction) quickly, recovers more slowly.
            val speed = if (targetReduction < meter.reductionDb) 30f else 8f
            meter.reductionDb += (targetReduction - meter.reductionDb) * (1f - kotlin.math.exp(-speed * dt))
            val targetInput = if (fresh) meters.compressorInputDb else -120f
            meter.inputDb += (targetInput - meter.inputDb) * (1f - kotlin.math.exp(-20f * dt))
        }
    }
    return meter
}

@Composable
internal fun CompressorTab(
    params: CompressorParams,
    presetName: String,
    masterEnabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    onChange: (CompressorParams) -> Unit,
    onPreset: (com.resono.player.audio.dsp.CompressorPreset) -> Unit,
) {
    val active = masterEnabled && params.enabled
    val meter = rememberCompressorMeter(active)
    val controlsAlpha = if (active) 1f else 0.55f

    Panel {
        PanelHeader(
            title = t("Compressor"),
            subtitle = t("Evens out loud and quiet parts, so you hear the detail without reaching for the volume."),
            checked = params.enabled,
            onCheckedChange = onEnabled,
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(220.dp).alpha(controlsAlpha)) {
            TransferGraph(params, meter, Modifier.weight(1f).fillMaxHeight())
            Spacer(Modifier.width(12.dp))
            ReductionMeter(meter, Modifier.width(52.dp).fillMaxHeight())
        }
        Caption(
            if (active) {
                t("The line shows how loud the sound comes out for each input level. The dot follows the music.")
            } else {
                t("Switch on to start, or pick a preset below.")
            },
        )
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(CompressorPresets.all, key = { it.name }) { preset ->
            PresetChip(preset.name, selected = presetName == preset.name && params.enabled) { onPreset(preset) }
        }
        item(key = "custom") {
            PresetChip(CompressorPresets.CUSTOM, selected = presetName == CompressorPresets.CUSTOM && params.enabled) {
                if (!params.enabled) onEnabled(true)
            }
        }
    }

    Panel(Modifier.alpha(controlsAlpha)) {
        Text(t("Settings"), style = MaterialTheme.typography.titleMedium)
        LabeledSlider(
            t("Threshold"), t("{0} dB", params.thresholdDb.roundToInt()), params.thresholdDb,
            CompressorParams.MIN_THRESHOLD..CompressorParams.MAX_THRESHOLD,
            { onChange(params.copy(thresholdDb = it)) },
            snap = { it.roundToInt().toFloat() },
        )
        // Ratio on a curved scale: most of the track covers the musical 1:1–6:1 range.
        LabeledSlider(
            t("Ratio"), formatRatio(params.ratio), ratioToPosition(params.ratio), 0f..1f,
            { onChange(params.copy(ratio = positionToRatio(it))) },
            snap = { it },
        )
        LogSlider(
            t("Attack"), formatMs(params.attackMs), params.attackMs,
            CompressorParams.MIN_ATTACK, CompressorParams.MAX_ATTACK,
            { onChange(params.copy(attackMs = tidyMs(it))) },
        )
        LogSlider(
            t("Release"), formatMs(params.releaseMs), params.releaseMs,
            CompressorParams.MIN_RELEASE, CompressorParams.MAX_RELEASE,
            { onChange(params.copy(releaseMs = tidyMs(it))) },
        )
        LabeledSlider(
            t("Knee"), if (params.kneeDb < 0.5f) t("Hard") else t("{0} dB", params.kneeDb.roundToInt()), params.kneeDb,
            0f..CompressorParams.MAX_KNEE,
            { onChange(params.copy(kneeDb = it)) },
            snap = { it.roundToInt().toFloat() },
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(t("Automatic makeup gain"), style = MaterialTheme.typography.bodyLarge)
                Text(
                    t("Keeps the loudness about the same when compressing"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = params.autoMakeup, onCheckedChange = { onChange(params.copy(autoMakeup = it, makeupDb = params.effectiveMakeupDb)) })
        }
        LabeledSlider(
            t("Makeup gain"),
            String.format(Locale.US, "+%.1f dB", params.effectiveMakeupDb),
            params.effectiveMakeupDb,
            0f..CompressorParams.MAX_MAKEUP,
            { onChange(params.copy(makeupDb = it)) },
            enabled = !params.autoMakeup,
            snap = { (it * 2).roundToInt() / 2f },
        )
        Caption(t("Works after the equalizer and before reverb. The limiter after it still guards against clipping."))
    }
}

/** Input level → output level, with the 1:1 line, threshold, knee and a live dot. */
@Composable
private fun TransferGraph(params: CompressorParams, meter: CompressorMeter, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    val ink = scheme.onSurface
    val measurer = rememberTextMeasurer()
    Canvas(modifier.semantics { contentDescription = t("Compressor curve") }) {
        val side = minOf(size.width, size.height)
        val left = (size.width - side) / 2f
        val top = 0f
        fun x(db: Float) = left + (db - GRAPH_MIN_DB) / -GRAPH_MIN_DB * side
        fun y(db: Float) = top + side - ((db.coerceIn(GRAPH_MIN_DB, 0f) - GRAPH_MIN_DB) / -GRAPH_MIN_DB) * side

        // Frame and grid every 12 dB.
        drawRoundRect(ink.copy(alpha = 0.04f), Offset(left, top), Size(side, side), CornerRadius(12.dp.toPx()))
        val grid = ink.copy(alpha = 0.08f)
        var g = GRAPH_MIN_DB + 12f
        while (g < 0f) {
            drawLine(grid, Offset(x(g), top), Offset(x(g), top + side), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(left, y(g)), Offset(left + side, y(g)), strokeWidth = 1.dp.toPx())
            g += 12f
        }
        val labelStyle = TextStyle(fontSize = 9.sp, color = ink.copy(alpha = 0.45f))
        drawText(measurer.measure(t("in →"), labelStyle), topLeft = Offset(left + side - 28.dp.toPx(), top + side - 14.dp.toPx()))
        drawText(measurer.measure(t("out ↑"), labelStyle), topLeft = Offset(left + 4.dp.toPx(), top + 2.dp.toPx()))

        // 1:1 reference.
        drawLine(
            ink.copy(alpha = 0.25f), Offset(x(GRAPH_MIN_DB), y(GRAPH_MIN_DB)), Offset(x(0f), y(0f)),
            strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        // Knee band and threshold.
        val thr = params.thresholdDb
        val k = params.kneeDb
        if (k > 0.5f) {
            drawRect(accent.copy(alpha = 0.07f), Offset(x((thr - k / 2).coerceAtLeast(GRAPH_MIN_DB)), top), Size(x(thr + k / 2) - x(thr - k / 2), side))
        }
        drawLine(
            accent.copy(alpha = 0.6f), Offset(x(thr), top), Offset(x(thr), top + side),
            strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
        )
        drawText(measurer.measure(t("{0} dB", thr.roundToInt()), labelStyle.copy(color = accent)), topLeft = Offset(x(thr) + 4.dp.toPx(), top + 14.dp.toPx()))

        // The curve (with makeup), and the reduction shaded against the 1:1 line.
        val makeup = params.effectiveMakeupDb
        val curve = Path()
        var db = GRAPH_MIN_DB
        while (db <= 0.001f) {
            val out = db + CompressorParams.gainChangeDb(db.toDouble(), thr.toDouble(), params.ratio.toDouble(), k.toDouble()).toFloat() + makeup
            if (db == GRAPH_MIN_DB) curve.moveTo(x(db), y(out)) else curve.lineTo(x(db), y(out))
            db += 0.5f
        }
        // Close the shade back along the uncompressed-plus-makeup line.
        db = 0f
        val shadeTop = Path().apply { addPath(curve) }
        while (db >= GRAPH_MIN_DB) {
            shadeTop.lineTo(x(db), y(db + makeup))
            db -= 0.5f
        }
        shadeTop.close()
        drawPath(shadeTop, accent.copy(alpha = 0.10f))
        drawPath(curve, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

        // Live position.
        if (meter.live && meter.inputDb > GRAPH_MIN_DB) {
            val inDb = meter.inputDb.coerceAtMost(0f)
            val outDb = inDb + meter.reductionDb + makeup
            val p = Offset(x(inDb), y(outDb))
            drawCircle(accent.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = p)
            drawCircle(accent, radius = 5.dp.toPx(), center = p)
        }
    }
}

/**
 * Vertical gain-reduction meter: fills downward from 0 dB. It reads the meter itself, so
 * only this small part redraws on every frame, not the whole tab.
 */
@Composable
private fun ReductionMeter(meter: CompressorMeter, modifier: Modifier = Modifier) {
    val reductionDb = meter.reductionDb
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    val ink = scheme.onSurface
    val measurer = rememberTextMeasurer()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = t("Gain reduction {0} dB", "%.1f".format(reductionDb)) }) {
            val barWidth = 12.dp.toPx()
            val barLeft = size.width - barWidth - 2.dp.toPx()
            val h = size.height
            drawRoundRect(ink.copy(alpha = 0.10f), Offset(barLeft, 0f), Size(barWidth, h), CornerRadius(barWidth / 2))
            val fraction = (-reductionDb / METER_RANGE_DB).coerceIn(0f, 1f)
            if (fraction > 0.002f) {
                drawRoundRect(accent, Offset(barLeft, 0f), Size(barWidth, h * fraction), CornerRadius(barWidth / 2))
            }
            val labelStyle = TextStyle(fontSize = 9.sp, color = ink.copy(alpha = 0.5f))
            listOf(0, 6, 12, 18, 24).forEach { mark ->
                val y = h * mark / METER_RANGE_DB
                val text = measurer.measure(if (mark == 0) "0" else "−$mark", labelStyle)
                drawText(text, topLeft = Offset(barLeft - text.size.width - 4.dp.toPx(), (y - text.size.height / 2f).coerceIn(0f, h - text.size.height)))
            }
        }
        Text(
            String.format(Locale.US, "%.1f", reductionDb.coerceAtMost(0f)).replace("-", "−"),
            style = MaterialTheme.typography.labelLarge,
            color = if (reductionDb < -0.1f) accent else scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(t("GR dB"), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
    }
}

private fun formatRatio(ratio: Float): String =
    if (ratio >= CompressorParams.MAX_RATIO - 0.05f) t("20 : 1 (limit)") else String.format(Locale.US, "%.1f : 1", ratio)

private fun ratioToPosition(ratio: Float): Float =
    sqrt(((ratio - CompressorParams.MIN_RATIO) / (CompressorParams.MAX_RATIO - CompressorParams.MIN_RATIO)).coerceIn(0f, 1f))

private fun positionToRatio(p: Float): Float {
    val r = CompressorParams.MIN_RATIO + p * p * (CompressorParams.MAX_RATIO - CompressorParams.MIN_RATIO)
    return if (r < 4f) (r * 10).roundToInt() / 10f else (r * 2).roundToInt() / 2f
}

private fun formatMs(ms: Float): String = when {
    ms < 1f -> String.format(Locale.US, "%.1f ms", ms)
    ms < 10f -> String.format(Locale.US, "%.1f ms", ms).replace(".0 ms", " ms")
    else -> t("{0} ms", ms.roundToInt())
}

private fun tidyMs(ms: Float): Float = when {
    ms < 1f -> (ms * 10).roundToInt() / 10f
    ms < 10f -> (ms * 2).roundToInt() / 2f
    ms < 100f -> ms.roundToInt().toFloat()
    else -> ((ms / 5).roundToInt() * 5).toFloat()
}
