package com.resono.player

import com.resono.player.domain.model.BackgroundType
import com.resono.player.domain.model.ColorMath
import com.resono.player.domain.model.DARK_SHADES
import com.resono.player.domain.model.GRADIENT_PRESETS
import com.resono.player.domain.model.GradientDirection
import com.resono.player.domain.model.GradientStyle
import com.resono.player.domain.model.LIGHT_SHADES
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.SOLID_COLORS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingBackgroundTest {

    @Test
    fun defaultIsOriginalWithNoColours() {
        val bg = NowPlayingBackground.DEFAULT
        assertEquals(BackgroundType.ORIGINAL, bg.type)
        assertTrue(bg.isOriginal)
        assertTrue(bg.colors.isEmpty())
        assertNull(ColorMath.contrastFor(bg, 0xFFFFB300))
    }

    @Test
    fun encodeDecodeRoundTripKeepsEveryTypesColour() {
        val bg = NowPlayingBackground(
            type = BackgroundType.GRADIENT,
            dark = 0xFF121214,
            light = 0xFFF6F4EF,
            solid = 0xFF00897B,
            gradient = listOf(0xFF0F2027, 0xFF203A43, 0xFF2C5364),
            direction = GradientDirection.DIAGONAL_UP,
            style = GradientStyle.SOFT,
        )
        assertEquals(bg, NowPlayingBackground.decode(bg.encode()))
        // Switching type keeps the other colours for later.
        val dark = bg.copy(type = BackgroundType.DARK)
        assertEquals(listOf(0xFF121214), NowPlayingBackground.decode(dark.encode()).colors)
        assertEquals(bg.gradient, NowPlayingBackground.decode(dark.encode()).gradient)
    }

    @Test
    fun brokenOrOldValuesFallBackToOriginal() {
        assertEquals(NowPlayingBackground.DEFAULT, NowPlayingBackground.decode(null))
        assertEquals(NowPlayingBackground.DEFAULT, NowPlayingBackground.decode(""))
        assertEquals(NowPlayingBackground.DEFAULT, NowPlayingBackground.decode("garbage"))
        assertEquals(NowPlayingBackground.DEFAULT, NowPlayingBackground.decode("v9;DARK;#000000;#FFFFFF;#000000;#000000,#FFFFFF;TOP_BOTTOM;LINEAR"))
        // Unknown enum names and bad colours keep the defaults for just those fields.
        val partial = NowPlayingBackground.decode("v1;SOLID;#zzzzzz;#FFFFFF;#123456;#000000;SIDEWAYS;WAVY")
        assertEquals(BackgroundType.SOLID, partial.type)
        assertEquals(0xFF123456, partial.solid)
        assertEquals(NowPlayingBackground.DEFAULT.dark, partial.dark)
        assertEquals(NowPlayingBackground.DEFAULT.gradient, partial.gradient)
        assertEquals(GradientDirection.TOP_BOTTOM, partial.direction)
        assertEquals(GradientStyle.LINEAR, partial.style)
    }

    @Test
    fun hexHelpers() {
        assertEquals("#1E88E5", ColorMath.hex(0xFF1E88E5))
        assertEquals(0xFF1E88E5, ColorMath.parseHex("#1e88e5"))
        assertNull(ColorMath.parseHex("#12345"))
    }

    @Test
    fun contrastMatchesWcag() {
        assertEquals(21.0, ColorMath.contrast(0xFF000000, 0xFFFFFFFF), 0.01)
        assertEquals(1.0, ColorMath.contrast(0xFF777777, 0xFF777777), 0.001)
    }

    @Test
    fun darkAndWhiteBackgroundsPickReadableText() {
        val white = ColorMath.contrastFor(NowPlayingBackground(type = BackgroundType.WHITE), 0xFFFFB300)!!
        assertTrue(white.darkContent)
        assertTrue(ColorMath.contrast(white.content, 0xFFFFFFFF) >= 7.0)
        assertTrue(ColorMath.contrast(white.contentVariant, 0xFFFFFFFF) >= 4.5)
        // A yellow accent is darkened so the play button still stands out on white.
        assertTrue(ColorMath.contrast(white.accent, 0xFFFFFFFF) >= 3.0)
        assertTrue(ColorMath.contrast(white.onAccent, white.accent) >= 3.0)

        val black = ColorMath.contrastFor(NowPlayingBackground(type = BackgroundType.DARK), 0xFFFFB300)!!
        assertFalse(black.darkContent)
        assertEquals(0xFFFFB300, black.accent)
        assertTrue(ColorMath.contrast(black.contentVariant, 0xFF000000) >= 4.5)
    }

    @Test
    fun everyPaletteColourGetsReadableText() {
        val all = DARK_SHADES.map { NowPlayingBackground(type = BackgroundType.DARK, dark = it.argb) } +
            LIGHT_SHADES.map { NowPlayingBackground(type = BackgroundType.WHITE, light = it.argb) } +
            SOLID_COLORS.map { NowPlayingBackground(type = BackgroundType.SOLID, solid = it.argb) }
        all.forEach { bg ->
            val c = ColorMath.contrastFor(bg, 0xFF7C4DFF)!!
            val color = bg.colors.single()
            assertTrue("${ColorMath.hex(color)} text", ColorMath.contrast(c.content, color) >= 4.5)
            assertTrue("${ColorMath.hex(color)} secondary", ColorMath.contrast(c.contentVariant, color) >= 4.5 || c.contentVariant == c.content)
            assertTrue("${ColorMath.hex(color)} accent", ColorMath.contrast(c.accent, color) >= 3.0)
        }
    }

    @Test
    fun gradientTextReadsOnEveryStop() {
        GRADIENT_PRESETS.forEach { preset ->
            val bg = NowPlayingBackground(type = BackgroundType.GRADIENT, gradient = preset.colors)
            val c = ColorMath.contrastFor(bg, 0xFFFFB300)!!
            val worst = preset.colors.minOf { ColorMath.contrast(c.content, it) }
            assertTrue("${preset.name}: $worst", worst >= 3.0)
        }
    }

    @Test
    fun clashingGradientsGetAVeilThatRestoresContrast() {
        val bg = NowPlayingBackground(type = BackgroundType.GRADIENT, gradient = listOf(0xFF000000, 0xFFFFFFFF))
        val c = ColorMath.contrastFor(bg, 0xFFFFB300)!!
        assertTrue(c.veilAlpha > 0f)
        val worst = bg.gradient.minOf { ColorMath.contrast(c.content, ColorMath.blend(it, c.veil, c.veilAlpha)) }
        assertTrue("worst $worst", worst >= 3.0)
        // Presets are chosen to need no veil.
        GRADIENT_PRESETS.forEach { p ->
            assertEquals(p.name, 0f, ColorMath.contrastFor(NowPlayingBackground(type = BackgroundType.GRADIENT, gradient = p.colors), 0xFFFFB300)!!.veilAlpha, 0f)
        }
    }

    @Test
    fun ensureContrastLeavesGoodColoursAlone() {
        assertEquals(0xFFFFFFFF, ColorMath.ensureContrast(0xFFFFFFFF, 0xFF000000, 4.5))
        val fixed = ColorMath.ensureContrast(0xFFFFFFFF, 0xFFFAFAFA, 4.5)
        assertTrue(ColorMath.contrast(fixed, 0xFFFAFAFA) >= 4.5)
    }

    @Test
    fun hsvRoundTrip() {
        listOf(0xFF1E88E5, 0xFFC62828, 0xFF2E7D32, 0xFFFFFFFF, 0xFF000000, 0xFF7E57C2).forEach { c ->
            val hsv = ColorMath.toHsv(c)
            val back = ColorMath.fromHsv(hsv[0], hsv[1], hsv[2])
            assertTrue(ColorMath.hex(c) + " -> " + ColorMath.hex(back), ColorMath.contrast(c, back) < 1.02)
        }
        assertEquals(0xFFFF0000, ColorMath.fromHsv(0f, 1f, 1f))
        assertEquals(0xFF00FF00, ColorMath.fromHsv(120f, 1f, 1f))
        assertEquals(0xFF0000FF, ColorMath.fromHsv(240f, 1f, 1f))
    }
}
