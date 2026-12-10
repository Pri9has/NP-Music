package com.resono.player.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.resono.player.domain.model.AccentColor
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.ThemeStyle

private data class Palette(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
)

private fun paletteFor(theme: ThemeStyle): Palette = when (theme) {
    ThemeStyle.PREMIUM_DARK -> Palette(Color(0xFF0E0E12), Color(0xFF16161D), Color(0xFF22222B), Color(0xFFF2F2F5), Color(0xFFA3A3B2), Color(0xFF34343F))
    ThemeStyle.MINIMAL_BLACK -> Palette(Color(0xFF000000), Color(0xFF000000), Color(0xFF151515), Color(0xFFFFFFFF), Color(0xFF9A9A9A), Color(0xFF2A2A2A))
    ThemeStyle.AMOLED_BLACK -> Palette(Color(0xFF000000), Color(0xFF0A0A0C), Color(0xFF17171B), Color(0xFFF2F2F5), Color(0xFFA0A0AC), Color(0xFF2C2C33))
    ThemeStyle.MIDNIGHT_PURPLE -> Palette(Color(0xFF0E0A18), Color(0xFF171026), Color(0xFF241A38), Color(0xFFF1ECFA), Color(0xFFB0A5C8), Color(0xFF3A2E52))
    ThemeStyle.OCEAN_BLUE -> Palette(Color(0xFF06111B), Color(0xFF0C1B29), Color(0xFF13293B), Color(0xFFE9F3FA), Color(0xFF9DB3C4), Color(0xFF233D52))
    ThemeStyle.SUNSET -> Palette(Color(0xFF170C0D), Color(0xFF221314), Color(0xFF321D1C), Color(0xFFFBEDE8), Color(0xFFC9A9A0), Color(0xFF4A2D2A))
    ThemeStyle.FOREST -> Palette(Color(0xFF08120D), Color(0xFF0F1D16), Color(0xFF182B21), Color(0xFFEAF5EE), Color(0xFFA3BBAD), Color(0xFF2A4236))
    ThemeStyle.CRIMSON -> Palette(Color(0xFF14080A), Color(0xFF1F0E12), Color(0xFF2E161B), Color(0xFFFBECEE), Color(0xFFC9A3AA), Color(0xFF4A252C))
    ThemeStyle.GRAPHITE -> Palette(Color(0xFF121417), Color(0xFF1A1D21), Color(0xFF25292E), Color(0xFFEEF1F4), Color(0xFFA5ADB6), Color(0xFF353B42))
    ThemeStyle.MOCHA -> Palette(Color(0xFF14100D), Color(0xFF1E1813), Color(0xFF2B231C), Color(0xFFF6EEE7), Color(0xFFBFAE9F), Color(0xFF41352B))
    // The photo theme's solid colours (widgets, and under the photo while it loads).
    ThemeStyle.PHOTO -> Palette(Color(0xFF0E0E12), Color(0xFF16161D), Color(0xFF22222B), Color(0xFFF2F2F5), Color(0xFFC4C4CE), Color(0xFF3A3A46))
    ThemeStyle.SOFT_LIGHT -> Palette(Color(0xFFF6F5F2), Color(0xFFFFFFFF), Color(0xFFECEAE5), Color(0xFF1B1B1F), Color(0xFF5E5E66), Color(0xFFD3D1CB))
    ThemeStyle.PASTEL -> Palette(Color(0xFFFBF6FF), Color(0xFFFFFFFF), Color(0xFFF0E7FA), Color(0xFF231C2B), Color(0xFF6A5F78), Color(0xFFDCCFEA))
    ThemeStyle.SAND -> Palette(Color(0xFFF7F1E8), Color(0xFFFFFBF5), Color(0xFFEEE5D8), Color(0xFF221C14), Color(0xFF6B5F50), Color(0xFFD8CCBB))
}

private fun Color.contrastingContent(): Color = if (luminance() > 0.45f) Color(0xFF16120A) else Color.White

