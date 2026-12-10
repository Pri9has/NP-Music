package com.resono.player.playback

import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.resono.player.domain.model.Song
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val EXTRA_DURATION = "resono.duration"
internal const val EXTRA_ALBUM_ID = "resono.albumId"

fun Song.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putLong(EXTRA_DURATION, durationMs)
        putLong(EXTRA_ALBUM_ID, albumId)
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setComposer(composer)
        .setGenre(genre)
        .setArtworkUri(if (albumId >= 0) Song.albumArtUri(albumId) else null)
        .setTrackNumber(trackNumber.takeIf { it > 0 })
        .setDiscNumber(discNumber.takeIf { it > 0 })
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setExtras(extras)
        .build()
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(metadata)
        .build()
}

/** Ensures an item coming from a controller has a playable URI (resolved from its media id). */
fun MediaItem.withPlayableUri(): MediaItem {
    if (localConfiguration != null) return this
    val id = mediaId.toLongOrNull() ?: return this
    return buildUpon().setUri(Song.songUri(id)).build()
}

/** One-off user-facing messages (snackbars) from anywhere in the app. */
class AppEvents {
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()
    fun show(message: String) {
        _messages.tryEmit(message)
    }
}

/**
 * Sleep timer state, shared by the UI (to display/arm it) and the playback service
 * (which enforces it, so it keeps working with the screen off and the UI closed).
 */
class SleepTimer {
    data class State(
        val endsAtElapsedMs: Long,
        val durationMs: Long,
        val finishCurrentTrack: Boolean,
    ) {
        fun remainingMs(): Long = (endsAtElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    fun start(minutes: Int, finishCurrentTrack: Boolean) {
        val duration = minutes * 60_000L
        _state.value = State(SystemClock.elapsedRealtime() + duration, duration, finishCurrentTrack)
    }

    fun cancel() {
        _state.value = null
    }
}
