package com.resono.player.domain.model

/**
 * Built-in colour themes. Glassmorphism and fully custom themes arrive with the
 * Phase 6 theme engine; they are intentionally not listed until they work.
 */
enum class ThemeStyle(val label: String, val isDark: Boolean) {
    PREMIUM_DARK("Premium Dark", true),
    MINIMAL_BLACK("Minimal Black", true),
    AMOLED_BLACK("AMOLED Black", true),
    MIDNIGHT_PURPLE("Midnight Purple", true),
    OCEAN_BLUE("Ocean Blue", true),
    SUNSET("Sunset", true),
    SOFT_LIGHT("Soft Light", false),
    PASTEL("Pastel", false),
}

enum class AccentColor(val label: String, val argb: Long) {
    AMBER("Amber", 0xFFF5B544),
    CORAL("Coral", 0xFFFF6F61),
    MINT("Mint", 0xFF4FD1A5),
    SKY("Sky", 0xFF5AB8FF),
    VIOLET("Violet", 0xFFA88BFF),
    ROSE("Rose", 0xFFFF7AB6),
    LIME("Lime", 0xFFB8E35A),
    ICE("Ice", 0xFF9FE3F0),
}

/** How the Dynamic Cover Art visualiser draws the album artwork. */
enum class CoverStyle(val label: String, val description: String) {
    CLASSIC("Classic", "Minimal strips with thin white borders"),
    ARTWORK("Artwork", "Frosted glass panels with ambient light"),
    GLOW("Glow", "Glowing borders that pulse with the music"),
}

enum class GlowColor(val label: String, val argb: Long?) {
    BLUE("Blue", 0xFF8FB4FF),
    WHITE("White", 0xFFFFFFFF),
    ACCENT("Accent", null),
}

/**
 * What the Now Playing screen shows above the song title. Stored by name, so
 * entries may be relabelled but not renamed.
 */
enum class NowPlayingMode(
    val label: String,
    val description: String,
    val showsCover: Boolean,
    val dynamic: Boolean,
    val showsLyrics: Boolean,
) {
    PLAIN_COVER("Show Plain Cover", "The album artwork", showsCover = true, dynamic = false, showsLyrics = false),
    DYNAMIC_COVER("Show Dynamic Cover", "Artwork that moves with the music", showsCover = true, dynamic = true, showsLyrics = false),
    COVER_LYRICS("Plain Cover + Lyrics", "Framed artwork with synced lyrics below", showsCover = true, dynamic = false, showsLyrics = true),
    DYNAMIC_LYRICS("Dynamic Cover + Lyrics", "Moving artwork with synced lyrics below", showsCover = true, dynamic = true, showsLyrics = true),
    LYRICS_ONLY("Lyrics Only", "Synced lyrics without artwork", showsCover = false, dynamic = false, showsLyrics = true),
    ;

    /** The three lyrics modes, where the player interface may auto-hide. */
    val autoHides: Boolean get() = showsLyrics

    companion object {
        /** Mode for a stored name; older versions only stored the dynamic-cover switch. */
        fun resolve(stored: String?, legacyDynamicCover: Boolean?): NowPlayingMode =
            entries.firstOrNull { it.name == stored }
                ?: if (legacyDynamicCover == false) PLAIN_COVER else DYNAMIC_COVER
    }
}

data class AppSettings(
    val theme: ThemeStyle = ThemeStyle.PREMIUM_DARK,
    val accent: AccentColor = AccentColor.AMBER,
    val dynamicColor: Boolean = false,
    val songSort: SongSort = SongSort.TITLE,
    val songSortDescending: Boolean = false,
    val pauseOnDisconnect: Boolean = true,
    val playbackSpeed: Float = 1f,
    val playbackPitch: Float = 1f,
    val nowPlayingMode: NowPlayingMode = NowPlayingMode.DYNAMIC_COVER,
    /** Hide song info and playback controls after 2 s without touches in the lyrics modes. */
    val autoHideControls: Boolean = true,
    val coverStyle: CoverStyle = CoverStyle.ARTWORK,
    val glowColor: GlowColor = GlowColor.BLUE,
    /** Double-tap the left/right side of the cover area to skip back/forward. */
    val doubleTapSeek: Boolean = true,
    /** Swipe up/down on the cover area to change the volume. */
    val volumeGesture: Boolean = true,
    /** How far a double tap skips: 5 or 10 seconds. */
    val seekSeconds: Int = 10,
    /** Check GitHub in the background and notify when a newer N Music build is released. */
    val updateNotifications: Boolean = true,
)
