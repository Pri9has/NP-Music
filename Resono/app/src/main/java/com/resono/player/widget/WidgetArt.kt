package com.resono.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.resono.player.R
import com.resono.player.domain.model.ColorMath
import com.resono.player.domain.model.GradientDirection
import com.resono.player.domain.model.GradientStyle
import com.resono.player.domain.model.WidgetFill
import com.resono.player.domain.model.WidgetPalette
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the widget images: the card background (painted exactly like the Now Playing
 * background), the rounded cover, the vinyl record with its tonearm, and the record
 * label for each step of the spin. Everything is drawn in software into bitmaps that
 * RemoteViews can carry.
 */
internal object WidgetArt {

    /** Space around the card for its glow, in dp. Layout paddings include it. */
    const val GLOW_DP = 4f

    /** Pixels per dp for widget bitmaps: sharp on every screen, small enough for the widget memory limit. */
    fun scale(context: Context): Float = min(context.resources.displayMetrics.density, 2f)

    private fun Long.argb(): Int = toInt()

    private fun withAlpha(color: Int, alpha: Float): Int =
        Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), Color.red(color), Color.green(color), Color.blue(color))

    // region Card background

    /**
     * The card for a widget of [widthPx] × [heightPx]: rounded, filled with the Now
     * Playing background for [palette], with a thin accent edge and a soft accent glow
     * around it (stronger at the bottom left, like light catching the edge).
     */
    fun background(widthPx: Int, heightPx: Int, s: Float, palette: WidgetPalette, cornerDp: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx.coerceAtLeast(8), heightPx.coerceAtLeast(8), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val glow = GLOW_DP * s
        val card = RectF(glow, glow, bitmap.width - glow, bitmap.height - glow)
        val radius = min(cornerDp * s, min(card.width(), card.height()) / 2f)
        val shape = Path().apply { addRoundRect(card, radius, radius, Path.Direction.CW) }
        val accent = palette.accent.argb()
        val content = palette.content.argb()

        // Glow outside the card.
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * s
            maskFilter = BlurMaskFilter(glow * 0.9f, BlurMaskFilter.Blur.NORMAL)
            shader = LinearGradient(
                card.left, card.bottom, card.right, card.top,
                intArrayOf(withAlpha(accent, 0.85f), withAlpha(accent, 0.35f), withAlpha(accent, 0.05f)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(shape, glowPaint)

        // The background itself.
        canvas.save()
        canvas.clipPath(shape)
        paintFill(canvas, card, palette.fill)
        // A faint sheen at the top, like glass.
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, card.top, 0f, card.top + card.height() * 0.45f,
                withAlpha(Color.WHITE, if (palette.darkContent) 0.10f else 0.05f), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(card, sheen)
        canvas.restore()

        // Thin edge: accent at the bottom left fading to a hairline at the top right.
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.1f * s
            shader = LinearGradient(
                card.left, card.bottom, card.right, card.top,
                intArrayOf(withAlpha(accent, 0.95f), withAlpha(accent, 0.4f), withAlpha(content, 0.14f)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        val inset = edge.strokeWidth / 2f
        val edgeRect = RectF(card.left + inset, card.top + inset, card.right - inset, card.bottom - inset)
        canvas.drawRoundRect(edgeRect, radius - inset, radius - inset, edge)
        return bitmap
    }

    /** [from] with [to] laid over it at opacity [t]: one step of a colour fade between two cards. */
    fun blend(from: Bitmap, to: Bitmap, t: Float): Bitmap {
        val out = from.copy(Bitmap.Config.ARGB_8888, true)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (t.coerceIn(0f, 1f) * 255).roundToInt() }
        Canvas(out).drawBitmap(to, 0f, 0f, paint)
        return out
    }

    /** Paints [fill] into [area] the way the Now Playing screen paints its background. */
    private fun paintFill(canvas: Canvas, area: RectF, fill: WidgetFill) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        when (fill) {
            is WidgetFill.Original -> {
                // drawOriginalBackground: the theme colour with the cover tint fading down from the top.
                val base = fill.base.argb()
                val tint = fill.tint.argb()
                paint.color = base
                canvas.drawRect(area, paint)
                paint.shader = LinearGradient(
                    0f, area.top, 0f, area.bottom,
                    intArrayOf(withAlpha(tint, 0.42f), withAlpha(tint, 0.10f), withAlpha(base, 1f)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(area, paint)
            }
            is WidgetFill.Custom -> {
                val background = fill.background
                val colors = background.colors.map { it.argb() }
                if (colors.isEmpty()) return
                val (start, end) = gradientLine(background.direction, area)
                when {
                    colors.size == 1 -> {
                        paint.color = colors[0]
                        canvas.drawRect(area, paint)
                    }
                    background.style == GradientStyle.LINEAR -> {
                        paint.shader = LinearGradient(start[0], start[1], end[0], end[1], colors.toIntArray(), null, Shader.TileMode.CLAMP)
                        canvas.drawRect(area, paint)
                    }
                    background.style == GradientStyle.RADIAL -> {
                        val radius = hypot(end[0] - start[0], end[1] - start[1]).coerceAtLeast(1f)
                        paint.shader = RadialGradient(start[0], start[1], radius, colors.toIntArray(), null, Shader.TileMode.CLAMP)
                        canvas.drawRect(area, paint)
                    }
                    else -> softGlow(canvas, area, colors, start, end)
                }
                if (fill.veilAlpha > 0.001f) {
                    paint.shader = null
                    paint.color = withAlpha(fill.veil.argb(), fill.veilAlpha)
                    canvas.drawRect(area, paint)
                }
            }
        }
    }

    private fun gradientLine(direction: GradientDirection, a: RectF): Pair<FloatArray, FloatArray> = when (direction) {
        GradientDirection.TOP_BOTTOM -> floatArrayOf(a.centerX(), a.top) to floatArrayOf(a.centerX(), a.bottom)
        GradientDirection.LEFT_RIGHT -> floatArrayOf(a.left, a.centerY()) to floatArrayOf(a.right, a.centerY())
        GradientDirection.DIAGONAL_DOWN -> floatArrayOf(a.left, a.top) to floatArrayOf(a.right, a.bottom)
        GradientDirection.DIAGONAL_UP -> floatArrayOf(a.left, a.bottom) to floatArrayOf(a.right, a.top)
    }

    /** The player's "Soft glow" style: a calm blend plus a large glow of each colour along the direction. */
    private fun softGlow(canvas: Canvas, area: RectF, colors: List<Int>, start: FloatArray, end: FloatArray) {
        val average = ColorMath.average(colors.map { it.toLong() and 0xFFFFFFFFL })
        val softened = colors.map { ColorMath.blend(it.toLong() and 0xFFFFFFFFL, average, 0.45f).argb() }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(start[0], start[1], end[0], end[1], softened.toIntArray(), null, Shader.TileMode.CLAMP)
        canvas.drawRect(area, paint)
        val radius = max(area.width(), area.height()) * 0.62f
        val dx = end[0] - start[0]
        val dy = end[1] - start[1]
        val length = hypot(dx, dy).coerceAtLeast(1f)
        val px = -dy / length
        val py = dx / length
        colors.forEachIndexed { i, c ->
            val t = if (colors.size == 1) 0.5f else i / (colors.size - 1f)
            val side = (if (i % 2 == 0) 1f else -1f) * area.width() * 0.18f
            val cx = start[0] + dx * t + px * side
            val cy = start[1] + dy * t + py * side
            paint.shader = RadialGradient(cx, cy, radius, withAlpha(c, 0.85f), withAlpha(c, 0f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius, paint)
        }
    }

    // endregion

    // region Cover

    /**
     * The cover as a rounded square of [sizePx]. Like everywhere in the app, the whole
     * image is shown (fitted, never cropped or stretched). Without artwork, the app icon
     * on a dark tile with an accent tint.
     */
    fun cover(context: Context, art: Bitmap?, sizePx: Int, radiusPx: Float, accent: Long): Bitmap {
        val size = sizePx.coerceAtLeast(16)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        val clip = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
        canvas.clipPath(clip)
        if (art == null) {
            drawPlaceholder(context, canvas, rect, accent)
        } else {
            canvas.drawColor(0xFF16161B.toInt())
            val fit = min(size / art.width.toFloat(), size / art.height.toFloat())
            val w = art.width * fit
            val h = art.height * fit
            val dst = RectF((size - w) / 2f, (size - h) / 2f, (size + w) / 2f, (size + h) / 2f)
            canvas.drawBitmap(art, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return bitmap
    }

    private fun drawPlaceholder(context: Context, canvas: Canvas, rect: RectF, accent: Long) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            withAlpha(accent.argb(), 0.35f), 0xFF101014.toInt(),
            Shader.TileMode.CLAMP,
        )
        canvas.drawColor(0xFF101014.toInt())
        canvas.drawRect(rect, paint)
        val icon = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_foreground) ?: return
        val side = (rect.width() * 0.9f).roundToInt().coerceAtLeast(8)
        val bmp = icon.toBitmap(side, side)
        val left = rect.centerX() - side / 2f
        val top = rect.centerY() - side / 2f
        canvas.drawBitmap(bmp, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // endregion

    // region Vinyl

    /** Width of the vinyl area for a record of diameter `d` (room for the tonearm on the right). */
    const val VINYL_WIDTH_RATIO = 1.25f

    /** Record label diameter as a fraction of the record. */
    const val LABEL_RATIO = 0.42f

    /** Spin steps per turn (shown 100 ms apart: one turn in 1.8 s, like a record at 33⅓ rpm). */
    const val SPIN_FRAMES = 18

    /**
     * The record (grooves, sheen, a thin accent ring around the label) and the tonearm,
     * which rests on the record while playing and swings off it when paused. The label
     * itself is drawn separately so it can spin.
     */
    fun disc(diameterPx: Int, s: Float, accent: Long, playing: Boolean): Bitmap {
        val d = diameterPx.coerceAtLeast(24).toFloat()
        val width = (d * VINYL_WIDTH_RATIO).roundToInt()
        val bitmap = Bitmap.createBitmap(width, d.roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = d / 2f
        val cy = d / 2f
        val r = d / 2f - 1f
        val labelR = d * LABEL_RATIO / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

        // Soft shadow under the record.
        paint.color = 0x66000000
        paint.maskFilter = BlurMaskFilter(d * 0.04f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawCircle(cx + d * 0.01f, cy + d * 0.02f, r, paint)
        paint.maskFilter = null

        // Vinyl.
        paint.shader = RadialGradient(cx, cy, r, intArrayOf(0xFF202024.toInt(), 0xFF0E0E10.toInt(), 0xFF060607.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // Grooves.
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(0.6f, 0.45f * s) }
        var gr = labelR * 1.12f
        var i = 0
        while (gr < r * 0.97f) {
            groove.color = if (i % 3 == 0) 0x24FFFFFF else 0x12FFFFFF
            canvas.drawCircle(cx, cy, gr, groove)
            gr += max(1.4f, 1.1f * s)
            i++
        }

        // Light reflections (they stay put while the record turns, like real vinyl).
        paint.shader = SweepGradient(
            cx, cy,
            intArrayOf(0x00FFFFFF, 0x2EFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x24FFFFFF, 0x00FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.10f, 0.20f, 0.52f, 0.60f, 0.70f, 1f),
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // Rim and the ring around the label.
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        ring.strokeWidth = 0.8f * s
        ring.color = 0x2EFFFFFF
        canvas.drawCircle(cx, cy, r - ring.strokeWidth, ring)
        ring.strokeWidth = 1.4f * s
        ring.color = withAlpha(accent.argb(), 0.9f)
        canvas.drawCircle(cx, cy, labelR + 1.6f * s, ring)

        drawTonearm(canvas, d, width.toFloat(), s, accent.argb(), playing)
        return bitmap
    }

    private fun drawTonearm(canvas: Canvas, d: Float, width: Float, s: Float, accent: Int, playing: Boolean) {
        val pivotX = width - d * 0.13f
        val pivotY = d * 0.13f
        val angle = if (playing) 20f else 2f
        canvas.save()
        canvas.rotate(angle, pivotX, pivotY)

        // Counterweight behind the pivot.
        val metal = Paint(Paint.ANTI_ALIAS_FLAG)
        metal.color = 0xFF2A2A2F.toInt()
        canvas.drawRoundRect(RectF(pivotX - d * 0.035f, pivotY - d * 0.13f, pivotX + d * 0.035f, pivotY - d * 0.05f), d * 0.015f, d * 0.015f, metal)

        // Arm: a straight tube with a short angled end.
        val elbowX = pivotX - d * 0.015f
        val elbowY = pivotY + d * 0.50f
        val headX = elbowX - d * 0.10f
        val headY = elbowY + d * 0.15f
        val arm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = d * 0.026f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = LinearGradient(pivotX, pivotY, headX, headY, 0xFFE4E4EA.toInt(), 0xFF8C8C95.toInt(), Shader.TileMode.CLAMP)
        }
        val path = Path().apply {
            moveTo(pivotX, pivotY)
            lineTo(elbowX, elbowY)
            lineTo(headX, headY)
        }
        canvas.drawPath(path, arm)

        // Headshell in the accent colour.
        canvas.save()
        val headAngle = Math.toDegrees(kotlin.math.atan2((headY - elbowY).toDouble(), (headX - elbowX).toDouble())).toFloat()
        canvas.rotate(headAngle - 90f, headX, headY)
        val shell = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawRoundRect(RectF(headX - d * 0.035f, headY - d * 0.01f, headX + d * 0.035f, headY + d * 0.075f), d * 0.012f, d * 0.012f, shell)
        shell.color = 0xFF1A1A1E.toInt()
        canvas.drawRect(RectF(headX - d * 0.008f, headY + d * 0.06f, headX + d * 0.008f, headY + d * 0.085f), shell)
        canvas.restore()

        // Pivot: dark base with an accent bearing.
        val base = Paint(Paint.ANTI_ALIAS_FLAG)
        base.color = 0xFF1C1C21.toInt()
        canvas.drawCircle(pivotX, pivotY, d * 0.085f, base)
        base.style = Paint.Style.STROKE
        base.strokeWidth = 1.2f * s
        base.color = withAlpha(accent, 0.7f)
        canvas.drawCircle(pivotX, pivotY, d * 0.085f, base)
        base.style = Paint.Style.FILL
        base.color = accent
        canvas.drawCircle(pivotX, pivotY, d * 0.045f, base)
        base.color = 0xFF1C1C21.toInt()
        canvas.drawCircle(pivotX, pivotY, d * 0.016f, base)
        canvas.restore()
    }

    /**
     * The record label (the cover cut to a circle, with a spindle hole) turned by
     * [degrees]. Labels for every spin step make the record turn on the home screen.
     */
    fun label(context: Context, art: Bitmap?, sizePx: Int, degrees: Float, accent: Long): Bitmap {
        val size = sizePx.coerceAtLeast(12)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2f
        val circle = Path().apply { addCircle(c, c, c, Path.Direction.CW) }
        canvas.clipPath(circle)
        canvas.save()
        canvas.rotate(degrees, c, c)
        if (art != null) {
            // Fill the circle (a label is round, so the square cover is trimmed to it).
            val side = min(art.width, art.height)
            val src = Rect((art.width - side) / 2, (art.height - side) / 2, (art.width + side) / 2, (art.height + side) / 2)
            canvas.drawBitmap(art, src, RectF(0f, 0f, size.toFloat(), size.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } else {
            drawPlaceholder(context, canvas, RectF(0f, 0f, size.toFloat(), size.toFloat()), accent)
        }
        canvas.restore()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Gentle shading towards the edge.
        paint.shader = RadialGradient(c, c, c, intArrayOf(0x00000000, 0x00000000, 0x55000000), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(c, c, c, paint)
        paint.shader = null
        // Spindle hole.
        paint.color = 0xFF0B0B0D.toInt()
        canvas.drawCircle(c, c, size * 0.07f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, size * 0.012f)
        paint.color = 0x55FFFFFF
        canvas.drawCircle(c, c, size * 0.07f, paint)
        return bitmap
    }

    /** All spin steps of the label, evenly spaced over one turn. */
    fun labelFrames(context: Context, art: Bitmap?, sizePx: Int, accent: Long): List<Bitmap> =
        List(SPIN_FRAMES) { i -> label(context, art, sizePx, i * 360f / SPIN_FRAMES, accent) }

    // endregion
}
