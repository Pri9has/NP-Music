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
    FOREST("Forest", true),
    CRIMSON("Crimson", true),
    GRAPHITE("Graphite", true),
    MOCHA("Mocha", true),
    SOFT_LIGHT("Soft Light", false),
    PASTEL("Pastel", false),
    SAND("Sand", false),
    /** A photo from the gallery behind every screen; the accent comes from the photo. */
    PHOTO("Your photo", true),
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
    GOLD("Gold", 0xFFFFD166),
    TEAL("Teal", 0xFF2EC4B6),
    INDIGO("Indigo", 0xFF7C83FF),
    PEACH("Peach", 0xFFFFA77A),
    CRIMSON("Crimson", 0xFFF2555A),
    LAVENDER("Lavender", 0xFFC4B5FD),
    EMERALD("Emerald", 0xFF34D399),
}

/** How ReplayGain evens out loudness between songs. Stored by name. */
enum class ReplayGainMode(val label: String, val description: String) {
    OFF("Off", "Every song plays at its own volume"),
    TRACK("Track", "Every song at about the same loudness"),
    ALBUM("Album", "Whole albums at the same loudness, quiet songs stay quiet"),
    AUTO("Smart", "Album gain while an album plays in order, track gain otherwise"),
}

/** Extra buttons in the playback notification (and on the lock screen). Stored by name. */
enum class NotificationButton(val label: String) {
    FAVOURITE("Favourite"),
    SHUFFLE("Shuffle"),
    REPEAT("Repeat"),
    ;

    companion object {
        /** The notification has room for two buttons beside previous, play and next. */
        const val MAX = 2
    }
}

/** How the Dynamic Cover Art visualiser draws the album artwork. */
enum class CoverStyle(val label: String, val description: String) {
    CLASSIC("Classic", "Minimal strips with thin white borders"),
    ARTWORK("Artwork", "Frosted glass panels with ambient light"),
    GLOW("Glow", "Glowing borders that pulse with the music"),
}

/** The frame around the plain cover (Plain Cover and Plain Cover + Lyrics). Stored by name. */
enum class FrameStyle(val label: String, val description: String) {
    GLASS("Glass", "A thin glassy mat with drifting light"),
    NEON("Neon", "A glowing neon edge with a spark running around it, pulsing with the music"),
    GALLERY("Gallery", "A gilded picture frame with a passing shine"),
    INSTANT("Instant Photo", "A gently swaying instant photo with the song's title"),
    FILM("Film Strip", "A film strip whose holes roll past"),
    AURORA("Aurora", "A ring of the cover's colours slowly turning around it"),
}

/** The design of Round Artwork + Lyrics; the cover sits in the middle. Stored by name. */
enum class RoundStyle(val label: String, val description: String) {
    TURNTABLE("Turntable", "The cover as the label of a spinning record, with the tonearm"),
    HEADPHONES("Headphones", "Headphones around the cover, beating with the music"),
    WAVE("Sound Wave", "A sound wave running into a spinning record"),
    INSTRUMENTS("Instruments", "Instruments circling the cover, moving with the music"),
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
    ROUND_LYRICS("Round Artwork + Lyrics", "The cover in an animated round design, with synced lyrics below", showsCover = true, dynamic = false, showsLyrics = true),
    ROUND_COVER("Round Artwork", "The cover in an animated round design", showsCover = true, dynamic = false, showsLyrics = false),
    LYRICS_ONLY("Lyrics Only", "Synced lyrics without artwork", showsCover = false, dynamic = false, showsLyrics = true),
    ;

    /** The lyrics modes, where the player interface may auto-hide. */
    val autoHides: Boolean get() = showsLyrics

    /** The plain cover in a frame design. */
    val framed: Boolean get() = this == PLAIN_COVER || this == COVER_LYRICS

    /** The cover in a round design. */
    val round: Boolean get() = this == ROUND_LYRICS || this == ROUND_COVER

    /** Which of the four Display Mode choices this is (with or without lyrics). */
    val kind: DisplayKind
        get() = when (this) {
            PLAIN_COVER, COVER_LYRICS -> DisplayKind.PLAIN
            DYNAMIC_COVER, DYNAMIC_LYRICS -> DisplayKind.DYNAMIC
            ROUND_LYRICS, ROUND_COVER -> DisplayKind.ROUND
            LYRICS_ONLY -> DisplayKind.LYRICS
        }

