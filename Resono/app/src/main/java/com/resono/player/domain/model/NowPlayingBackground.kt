package com.resono.player.domain.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class BackgroundType(val label: String, val description: String) {
    ORIGINAL("Original", "Follows the colours of each song's cover"),
    DARK("Dark", "AMOLED black and deep dark shades"),
    WHITE("White", "Pure white and soft light shades"),
    SOLID("Solid", "One colour of your choice"),
    GRADIENT("Gradient", "Two to four colours blended together"),
}

enum class GradientDirection(val label: String) {
    TOP_BOTTOM("Top to bottom"),
    LEFT_RIGHT("Left to right"),
    DIAGONAL_DOWN("Diagonal down"),
    DIAGONAL_UP("Diagonal up"),
}

enum class GradientStyle(val label: String) {
    LINEAR("Linear"),
    RADIAL("Radial"),
    SOFT("Soft glow"),
}

data class NamedColor(val name: String, val argb: Long)

data class GradientPreset(val name: String, val colors: List<Long>)

/**
 * The Now Playing background for one display mode (pure Kotlin, unit-tested).
 * Each type remembers its own last colour, so switching from Dark to Solid and back
 * keeps the chosen shade. [ORIGINAL][BackgroundType.ORIGINAL] is the default: the
 * cover-coloured background the player always had.
 */
data class NowPlayingBackground(
    val type: BackgroundType = BackgroundType.ORIGINAL,
    val dark: Long = DARK_SHADES.first().argb,
    val light: Long = LIGHT_SHADES.first().argb,
    val solid: Long = SOLID_COLORS.first().argb,
    val gradient: List<Long> = GRADIENT_PRESETS.first().colors,
    val direction: GradientDirection = GradientDirection.TOP_BOTTOM,
    val style: GradientStyle = GradientStyle.LINEAR,
) {
    val isOriginal: Boolean get() = type == BackgroundType.ORIGINAL

    /** The colours drawn, top/start first (empty for Original). */
    val colors: List<Long>
        get() = when (type) {
            BackgroundType.ORIGINAL -> emptyList()
            BackgroundType.DARK -> listOf(dark)
            BackgroundType.WHITE -> listOf(light)
            BackgroundType.SOLID -> listOf(solid)
            BackgroundType.GRADIENT -> gradient
        }

    fun encode(): String = listOf(
        VERSION,
        type.name,
        ColorMath.hex(dark),
        ColorMath.hex(light),
        ColorMath.hex(solid),
        gradient.joinToString(",") { ColorMath.hex(it) },
        direction.name,
        style.name,
    ).joinToString(";")

    companion object {
        private const val VERSION = "v1"
        const val MIN_STOPS = 2
        const val MAX_STOPS = 4
        val DEFAULT = NowPlayingBackground()

        /** Reads a stored background; anything unreadable falls back to the default (Original). */
        fun decode(text: String?): NowPlayingBackground {
            if (text.isNullOrBlank()) return DEFAULT
            val parts = text.split(';')
            if (parts.size < 8 || parts[0] != VERSION) return DEFAULT
            val d = DEFAULT
            val stops = parts[5].split(',').mapNotNull { ColorMath.parseHex(it) }
            return NowPlayingBackground(
                type = BackgroundType.entries.firstOrNull { it.name == parts[1] } ?: d.type,
                dark = ColorMath.parseHex(parts[2]) ?: d.dark,
                light = ColorMath.parseHex(parts[3]) ?: d.light,
                solid = ColorMath.parseHex(parts[4]) ?: d.solid,
                gradient = if (stops.size in MIN_STOPS..MAX_STOPS) stops else d.gradient,
                direction = GradientDirection.entries.firstOrNull { it.name == parts[6] } ?: d.direction,
                style = GradientStyle.entries.firstOrNull { it.name == parts[7] } ?: d.style,
            )
        }
    }
}

/** How text, icons and controls should look on a background. */
data class BackgroundContrast(
    /** True when dark text reads better than white. */
    val darkContent: Boolean,
    /** Main text and icon colour. */
    val content: Long,
    /** Secondary text colour, still at least 4.5:1 on the background. */
    val contentVariant: Long,
    /** The accent, adjusted to stand out (≥ 3:1) on the background. */
    val accent: Long,
    /** Text colour on top of [accent] (the play button). */
    val onAccent: Long,
    /** The colour the background averages to; used for scrims and menus. */
    val base: Long,
    /**
     * A see-through layer drawn over gradients whose colours are too far apart for any
     * one text colour (say, black to white), so text keeps at least 3:1 everywhere.
     * Transparent (alpha 0) for every other background.
     */
    val veil: Long = 0xFF000000L,
    val veilAlpha: Float = 0f,
)

