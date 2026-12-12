package com.resono.player.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.resono.player.domain.model.AccentColor
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.CoverStyle
import com.resono.player.domain.model.FrameStyle
import com.resono.player.domain.model.RoundStyle
import com.resono.player.domain.model.GlowColor
import com.resono.player.domain.model.LyricsSettings
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.domain.model.SongSort
import com.resono.player.domain.model.NotificationButton
import com.resono.player.domain.model.ReplayGainMode
import com.resono.player.domain.model.ThemeStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
val Context.playbackStateStore: DataStore<Preferences> by preferencesDataStore(name = "playback_state")
val Context.audioEffectsStore: DataStore<Preferences> by preferencesDataStore(name = "audio_effects")

internal fun DataStore<Preferences>.safeData(): Flow<Preferences> =
    data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

internal inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
    name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

class SettingsRepository(private val store: DataStore<Preferences>) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val ACCENT = stringPreferencesKey("accent")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SONG_SORT = stringPreferencesKey("song_sort")
        val SONG_SORT_DESC = booleanPreferencesKey("song_sort_desc")
        val PAUSE_ON_DISCONNECT = booleanPreferencesKey("pause_on_disconnect")
        val SPEED = floatPreferencesKey("playback_speed")
        val PITCH = floatPreferencesKey("playback_pitch")
        /** Legacy (0.6–0.7): read only to choose the initial display mode. */
        val DYNAMIC_COVER = booleanPreferencesKey("dynamic_cover")
        val NOW_PLAYING_MODE = stringPreferencesKey("now_playing_mode")
        val AUTO_HIDE_CONTROLS = booleanPreferencesKey("auto_hide_controls")
        val COVER_STYLE = stringPreferencesKey("cover_style")
        val FRAME_STYLE = stringPreferencesKey("frame_style")
        val ROUND_STYLE = stringPreferencesKey("round_style")
        val GLOW_COLOR = stringPreferencesKey("glow_color")
        val DOUBLE_TAP_SEEK = booleanPreferencesKey("gesture_double_tap_seek")
        val VOLUME_GESTURE = booleanPreferencesKey("gesture_volume")
        val SEEK_SECONDS = intPreferencesKey("gesture_seek_seconds")
        val UPDATE_NOTIFICATIONS = booleanPreferencesKey("update_notifications")
        val REPLAY_GAIN = stringPreferencesKey("replay_gain")
        val REPLAY_GAIN_PREAMP = floatPreferencesKey("replay_gain_preamp")
        val REPLAY_GAIN_NO_CLIP = booleanPreferencesKey("replay_gain_no_clip")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val CROSSFADE_KEEP_ALBUMS = booleanPreferencesKey("crossfade_keep_albums")
        val NOTIFICATION_BUTTONS = stringPreferencesKey("notification_buttons")
        val PHOTO_DIM = floatPreferencesKey("photo_dim")
        val PHOTO_BLUR = floatPreferencesKey("photo_blur")
        val PHOTO_ACCENT = longPreferencesKey("photo_accent")
        val PHOTO_VERSION = longPreferencesKey("photo_version")

        val LYRICS_STYLE = stringPreferencesKey("lyrics_style")
        val LYRICS_FONT = stringPreferencesKey("lyrics_font")
        val LYRICS_SIZE = floatPreferencesKey("lyrics_size")
        val LYRICS_WEIGHT = stringPreferencesKey("lyrics_weight")
        val LYRICS_TEXT_COLOR = longPreferencesKey("lyrics_text_color")
        val LYRICS_ACTIVE_COLOR = longPreferencesKey("lyrics_active_color")
        val LYRICS_INACTIVE_COLOR = longPreferencesKey("lyrics_inactive_color")
        val LYRICS_ALIGN = stringPreferencesKey("lyrics_align")
        val LYRICS_SPACING = floatPreferencesKey("lyrics_spacing")
        val LYRICS_BACKGROUND = stringPreferencesKey("lyrics_background")
        val LYRICS_SPEED = floatPreferencesKey("lyrics_speed")
        val LYRICS_HIGHLIGHT = stringPreferencesKey("lyrics_highlight")
        val LYRICS_GLOW = floatPreferencesKey("lyrics_glow")
        val LYRICS_ZOOM_MS = intPreferencesKey("lyrics_zoom_ms")
        val LYRICS_ZOOM_IN = floatPreferencesKey("lyrics_zoom_in")
        val LYRICS_ZOOM_OUT = floatPreferencesKey("lyrics_zoom_out")
        val LYRICS_LOCK_SCREEN = booleanPreferencesKey("lyrics_lock_screen")
        val LYRICS_AUTO_SEARCH = booleanPreferencesKey("lyrics_auto_search")
    }

    val lyrics: Flow<LyricsSettings> = store.safeData().map { p ->
        val d = LyricsSettings()
        LyricsSettings(
            style = enumOrDefault(p[Keys.LYRICS_STYLE], d.style),
            font = enumOrDefault(p[Keys.LYRICS_FONT], d.font),
            sizeSp = p[Keys.LYRICS_SIZE] ?: d.sizeSp,
            weight = enumOrDefault(p[Keys.LYRICS_WEIGHT], d.weight),
            textColor = p[Keys.LYRICS_TEXT_COLOR] ?: d.textColor,
            activeColor = p[Keys.LYRICS_ACTIVE_COLOR] ?: d.activeColor,
            inactiveColor = p[Keys.LYRICS_INACTIVE_COLOR] ?: d.inactiveColor,
            align = enumOrDefault(p[Keys.LYRICS_ALIGN], d.align),
            lineSpacing = p[Keys.LYRICS_SPACING] ?: d.lineSpacing,
            background = enumOrDefault(p[Keys.LYRICS_BACKGROUND], d.background),
            animationSpeed = p[Keys.LYRICS_SPEED] ?: d.animationSpeed,
            highlight = enumOrDefault(p[Keys.LYRICS_HIGHLIGHT], d.highlight),
            glowIntensity = p[Keys.LYRICS_GLOW] ?: d.glowIntensity,
            zoomTransitionMs = p[Keys.LYRICS_ZOOM_MS] ?: d.zoomTransitionMs,
            zoomInSpeed = p[Keys.LYRICS_ZOOM_IN] ?: d.zoomInSpeed,
            zoomOutSpeed = p[Keys.LYRICS_ZOOM_OUT] ?: d.zoomOutSpeed,
            lockScreen = p[Keys.LYRICS_LOCK_SCREEN] ?: d.lockScreen,
            autoSearch = p[Keys.LYRICS_AUTO_SEARCH] ?: d.autoSearch,
        )
    }.distinctUntilChanged()

    suspend fun saveLyrics(s: LyricsSettings) = store.edit {
        it[Keys.LYRICS_STYLE] = s.style.name
        it[Keys.LYRICS_FONT] = s.font.name
        it[Keys.LYRICS_SIZE] = s.sizeSp
        it[Keys.LYRICS_WEIGHT] = s.weight.name
        it[Keys.LYRICS_TEXT_COLOR] = s.textColor
        it[Keys.LYRICS_ACTIVE_COLOR] = s.activeColor
        it[Keys.LYRICS_INACTIVE_COLOR] = s.inactiveColor
        it[Keys.LYRICS_ALIGN] = s.align.name
        it[Keys.LYRICS_SPACING] = s.lineSpacing
        it[Keys.LYRICS_BACKGROUND] = s.background.name
        it[Keys.LYRICS_SPEED] = s.animationSpeed
        it[Keys.LYRICS_HIGHLIGHT] = s.highlight.name
        it[Keys.LYRICS_GLOW] = s.glowIntensity
        it[Keys.LYRICS_ZOOM_MS] = s.zoomTransitionMs
        it[Keys.LYRICS_ZOOM_IN] = s.zoomInSpeed
        it[Keys.LYRICS_ZOOM_OUT] = s.zoomOutSpeed
        it[Keys.LYRICS_LOCK_SCREEN] = s.lockScreen
        it[Keys.LYRICS_AUTO_SEARCH] = s.autoSearch
    }

    private fun backgroundKey(mode: NowPlayingMode) = stringPreferencesKey("np_background_${mode.name.lowercase()}")

    /** The Now Playing background of each display mode (Original unless the user picked one). */
    val backgrounds: Flow<Map<NowPlayingMode, NowPlayingBackground>> = store.safeData().map { p ->
        NowPlayingMode.entries.associateWith { NowPlayingBackground.decode(p[backgroundKey(it)]) }
    }.distinctUntilChanged()

    /** Saves [background] for [mode] only; the other modes keep theirs. The default is stored as "nothing". */
    suspend fun setBackground(mode: NowPlayingMode, background: NowPlayingBackground) {
        store.edit { prefs -> prefs.putBackground(mode, background) }
    }

    /** Saves [background] for both modes of a display kind (with and without lyrics). */
    suspend fun setBackground(kind: com.resono.player.domain.model.DisplayKind, background: NowPlayingBackground) {
        store.edit { prefs -> kind.modes.forEach { prefs.putBackground(it, background) } }
    }

    suspend fun setBackgroundForAllModes(background: NowPlayingBackground) {
        store.edit { prefs -> NowPlayingMode.entries.forEach { prefs.putBackground(it, background) } }
    }

    private fun MutablePreferences.putBackground(mode: NowPlayingMode, background: NowPlayingBackground) {
        val key = backgroundKey(mode)
        if (background == NowPlayingBackground.DEFAULT) {
            remove(key)
        } else {
            set(key, background.encode())
        }
    }

    val settings: Flow<AppSettings> = store.safeData().map { p ->
        AppSettings(
            theme = enumOrDefault(p[Keys.THEME], ThemeStyle.PREMIUM_DARK),
            accent = enumOrDefault(p[Keys.ACCENT], AccentColor.AMBER),
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            songSort = enumOrDefault(p[Keys.SONG_SORT], SongSort.TITLE),
            songSortDescending = p[Keys.SONG_SORT_DESC] ?: false,
            pauseOnDisconnect = p[Keys.PAUSE_ON_DISCONNECT] ?: true,
            playbackSpeed = p[Keys.SPEED] ?: 1f,
            playbackPitch = p[Keys.PITCH] ?: 1f,
            nowPlayingMode = NowPlayingMode.resolve(p[Keys.NOW_PLAYING_MODE], p[Keys.DYNAMIC_COVER]),
            autoHideControls = p[Keys.AUTO_HIDE_CONTROLS] ?: true,
            coverStyle = enumOrDefault(p[Keys.COVER_STYLE], CoverStyle.ARTWORK),
            frameStyle = enumOrDefault(p[Keys.FRAME_STYLE], FrameStyle.GLASS),
            roundStyle = enumOrDefault(p[Keys.ROUND_STYLE], RoundStyle.TURNTABLE),
            glowColor = enumOrDefault(p[Keys.GLOW_COLOR], GlowColor.BLUE),
            doubleTapSeek = p[Keys.DOUBLE_TAP_SEEK] ?: true,
            volumeGesture = p[Keys.VOLUME_GESTURE] ?: true,
            seekSeconds = (p[Keys.SEEK_SECONDS] ?: 10).let { if (it == 5) 5 else 10 },
            updateNotifications = p[Keys.UPDATE_NOTIFICATIONS] ?: true,
            replayGain = enumOrDefault(p[Keys.REPLAY_GAIN], ReplayGainMode.OFF),
            replayGainPreampDb = (p[Keys.REPLAY_GAIN_PREAMP] ?: 0f).coerceIn(-6f, 6f),
            replayGainNoClip = p[Keys.REPLAY_GAIN_NO_CLIP] ?: true,
            crossfadeSeconds = (p[Keys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 12),
            crossfadeKeepAlbums = p[Keys.CROSSFADE_KEEP_ALBUMS] ?: true,
            notificationButtons = p[Keys.NOTIFICATION_BUTTONS]?.let { stored ->
                stored.split(',').mapNotNull { name -> NotificationButton.entries.firstOrNull { it.name == name } }.toSet()
            } ?: setOf(NotificationButton.FAVOURITE),
            photoDim = (p[Keys.PHOTO_DIM] ?: 0.45f).coerceIn(0f, 0.85f),
            photoBlur = (p[Keys.PHOTO_BLUR] ?: 0.5f).coerceIn(0f, 1f),
            photoAccent = p[Keys.PHOTO_ACCENT] ?: 0xFFF5B544,
            photoVersion = p[Keys.PHOTO_VERSION] ?: 0L,
        )
    }.distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun setTheme(theme: ThemeStyle) = store.edit { it[Keys.THEME] = theme.name }
    suspend fun setAccent(accent: AccentColor) = store.edit { it[Keys.ACCENT] = accent.name }
    suspend fun setDynamicColor(enabled: Boolean) = store.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    suspend fun setSongSort(sort: SongSort, descending: Boolean) = store.edit {
        it[Keys.SONG_SORT] = sort.name
        it[Keys.SONG_SORT_DESC] = descending
    }
    suspend fun setPauseOnDisconnect(enabled: Boolean) = store.edit { it[Keys.PAUSE_ON_DISCONNECT] = enabled }
    suspend fun setNowPlayingMode(mode: NowPlayingMode) = store.edit { it[Keys.NOW_PLAYING_MODE] = mode.name }
    suspend fun setAutoHideControls(enabled: Boolean) = store.edit { it[Keys.AUTO_HIDE_CONTROLS] = enabled }
    suspend fun setCoverStyle(style: CoverStyle) = store.edit { it[Keys.COVER_STYLE] = style.name }
    suspend fun setFrameStyle(style: FrameStyle) = store.edit { it[Keys.FRAME_STYLE] = style.name }
    suspend fun setRoundStyle(style: RoundStyle) = store.edit { it[Keys.ROUND_STYLE] = style.name }
    suspend fun setGlowColor(color: GlowColor) = store.edit { it[Keys.GLOW_COLOR] = color.name }
    suspend fun setDoubleTapSeek(enabled: Boolean) = store.edit { it[Keys.DOUBLE_TAP_SEEK] = enabled }
    suspend fun setVolumeGesture(enabled: Boolean) = store.edit { it[Keys.VOLUME_GESTURE] = enabled }
    suspend fun setSeekSeconds(seconds: Int) = store.edit { it[Keys.SEEK_SECONDS] = if (seconds == 5) 5 else 10 }
    suspend fun setUpdateNotifications(enabled: Boolean) = store.edit { it[Keys.UPDATE_NOTIFICATIONS] = enabled }
    suspend fun setReplayGain(mode: ReplayGainMode) = store.edit { it[Keys.REPLAY_GAIN] = mode.name }
    suspend fun setReplayGainPreamp(db: Float) = store.edit { it[Keys.REPLAY_GAIN_PREAMP] = db.coerceIn(-6f, 6f) }
    suspend fun setReplayGainNoClip(enabled: Boolean) = store.edit { it[Keys.REPLAY_GAIN_NO_CLIP] = enabled }
    suspend fun setCrossfadeSeconds(seconds: Int) = store.edit { it[Keys.CROSSFADE_SECONDS] = seconds.coerceIn(0, 12) }
    suspend fun setCrossfadeKeepAlbums(enabled: Boolean) = store.edit { it[Keys.CROSSFADE_KEEP_ALBUMS] = enabled }
    suspend fun setNotificationButtons(buttons: Set<NotificationButton>) = store.edit {
        it[Keys.NOTIFICATION_BUTTONS] = NotificationButton.entries.filter { b -> b in buttons }.take(NotificationButton.MAX).joinToString(",") { b -> b.name }
    }
    suspend fun setPhotoLook(dim: Float, blur: Float) = store.edit {
        it[Keys.PHOTO_DIM] = dim.coerceIn(0f, 0.85f)
        it[Keys.PHOTO_BLUR] = blur.coerceIn(0f, 1f)
    }

    /** A new photo was saved: switch to the photo theme with the photo's accent. */
    suspend fun setPhotoTheme(accent: Long, version: Long) = store.edit {
        it[Keys.PHOTO_ACCENT] = accent
        it[Keys.PHOTO_VERSION] = version
        it[Keys.THEME] = ThemeStyle.PHOTO.name
    }
    suspend fun setPlaybackParameters(speed: Float, pitch: Float) = store.edit {
        it[Keys.SPEED] = speed
        it[Keys.PITCH] = pitch
    }
}

