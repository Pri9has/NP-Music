package com.resono.player.playback

import com.resono.player.i18n.t
import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.resono.player.domain.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

data class NowPlaying(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
)

data class PlayerState(
    val connected: Boolean = false,
    val current: NowPlaying? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val currentIndex: Int = 0,
    val queueSize: Int = 0,
    val speed: Float = 1f,
    val pitch: Float = 1f,
)

data class QueueEntry(
    /** Index in the underlying playlist (what remove/move/skip operate on). */
    val index: Int,
    val songId: Long,
    val title: String,
    val artist: String,
)

/**
 * UI-side handle to the playback service through a Media3 [MediaController].
 * Exposes observable state and forwards user actions; commands issued before the
 * controller connects are queued and replayed.
 */
class PlayerConnection(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = ArrayDeque<(MediaController) -> Unit>()
    private var ticker: Job? = null
    private var clients = 0

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val c = controller ?: return
            syncState(c)
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                )
            ) {
                syncQueue(c)
            }
        }
    }

    /** Call from Activity.onStart. */
    fun connect() {
        clients++
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            val c = try {
                f.get()
            } catch (e: Exception) {
                future = null
                return@addListener
            }
            if (future !== f) {
                c.release()
                return@addListener
            }
            controller = c
            c.addListener(listener)
            syncState(c)
            syncQueue(c)
            while (pending.isNotEmpty()) pending.removeFirst().invoke(c)
            startTicker()
        }, mainExecutor)
    }

    /** Call from Activity.onStop so the service can stop when idle. */
    fun disconnect() {
        clients = (clients - 1).coerceAtLeast(0)
        if (clients > 0) return
        ticker?.cancel()
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        future = null
        _state.update { it.copy(connected = false) }
    }

    /**
     * Playback position read straight from the controller, which extrapolates it
     * locally (no IPC), so it is precise enough for per-frame lyric animation.
     */
    fun livePositionMs(): Long = controller?.currentPosition?.coerceAtLeast(0) ?: _positionMs.value

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending.addLast(block)
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch(Dispatchers.Main) {
            while (isActive) {
                controller?.let { _positionMs.value = it.currentPosition.coerceAtLeast(0) }
                delay(if (_state.value.isPlaying) 250 else 1_000)
            }
        }
    }

    private fun syncState(c: MediaController) {
        val item = c.currentMediaItem
        val md = item?.mediaMetadata
        val current = item?.let {
            NowPlaying(
                songId = it.mediaId.toLongOrNull() ?: -1L,
                title = md?.title?.toString() ?: t("Unknown title"),
                artist = md?.artist?.toString() ?: t("Unknown artist"),
                album = md?.albumTitle?.toString().orEmpty(),
                albumId = md?.extras?.getLong(EXTRA_ALBUM_ID, -1L) ?: -1L,
            )
        }
        val hint = md?.extras?.getLong(EXTRA_DURATION, 0L) ?: 0L
        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: hint
        _state.value = PlayerState(
            connected = true,
            current = current,
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            durationMs = duration,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            currentIndex = c.currentMediaItemIndex,
            queueSize = c.mediaItemCount,
            speed = c.playbackParameters.speed,
            pitch = c.playbackParameters.pitch,
        )
        _positionMs.value = c.currentPosition.coerceAtLeast(0)
    }

    /** Queue in play order (follows the shuffle order when shuffle is on). */
    private fun syncQueue(c: MediaController) {
        val timeline = c.currentTimeline
        if (timeline.isEmpty) {
            _queue.value = emptyList()
            return
        }
        val shuffle = c.shuffleModeEnabled
        val entries = ArrayList<QueueEntry>(c.mediaItemCount)
        var i = timeline.getFirstWindowIndex(shuffle)
        while (i != C.INDEX_UNSET && entries.size < c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            entries += QueueEntry(
                index = i,
                songId = item.mediaId.toLongOrNull() ?: -1L,
                title = item.mediaMetadata.title?.toString() ?: t("Unknown title"),
                artist = item.mediaMetadata.artist?.toString() ?: t("Unknown artist"),
            )
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle)
        }
        _queue.value = entries
    }

    // region Commands

    fun playSongs(songs: List<Song>, startIndex: Int = 0, shuffle: Boolean = false) = withController { c ->
        if (songs.isEmpty()) return@withController
        val start = if (shuffle) Random.nextInt(songs.size) else startIndex.coerceIn(0, songs.lastIndex)
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(songs.map { it.toMediaItem() }, start, 0L)
        c.prepare()
        c.play()
    }

    fun playNext(songs: List<Song>) = withController { c ->
        if (songs.isEmpty()) return@withController
        if (c.mediaItemCount == 0) {
            c.setMediaItems(songs.map { it.toMediaItem() })
            c.prepare()
            c.play()
        } else {
            c.addMediaItems(c.currentMediaItemIndex + 1, songs.map { it.toMediaItem() })
        }
    }

    fun addToQueue(songs: List<Song>) = withController { c ->
        if (songs.isEmpty()) return@withController
        if (c.mediaItemCount == 0) {
            c.setMediaItems(songs.map { it.toMediaItem() })
            c.prepare()
        } else {
            c.addMediaItems(songs.map { it.toMediaItem() })
        }
    }

    fun togglePlayPause() = withController { c ->
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(c.currentMediaItemIndex)
            c.play()
        }
    }

    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController { c ->
        c.seekTo(positionMs)
        _positionMs.value = positionMs
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun skipToQueueIndex(index: Int) = withController { c ->
        if (index !in 0 until c.mediaItemCount) return@withController
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun removeFromQueue(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    /** Takes every copy of a song (e.g. one whose file was deleted) out of the queue. */
    fun removeSongFromQueue(songId: Long) = withController { c ->
        val id = songId.toString()
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == id) c.removeMediaItem(i)
        }
    }

    fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun clearQueue() = withController { it.clearMediaItems() }

    fun setSpeed(speed: Float) = withController { c ->
        c.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 3f), c.playbackParameters.pitch)
    }

    fun setPitch(pitch: Float) = withController { c ->
        c.playbackParameters = PlaybackParameters(c.playbackParameters.speed, pitch.coerceIn(0.5f, 2f))
    }

    // endregion
}
