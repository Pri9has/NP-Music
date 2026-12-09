package com.resono.player.domain.model

/** The app theme's colours that the Now Playing screen paints with (0xAARRGGBB). */
data class ThemeColors(
    val background: Long,
    val onBackground: Long,
    val onSurfaceVariant: Long,
    val primary: Long,
    val onPrimary: Long,
)

/** How a widget's background is filled, mirroring the Now Playing background. */
sealed interface WidgetFill {
    /** Original: the theme colour with the cover's tint fading down from the top. */
    data class Original(val base: Long, val tint: Long) : WidgetFill

    /** A custom background (Dark, White, Solid or Gradient), with the same readability veil as the player. */
    data class Custom(val background: NowPlayingBackground, val veil: Long, val veilAlpha: Float) : WidgetFill
}

/**
 * Everything a home-screen widget needs to look like the Now Playing screen right now:
 * the same background and the same text, icon and accent colours (pure Kotlin, unit-tested).
 * The app and all widgets resolve it from the same inputs, so they can never disagree.
 */
data class WidgetPalette(
    val fill: WidgetFill,
    val content: Long,
    val contentVariant: Long,
    val accent: Long,
    val onAccent: Long,
    /** True when text and icons are dark (light background). */
    val darkContent: Boolean,
) {
    companion object {
        /**
         * The palette for [background] (the current display mode's background) in the app
         * [theme]. [tint] is the cover colour the player tints Original with; when the cover
         * has none, the player falls back to the accent, and so does this.
         */
        fun resolve(background: NowPlayingBackground, theme: ThemeColors, tint: Long?): WidgetPalette {
            val contrast = ColorMath.contrastFor(background, theme.primary)
                ?: return WidgetPalette(
                    fill = WidgetFill.Original(theme.background, tint ?: theme.primary),
                    content = theme.onBackground,
                    contentVariant = theme.onSurfaceVariant,
                    accent = theme.primary,
                    onAccent = theme.onPrimary,
                    darkContent = ColorMath.luminance(theme.background) > 0.5,
                )
            return WidgetPalette(
                fill = WidgetFill.Custom(background, contrast.veil, contrast.veilAlpha),
                content = contrast.content,
                contentVariant = contrast.contentVariant,
                accent = contrast.accent,
                onAccent = contrast.onAccent,
                darkContent = contrast.darkContent,
            )
        }
    }
}
