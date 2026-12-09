package com.resono.player

import com.resono.player.domain.model.BackgroundType
import com.resono.player.domain.model.ColorMath
import com.resono.player.domain.model.GradientDirection
import com.resono.player.domain.model.GradientStyle
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.ThemeColors
import com.resono.player.domain.model.WidgetFill
import com.resono.player.domain.model.WidgetPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPaletteTest {

    private val premiumDark = ThemeColors(
        background = 0xFF0E0E12,
        onBackground = 0xFFF2F2F5,
        onSurfaceVariant = 0xFFA3A3B2,
        primary = 0xFFF5B544,
        onPrimary = 0xFF16120A,
    )

    @Test
    fun originalUsesTheThemeAndTheCoverTint() {
        val p = WidgetPalette.resolve(NowPlayingBackground.DEFAULT, premiumDark, tint = 0xFF3366CC)
        assertEquals(WidgetFill.Original(0xFF0E0E12, 0xFF3366CC), p.fill)
        assertEquals(premiumDark.onBackground, p.content)
        assertEquals(premiumDark.onSurfaceVariant, p.contentVariant)
        assertEquals(premiumDark.primary, p.accent)
        assertEquals(premiumDark.onPrimary, p.onAccent)
        assertFalse(p.darkContent)
    }

    @Test
    fun originalWithoutCoverColourFallsBackToTheAccentLikeThePlayer() {
        val p = WidgetPalette.resolve(NowPlayingBackground.DEFAULT, premiumDark, tint = null)
        assertEquals(premiumDark.primary, (p.fill as WidgetFill.Original).tint)
    }

    @Test
    fun customBackgroundGetsThePlayersContrastColours() {
        val white = NowPlayingBackground(type = BackgroundType.WHITE, light = 0xFFFFFFFF)
        val p = WidgetPalette.resolve(white, premiumDark, tint = 0xFF3366CC)
        val expected = ColorMath.contrastFor(white, premiumDark.primary)!!
        assertTrue(p.darkContent)
        assertEquals(expected.content, p.content)
        assertEquals(expected.contentVariant, p.contentVariant)
        assertEquals(expected.accent, p.accent)
        assertEquals(expected.onAccent, p.onAccent)
        // The amber accent is deepened so the play button stays visible on white.
        assertTrue(ColorMath.contrast(p.accent, 0xFFFFFFFF) >= 3.0)
        assertTrue(ColorMath.contrast(p.content, 0xFFFFFFFF) >= 4.5)
    }

    @Test
    fun amoledBlackKeepsLightContent() {
        val black = NowPlayingBackground(type = BackgroundType.DARK, dark = 0xFF000000)
        val p = WidgetPalette.resolve(black, premiumDark, tint = null)
        assertFalse(p.darkContent)
        assertEquals(WidgetFill.Custom(black, 0xFF000000, 0f), p.fill)
    }

    @Test
    fun gradientKeepsItsColoursDirectionAndStyle() {
        val gradient = NowPlayingBackground(
            type = BackgroundType.GRADIENT,
            gradient = listOf(0xFF00C9A7, 0xFF845EC2, 0xFF1A2980),
            direction = GradientDirection.DIAGONAL_UP,
            style = GradientStyle.RADIAL,
        )
        val fill = WidgetPalette.resolve(gradient, premiumDark, tint = null).fill as WidgetFill.Custom
        assertEquals(gradient.gradient, fill.background.colors)
        assertEquals(GradientDirection.DIAGONAL_UP, fill.background.direction)
        assertEquals(GradientStyle.RADIAL, fill.background.style)
    }

    @Test
    fun theCoverTintOnlyMattersForOriginal() {
        val solid = NowPlayingBackground(type = BackgroundType.SOLID, solid = 0xFF3949AB)
        assertEquals(
            WidgetPalette.resolve(solid, premiumDark, tint = 0xFF112233),
            WidgetPalette.resolve(solid, premiumDark, tint = 0xFFAABBCC),
        )
        assertNotEquals(
            WidgetPalette.resolve(NowPlayingBackground.DEFAULT, premiumDark, tint = 0xFF112233),
            WidgetPalette.resolve(NowPlayingBackground.DEFAULT, premiumDark, tint = 0xFFAABBCC),
        )
    }

    @Test
    fun lightThemeOriginalHasDarkContent() {
        val softLight = premiumDark.copy(background = 0xFFF6F5F2, onBackground = 0xFF1B1B1F, onSurfaceVariant = 0xFF5E5E66)
        assertTrue(WidgetPalette.resolve(NowPlayingBackground.DEFAULT, softLight, tint = null).darkContent)
    }
}
