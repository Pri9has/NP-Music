package com.resono.player.domain.model

/** Stored by name: entries may be relabelled but not renamed. */
enum class LyricsDisplayStyle(val label: String, val description: String) {
    KARAOKE("Karaoke Pro", "Words fill with colour as they are sung (when the lyrics have word timing)"),
    SOCIAL("Social Motion", "Bold lines whose words pop in, like short-video lyrics"),
    CINEMATIC("Cinematic Flow", "One large line at a time with a slow, elegant fade"),
    SMOOTH_SCROLL("Smooth Focus", "The page glides; lines further from the current one fade away"),
    NEON("Neon Pulse", "A glowing current line that pulses with the music"),
    TYPEWRITER("Typewriter", "The current line types itself out, with a blinking cursor"),
    ZOOM("Zoom Motion", "One centred line at a time: the new line zooms in as the old one zooms away"),
}

enum class LyricsFont(val label: String) {
    DEFAULT("Default"),
    SERIF("Serif"),
    CONDENSED("Condensed"),
    MONOSPACE("Mono"),
    CASUAL("Casual"),
    CURSIVE("Cursive"),
}

enum class LyricsWeight(val label: String, val value: Int) {
    LIGHT("Light", 300),
    REGULAR("Regular", 400),
    MEDIUM("Medium", 500),
    SEMIBOLD("Semibold", 600),
    BOLD("Bold", 700),
    BLACK("Black", 900),
}

enum class LyricsAlign(val label: String) {
    START("Left"),
    CENTER("Centre"),
    END("Right"),
}

enum class LyricsBackground(val label: String) {
    NONE("None"),
    ARTWORK("Artwork"),
    DIM("Dim"),
    GRADIENT("Gradient"),
}

enum class LyricsHighlight(val label: String) {
    NONE("None"),
    GLOW("Glow"),
    SCALE("Scale"),
    PILL("Pill"),
}

/** Everything Lyrics Style Settings lets the user change. Colours are ARGB or one of the sentinels below. */
data class LyricsSettings(
    val style: LyricsDisplayStyle = LyricsDisplayStyle.SMOOTH_SCROLL,
    val font: LyricsFont = LyricsFont.DEFAULT,
    val sizeSp: Float = 26f,
    val weight: LyricsWeight = LyricsWeight.BOLD,
    /** Colour for plain (unsynced) lyrics. */
    val textColor: Long = COLOR_AUTO,
    val activeColor: Long = COLOR_AUTO,
    val inactiveColor: Long = COLOR_AUTO_DIM,
    val align: LyricsAlign = LyricsAlign.START,
    val lineSpacing: Float = 1.35f,
    val background: LyricsBackground = LyricsBackground.NONE,
    /** Multiplies animation speed: 0.5 = slower, 2 = faster. */
    val animationSpeed: Float = 1f,
    val highlight: LyricsHighlight = LyricsHighlight.GLOW,
    /** Strength of glow effects, 0–1. */
    val glowIntensity: Float = 0.6f,
    /** Zoom Motion: base transition time in milliseconds. */
    val zoomTransitionMs: Int = 650,
    /** Zoom Motion: speed of the incoming line's zoom (2 = twice as fast). */
    val zoomInSpeed: Float = 1f,
    /** Zoom Motion: speed of the outgoing line's zoom. */
    val zoomOutSpeed: Float = 1f,
    /** Show the current synced line on the lock screen and media notification. */
    val lockScreen: Boolean = true,
    /** Look lyrics up online when the lyrics page opens for a song without any. */
    val autoSearch: Boolean = true,
) {
    companion object {
        /** Theme accent colour. */
        const val COLOR_ACCENT = 0L
        /** Theme text colour (adapts to light and dark themes). */
        const val COLOR_AUTO = 1L
        /** Theme text colour at reduced opacity. */
        const val COLOR_AUTO_DIM = 2L
    }
}
