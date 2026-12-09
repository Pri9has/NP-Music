package com.resono.player.ui.equalizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.resono.player.audio.dsp.DspParams
import com.resono.player.audio.dsp.EqDesign
import kotlin.math.log10
import kotlin.math.pow

/**
 * Studio-style vertical fader. Drag or tap to set, double-tap to return to 0 dB.
 */
@Composable
fun VerticalFader(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = -EqDesign.MAX_GAIN_DB..EqDesign.MAX_GAIN_DB,
    enabled: Boolean = true,
    label: String = "",
) {
    val scheme = MaterialTheme.colorScheme
    val accent = if (enabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f)
    val track = scheme.onSurface.copy(alpha = 0.12f)
    val tick = scheme.onSurface.copy(alpha = 0.18f)
    val thumbInner = scheme.surface
    val latest by rememberUpdatedState(onValueChange)
    val span = range.endInclusive - range.start

    fun valueAt(y: Float, height: Float, inset: Float): Float {
        val usable = (height - 2 * inset).coerceAtLeast(1f)
        val fraction = ((y - inset) / usable).coerceIn(0f, 1f)
        val raw = range.endInclusive - fraction * span
        return (Math.round(raw * 2f) / 2f).coerceIn(range.start, range.endInclusive) // 0.5 dB steps
    }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = "$label ${"%.1f".format(value)} dB" }
            .pointerInput(range) {
                val inset = 14.dp.toPx()
                detectTapGestures(
                    onDoubleTap = { latest(0f) },
                    onTap = { latest(valueAt(it.y, size.height.toFloat(), inset)) },
                )
            }
            .pointerInput(range) {
                val inset = 14.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { latest(valueAt(it.y, size.height.toFloat(), inset)) },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        latest(valueAt(change.position.y, size.height.toFloat(), inset))
                    },
                )
            },
    ) {
        val inset = 14.dp.toPx()
        val cx = size.width / 2f
        val top = inset
        val bottom = size.height - inset
        fun yOf(v: Float) = top + (range.endInclusive - v) / span * (bottom - top)

        // Grid ticks at every 6 dB.
        var g = range.start
        while (g <= range.endInclusive + 0.01f) {
            val y = yOf(g)
            val w = if (g == 0f) 14.dp.toPx() else 8.dp.toPx()
            drawLine(tick, Offset(cx - w, y), Offset(cx + w, y), strokeWidth = 1.dp.toPx())
            g += 6f
        }
        // Track
        val trackWidth = 4.dp.toPx()
        drawRoundRect(
            color = track,
            topLeft = Offset(cx - trackWidth / 2, top),
            size = Size(trackWidth, bottom - top),
            cornerRadius = CornerRadius(trackWidth / 2),
        )
        // Fill from 0 dB to the value
        val zeroY = yOf(0f)
        val valueY = yOf(value)
        drawLine(accent, Offset(cx, zeroY), Offset(cx, valueY), strokeWidth = trackWidth, cap = StrokeCap.Round)
        // Thumb
        val r = 11.dp.toPx()
        drawCircle(accent, radius = r, center = Offset(cx, valueY))
        drawCircle(thumbInner, radius = r * 0.38f, center = Offset(cx, valueY))
    }
}

/** Frequency response of the current EQ, computed from the same filters the DSP uses. */
@Composable
fun ResponseCurve(params: DspParams, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = if (params.enabled) scheme.primary else scheme.onSurfaceVariant
    val grid = scheme.onSurface.copy(alpha = 0.10f)
    val frequencies = remember {
        val count = 160
        DoubleArray(count) { i -> 20.0 * 10.0.pow(i * log10(20_000.0 / 20.0) / (count - 1)) }
    }
    val response = remember(params) { EqDesign.response(params, frequencies) }
    val maxDb = 15f

    Canvas(modifier.fillMaxWidth().height(140.dp)) {
        val w = size.width
        val h = size.height
        fun yOf(db: Double) = (h / 2f - (db.toFloat().coerceIn(-maxDb, maxDb) / maxDb) * (h / 2f - 4.dp.toPx()))
        val minLog = log10(20.0)
        val maxLog = log10(20_000.0)
        fun xOf(f: Double) = ((log10(f) - minLog) / (maxLog - minLog)).toFloat() * w

        // Grid: 0 / ±6 / ±12 dB and decade lines.
        listOf(-12.0, -6.0, 0.0, 6.0, 12.0).forEach { db ->
            drawLine(
                grid, Offset(0f, yOf(db)), Offset(w, yOf(db)),
                strokeWidth = if (db == 0.0) 1.5.dp.toPx() else 1.dp.toPx(),
                pathEffect = if (db == 0.0) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
        }
        listOf(100.0, 1_000.0, 10_000.0).forEach { f ->
            drawLine(grid, Offset(xOf(f), 0f), Offset(xOf(f), h), strokeWidth = 1.dp.toPx())
        }

        val line = Path()
        val fill = Path()
        frequencies.forEachIndexed { i, f ->
            val x = xOf(f)
            val y = yOf(response[i])
            if (i == 0) {
                line.moveTo(x, y)
                fill.moveTo(x, h / 2f)
                fill.lineTo(x, y)
            } else {
                line.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, h / 2f)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = 0.35f), accent.copy(alpha = 0.02f), accent.copy(alpha = 0.35f))))
        drawPath(line, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