private fun buildScheme(settings: AppSettings): ColorScheme {
    val p = paletteFor(settings.theme)
    val accent = when (settings.theme) {
        ThemeStyle.MINIMAL_BLACK -> Color.White
        ThemeStyle.PHOTO -> Color(settings.photoAccent)
        else -> Color(settings.accent.argb)
    }
    val container = accent.copy(alpha = 0.18f).compositeOver(p.surface)
    val common = { dark: Boolean ->
        if (dark) {
            darkColorScheme(
                primary = accent,
                onPrimary = accent.contrastingContent(),
                primaryContainer = container,
                onPrimaryContainer = p.onBackground,
                secondary = accent,
                onSecondary = accent.contrastingContent(),
                secondaryContainer = p.surfaceVariant,
                onSecondaryContainer = p.onBackground,
                tertiary = accent,
                background = p.background,
                onBackground = p.onBackground,
                surface = p.surface,
                onSurface = p.onBackground,
                surfaceVariant = p.surfaceVariant,
                onSurfaceVariant = p.onSurfaceVariant,
                surfaceContainerLowest = p.background,
                surfaceContainerLow = p.surface,
                surfaceContainer = p.surface,
                surfaceContainerHigh = p.surfaceVariant,
                surfaceContainerHighest = p.surfaceVariant,
                outline = p.outline,
                outlineVariant = p.outline,
            )
        } else {
            lightColorScheme(
                primary = accent.darkenForLight(),
                onPrimary = Color.White,
                primaryContainer = container,
                onPrimaryContainer = p.onBackground,
                secondary = accent.darkenForLight(),
                onSecondary = Color.White,
                secondaryContainer = p.surfaceVariant,
                onSecondaryContainer = p.onBackground,
                tertiary = accent.darkenForLight(),
                background = p.background,
                onBackground = p.onBackground,
                surface = p.surface,
                onSurface = p.onBackground,
                surfaceVariant = p.surfaceVariant,
                onSurfaceVariant = p.onSurfaceVariant,
                surfaceContainerLowest = p.surface,
                surfaceContainerLow = p.surface,
                surfaceContainer = p.surface,
                surfaceContainerHigh = p.surfaceVariant,
                surfaceContainerHighest = p.surfaceVariant,
                outline = p.outline,
                outlineVariant = p.outline,
            )
        }
    }
    return common(settings.theme.isDark)
}

/** Light themes need a deeper accent for legible text and icons on white. */
private fun Color.darkenForLight(): Color =
    if (luminance() > 0.5f) Color(red * 0.62f, green * 0.62f, blue * 0.62f, alpha) else this

private val ResonoTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
    )
}

/**
 * The app's colour scheme for [settings]. Not a composable, so the home-screen widgets
 * use exactly the colours the app shows.
 */
fun appColorScheme(context: Context, settings: AppSettings): ColorScheme {
    val dark = settings.theme.isDark
    return if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (settings.theme == ThemeStyle.AMOLED_BLACK || settings.theme == ThemeStyle.MINIMAL_BLACK) {
            dynamic.copy(background = Color.Black, surface = Color(0xFF0A0A0C), surfaceContainer = Color(0xFF0A0A0C))
        } else {
            dynamic
        }
    } else {
        buildScheme(settings)
    }
}

@Composable
fun ResonoTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = settings.theme.isDark
    val solid = appColorScheme(context, settings)
    // Photo theme: screens are see-through to the photo; cards and sheets stay mostly opaque.
    val scheme = if (settings.theme == ThemeStyle.PHOTO && !settings.dynamicColor) {
        solid.copy(
            background = Color.Transparent,
            surface = solid.surface.copy(alpha = 0.78f),
            surfaceContainerLowest = Color.Transparent,
            surfaceContainerLow = solid.surface.copy(alpha = 0.72f),
            surfaceContainer = solid.surface.copy(alpha = 0.82f),
            surfaceContainerHigh = solid.surfaceVariant.copy(alpha = 0.94f),
            surfaceContainerHighest = solid.surfaceVariant.copy(alpha = 0.96f),
            surfaceVariant = solid.surfaceVariant.copy(alpha = 0.85f),
        )
    } else {
        solid
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    MaterialTheme(colorScheme = scheme, typography = ResonoTypography, content = content)
}

/** Compose colour for an accent swatch (used by settings). */
fun AccentColor.toColor(): Color = Color(argb)
