package com.resono.player.widget

import android.content.SharedPreferences
import android.os.SystemClock

/**
 * What the widgets show: the current song and where playback is. Published by the
 * playback service on every change; the last one is saved so widgets keep showing the
 * last song (paused) after the app is closed or the phone restarts.
 */
data class WidgetSnapshot(
    /** MediaStore id of the song, or null when nothing has been played yet. */
    val songId: Long?,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val positionMs: Long,
    val isPlaying: Boolean,
    val speed: Float = 1f,
    /** [SystemClock.elapsedRealtime] when [positionMs] was read. */
    val atElapsed: Long = SystemClock.elapsedRealtime(),
) {
    val hasSong: Boolean get() = songId != null

    fun positionAt(now: Long): Long {
        val moved = if (isPlaying) ((now - atElapsed).coerceAtLeast(0L) * speed).toLong() else 0L
        val position = positionMs + moved
        return if (durationMs > 0) position.coerceIn(0L, durationMs) else position.coerceAtLeast(0L)
    }

    /** Progress as a drawable level (0–10 000). */
    fun level(now: Long = SystemClock.elapsedRealtime()): Int =
        if (durationMs <= 0) 0 else (positionAt(now) * 10_000L / durationMs).toInt().coerceIn(0, 10_000)

    /** Everything except the moving position: a change means the widgets must be redrawn. */
    fun visualKey(): Any = listOf(songId, title, artist, durationMs, isPlaying)

    fun save(prefs: SharedPreferences) {
        prefs.edit()
            .putLong(KEY_SONG, songId ?: -1L)
            .putString(KEY_TITLE, title)
            .putString(KEY_ARTIST, artist)
            .putLong(KEY_DURATION, durationMs)
            .putLong(KEY_POSITION, positionAt(SystemClock.elapsedRealtime()))
            .apply()
    }

    companion object {
        private const val KEY_SONG = "song_id"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_DURATION = "duration"
        private const val KEY_POSITION = "position"

        val EMPTY = WidgetSnapshot(null, "", "", 0L, 0L, isPlaying = false)

        /** The last saved song, paused. */
        fun load(prefs: SharedPreferences): WidgetSnapshot {
            val id = prefs.getLong(KEY_SONG, -1L)
            if (id < 0) return EMPTY
            return WidgetSnapshot(
                songId = id,
                title = prefs.getString(KEY_TITLE, null).orEmpty(),
                artist = prefs.getString(KEY_ARTIST, null).orEmpty(),
                durationMs = prefs.getLong(KEY_DURATION, 0L),
                positionMs = prefs.getLong(KEY_POSITION, 0L),
                isPlaying = false,
            )
        }
    }
}