/** Persists the play queue so playback resumes where the user left off. */
class QueueStore(private val store: DataStore<Preferences>) {

    data class Snapshot(
        val ids: List<Long>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
    )

    private object Keys {
        val IDS = stringPreferencesKey("queue_ids")
        val INDEX = intPreferencesKey("queue_index")
        val POSITION = longPreferencesKey("queue_position")
        val SHUFFLE = booleanPreferencesKey("shuffle")
        val REPEAT = intPreferencesKey("repeat_mode")
    }

    suspend fun load(): Snapshot? {
        val p = store.safeData().first()
        val ids = p[Keys.IDS]?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return null
        return Snapshot(
            ids = ids,
            index = (p[Keys.INDEX] ?: 0).coerceIn(0, ids.lastIndex),
            positionMs = p[Keys.POSITION] ?: 0L,
            shuffle = p[Keys.SHUFFLE] ?: false,
            repeatMode = p[Keys.REPEAT] ?: 0,
        )
    }

    suspend fun saveQueue(ids: List<Long>, index: Int, positionMs: Long) = store.edit {
        it[Keys.IDS] = ids.joinToString(",")
        it[Keys.INDEX] = index
        it[Keys.POSITION] = positionMs
    }

    suspend fun savePosition(index: Int, positionMs: Long) = store.edit {
        it[Keys.INDEX] = index
        it[Keys.POSITION] = positionMs
    }

    suspend fun saveModes(shuffle: Boolean, repeatMode: Int) = store.edit {
        it[Keys.SHUFFLE] = shuffle
        it[Keys.REPEAT] = repeatMode
    }
}