/** Colour maths for backgrounds and contrast (WCAG relative luminance), on 0xAARRGGBB values. */
object ColorMath {
    const val DARK_TEXT = 0xFF121216L
    const val LIGHT_TEXT = 0xFFF5F5F7L

    private fun channel(argb: Long, shift: Int): Int = ((argb shr shift) and 0xFF).toInt()
    fun red(argb: Long) = channel(argb, 16)
    fun green(argb: Long) = channel(argb, 8)
    fun blue(argb: Long) = channel(argb, 0)

    fun rgb(r: Int, g: Int, b: Int): Long =
        (0xFFL shl 24) or (r.coerceIn(0, 255).toLong() shl 16) or (g.coerceIn(0, 255).toLong() shl 8) or b.coerceIn(0, 255).toLong()

    fun hex(argb: Long): String = "#%02X%02X%02X".format(red(argb), green(argb), blue(argb))

    fun parseHex(text: String): Long? {
        val t = text.trim().removePrefix("#")
        if (t.length != 6) return null
        return t.toLongOrNull(16)?.let { 0xFF000000L or it }
    }

    fun luminance(argb: Long): Double {
        fun lin(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(red(argb)) + 0.7152 * lin(green(argb)) + 0.0722 * lin(blue(argb))
    }

    fun contrast(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun blend(a: Long, b: Long, t: Float): Long {
        val f = t.coerceIn(0f, 1f)
        fun mix(x: Int, y: Int) = Math.round(x + (y - x) * f)
        return rgb(mix(red(a), red(b)), mix(green(a), green(b)), mix(blue(a), blue(b)))
    }

    fun average(colors: List<Long>): Long {
        if (colors.isEmpty()) return 0xFF000000L
        return rgb(
            colors.sumOf { red(it) } / colors.size,
            colors.sumOf { green(it) } / colors.size,
            colors.sumOf { blue(it) } / colors.size,
        )
    }

    /**
     * Moves [fg] towards black or white (whichever raises the contrast) until it reaches
     * [minRatio] against [bg]; returns it unchanged if it already does.
     */
    fun ensureContrast(fg: Long, bg: Long, minRatio: Double): Long {
        if (contrast(fg, bg) >= minRatio) return fg
        val target = if (luminance(bg) > 0.18) 0xFF000000L else 0xFFFFFFFFL
        var step = 0.1f
        while (step <= 1.0001f) {
            val c = blend(fg, target, step)
            if (contrast(c, bg) >= minRatio) return c
            step += 0.1f
        }
        return target
    }

    /** Text colours and accent for [background]; for gradients, the choice that reads best on every colour. */
    fun contrastFor(background: NowPlayingBackground, accent: Long): BackgroundContrast? {
        val raw = background.colors
        if (raw.isEmpty()) return null
        val darkScore = raw.minOf { contrast(DARK_TEXT, it) }
        val lightScore = raw.minOf { contrast(LIGHT_TEXT, it) }
        val dark = darkScore > lightScore
        // Softened black/white first; pure black/white for mid-tones that need every bit of contrast.
        val content = listOf(if (dark) DARK_TEXT else LIGHT_TEXT, if (dark) 0xFF000000L else 0xFFFFFFFFL)
            .firstOrNull { c -> raw.all { contrast(c, it) >= 4.5 } }
            ?: if (dark) 0xFF000000L else 0xFFFFFFFFL
        // Gradients spanning dark and light colours get a veil that pulls the outliers towards readability.
        val veil = if (dark) 0xFFFFFFFFL else 0xFF000000L
        var veilAlpha = 0f
        while (veilAlpha < MAX_VEIL && raw.any { contrast(content, blend(it, veil, veilAlpha)) < 3.0 }) veilAlpha += 0.05f
        val colors = if (veilAlpha > 0f) raw.map { blend(it, veil, veilAlpha) } else raw
        val base = average(colors)
        // Secondary text: a step towards the background, but never below 4.5:1 on any colour.
        var variant = blend(content, base, 0.34f)
        if (colors.any { contrast(variant, it) < 4.5 }) variant = blend(content, base, 0.18f)
        if (colors.any { contrast(variant, it) < 4.5 }) variant = content
        val accentFixed = ensureContrast(accent, base, 3.0)
        val onAccent = if (contrast(DARK_TEXT, accentFixed) > contrast(0xFFFFFFFFL, accentFixed)) DARK_TEXT else 0xFFFFFFFFL
        return BackgroundContrast(dark, content, variant, accentFixed, onAccent, base, veil, veilAlpha)
    }

    private const val MAX_VEIL = 0.6f

    /** Hue (0–360), saturation and value (0–1) of a colour, for the colour picker. */
    fun toHsv(argb: Long): FloatArray {
        val r = red(argb) / 255f
        val g = green(argb) / 255f
        val b = blue(argb) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val hue = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val saturation = if (maxC == 0f) 0f else delta / maxC
        return floatArrayOf(hue, saturation, maxC)
    }

    fun fromHsv(hue: Float, saturation: Float, value: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1 - abs((h / 60f) % 2f - 1))
        val m = v - c
        val (r, g, b) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return rgb(Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255))
    }
}