    companion object {
        /** Mode for a stored name; older versions only stored the dynamic-cover switch. */
        fun resolve(stored: String?, legacyDynamicCover: Boolean?): NowPlayingMode =
            entries.firstOrNull { it.name == stored }
                ?: if (legacyDynamicCover == false) PLAIN_COVER else DYNAMIC_COVER
    }
}

/**
 * The four choices shown in Display Mode. The three cover kinds can show synced lyrics below
 * the artwork (a tick in the panel); each combination is one [NowPlayingMode].
 */
enum class DisplayKind(val label: String, val description: String) {
    PLAIN("Plain Cover", "The album artwork in a frame design"),
    DYNAMIC("Dynamic Cover", "Artwork that moves with the music"),
    ROUND("Round Artwork", "The cover in an animated round design"),
    LYRICS("Lyrics Only", "Synced lyrics without artwork"),
    ;

    /** Lyrics can be turned on below the artwork (Lyrics Only always shows them). */
    val canAddLyrics: Boolean get() = this != LYRICS

    /** Its display modes, the one with lyrics first. */
    val modes: List<NowPlayingMode>
        get() = when (this) {
            PLAIN -> listOf(NowPlayingMode.COVER_LYRICS, NowPlayingMode.PLAIN_COVER)
            DYNAMIC -> listOf(NowPlayingMode.DYNAMIC_LYRICS, NowPlayingMode.DYNAMIC_COVER)
            ROUND -> listOf(NowPlayingMode.ROUND_LYRICS, NowPlayingMode.ROUND_COVER)
            LYRICS -> listOf(NowPlayingMode.LYRICS_ONLY)
        }

    fun mode(withLyrics: Boolean): NowPlayingMode = if (withLyrics || modes.size == 1) modes.first() else modes.last()

    companion object {
        /**
         * The background of a kind. Its modes used to have one each; the one that isn't the
         * default wins (the lyrics one if both were set), so nothing chosen earlier is lost.
         */
        fun background(kind: DisplayKind, saved: Map<NowPlayingMode, NowPlayingBackground>?): NowPlayingBackground =
            kind.modes.map { saved?.get(it) ?: NowPlayingBackground.DEFAULT }.firstOrNull { it != NowPlayingBackground.DEFAULT }
                ?: NowPlayingBackground.DEFAULT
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
    /** Frame around the plain cover. */
    val frameStyle: FrameStyle = FrameStyle.GLASS,
    /** Design of Round Artwork + Lyrics. */
    val roundStyle: RoundStyle = RoundStyle.TURNTABLE,
    val glowColor: GlowColor = GlowColor.BLUE,
    /** Double-tap the left/right side of the cover area to skip back/forward. */
    val doubleTapSeek: Boolean = true,
    /** Swipe up/down on the cover area to change the volume. */
    val volumeGesture: Boolean = true,
    /** How far a double tap skips: 5 or 10 seconds. */
    val seekSeconds: Int = 10,
    /** Check GitHub in the background and notify when a newer N Music build is released. */
    val updateNotifications: Boolean = true,
    val replayGain: ReplayGainMode = ReplayGainMode.OFF,
    /** Added to the ReplayGain of tagged songs, -6..+6 dB. */
    val replayGainPreampDb: Float = 0f,
    /** Never raise a song past its stored peak, so ReplayGain can't make it clip. */
    val replayGainNoClip: Boolean = true,
    /** Seconds the end of a song overlaps the next one; 0 = off. */
    val crossfadeSeconds: Int = 0,
    /** No crossfade between songs of the same album playing in order (they stay gapless). */
    val crossfadeKeepAlbums: Boolean = true,
    val notificationButtons: Set<NotificationButton> = setOf(NotificationButton.FAVOURITE),
    /** Photo theme: how much the photo is darkened (0..0.85) and blurred (0..1). */
    val photoDim: Float = 0.45f,
    val photoBlur: Float = 0.5f,
    /** Photo theme: accent picked from the photo, and a stamp that changes with each new photo. */
    val photoAccent: Long = 0xFFF5B544,
    val photoVersion: Long = 0L,
)