val DARK_SHADES = listOf(
    NamedColor("AMOLED Black", 0xFF000000),
    NamedColor("Deep Black", 0xFF08080B),
    NamedColor("Charcoal", 0xFF121214),
    NamedColor("Graphite", 0xFF1C1C1F),
    NamedColor("Slate", 0xFF1A1F27),
    NamedColor("Midnight", 0xFF0B1020),
    NamedColor("Deep Navy", 0xFF0A1628),
    NamedColor("Espresso", 0xFF1B1310),
    NamedColor("Forest Night", 0xFF0C1913),
    NamedColor("Plum", 0xFF1A0F1F),
)

val LIGHT_SHADES = listOf(
    NamedColor("Pure White", 0xFFFFFFFF),
    NamedColor("Snow", 0xFFFAFAFA),
    NamedColor("Paper", 0xFFF6F4EF),
    NamedColor("Cream", 0xFFFBF5E6),
    NamedColor("Mist", 0xFFEEF1F5),
    NamedColor("Pearl", 0xFFF2F0F7),
    NamedColor("Cloud", 0xFFE6E6EB),
    NamedColor("Blush", 0xFFFBEDEF),
    NamedColor("Mint", 0xFFECF6F0),
    NamedColor("Sky", 0xFFEAF3FB),
)

val SOLID_COLORS = listOf(
    NamedColor("Indigo", 0xFF3949AB),
    NamedColor("Crimson", 0xFFC62828),
    NamedColor("Coral", 0xFFFF6F61),
    NamedColor("Tangerine", 0xFFF57C00),
    NamedColor("Amber", 0xFFFFB300),
    NamedColor("Olive", 0xFF827717),
    NamedColor("Emerald", 0xFF2E7D32),
    NamedColor("Teal", 0xFF00897B),
    NamedColor("Cyan", 0xFF00ACC1),
    NamedColor("Azure", 0xFF1E88E5),
    NamedColor("Navy", 0xFF1A237E),
    NamedColor("Violet", 0xFF7E57C2),
    NamedColor("Purple", 0xFF8E24AA),
    NamedColor("Magenta", 0xFFD81B60),
    NamedColor("Rose", 0xFFF48FB1),
    NamedColor("Sand", 0xFFD7C4A3),
    NamedColor("Steel", 0xFF546E7A),
    NamedColor("Wine", 0xFF5D1A2E),
)

val GRADIENT_PRESETS = listOf(
    GradientPreset("Sunset", listOf(0xFFFF5F6D, 0xFFFFC371)),
    GradientPreset("Ocean", listOf(0xFF1A2980, 0xFF1F7A8C)),
    GradientPreset("Aurora", listOf(0xFF00C9A7, 0xFF845EC2)),
    GradientPreset("Midnight", listOf(0xFF0F2027, 0xFF203A43, 0xFF2C5364)),
    GradientPreset("Neon", listOf(0xFFFC00FF, 0xFF00DBDE)),
    GradientPreset("Forest", listOf(0xFF0B3D2E, 0xFF2F7D5B)),
    GradientPreset("Ember", listOf(0xFF2B0A0A, 0xFFB31217, 0xFFE52D27)),
    GradientPreset("Lavender", listOf(0xFFE0C3FC, 0xFF8EC5FC)),
    GradientPreset("Royal", listOf(0xFF141E30, 0xFF243B55)),
    GradientPreset("Peach", listOf(0xFFFFECD2, 0xFFFCB69F)),
    GradientPreset("Cherry", listOf(0xFFEB3349, 0xFFF45C43)),
    GradientPreset("Mono", listOf(0xFF000000, 0xFF434343)),
)
