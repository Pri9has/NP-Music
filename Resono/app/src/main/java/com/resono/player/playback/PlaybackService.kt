package com.resono.player.playback

import com.resono.player.i18n.t
import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import com.resono.player.playback.formats.ResonoExtractorsFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import android.os.Bundle
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.resono.player.AppContainer
import com.resono.player.MainActivity
import com.resono.player.appContainer
import com.resono.player.audio.dsp.DspAudioProcessor
import com.resono.player.domain.model.Song
import com.resono.player.widget.WidgetSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * Background playback: owns the ExoPlayer instance, the DSP chain and the
 * MediaSession that powers the notification, lock screen, Bluetooth/headset
 * buttons and any external controllers.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var sessionPlayer: LyricsSessionPlayer
    private lateinit var dsp: DspAudioProcessor
    private lateinit var replayGain: ReplayGainController
    private lateinit var transition: TransitionAudioProcessor
    @Volatile private var crossfadeSeconds = 0
    private var crossfadeKeepAlbums = true
    private lateinit var container: AppContainer
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var lastCountedMediaId: String? = null
    private var consecutiveErrors = 0
    private var applyingShuffleOrder = false
    private var saveQueueJob: Job? = null
    private val sessionSongId = MutableStateFlow<Long?>(null)
    /** Shuffle on and repeat mode, for the notification's buttons. */
    private val modes = MutableStateFlow(false to Player.REPEAT_MODE_OFF)
    private var customLayout: List<CommandButton> = emptyList()
    private val lyricsWake = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun onCreate() {
        super.onCreate()
        container = appContainer
        val audioInfo = container.audioInfo

        dsp = DspAudioProcessor(
            onFormatApplied = { sampleRate, channels, encoding ->
                audioInfo.updateOutput(sampleRate, channels, if (encoding == C.ENCODING_PCM_FLOAT) "32-bit float PCM" else "16-bit PCM")
            },
            analyzer = container.spectrum,
            clock = container.audioClock,
            meters = container.dspMeters,
        )
        transition = TransitionAudioProcessor(container.audioClock)
        replayGain = ReplayGainController(transition, audioInfo)

        // Audio-only renderers whose sink runs our DSP before Android's mixer. Android's own
        // decoders come first; FFmpeg (built in CI, see ffmpeg/build_ffmpeg.sh) decodes what
        // they can't: APE, WavPack, and ALAC on phones without an ALAC decoder.
        val renderersFactory = RenderersFactory { handler, _, audioListener, _, _ ->
            val sink = ClockedAudioSink(
                DefaultAudioSink.Builder(this)
                    .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(transition, dsp))
                    .setAudioTrackBufferSizeProvider(CrossfadeBufferSize { crossfadeSeconds > 0 })
                    .build(),
                container.audioClock,
                onStream = replayGain::onStream,
                onFlush = transition::discard,
            )
            arrayOf<Renderer>(
                MediaCodecAudioRenderer(this, MediaCodecSelector.DEFAULT, handler, audioListener, sink),
                FfmpegAudioRenderer(handler, audioListener, sink),
            )
        }

        // Index seeking gives accurate seeks in VBR MP3 files without a seek table.
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)

        player = ExoPlayer.Builder(this)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, ResonoExtractorsFactory(extractors, ::readExtendedReplayGain)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // The session publishes the player through LyricsSessionPlayer (lock-screen lyrics).
        sessionPlayer = LyricsSessionPlayer(player)
        player.addListener(playerListener)
        player.addListener(widgetListener)
        player.addAnalyticsListener(analyticsListener)

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setCallback(SessionCallback())
            .setSessionActivity(sessionActivity())
            .build()

        observeEffects()
        observeSettings()
        observeReplayGain()
        observeCrossfade()
        observeNotificationButtons()
        observeSleepTimer()
        observeLockScreenLyrics()
        observeCustomArtwork()
        startPositionSaver()
        serviceScope.launch { restoreQueue() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = mediaSession?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        crossfadeRetry.removeCallbacksAndMessages(null)
        saveStateNow()
        publishWidgetState(stopping = true)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun sessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    // region Observers

    private fun observeEffects() = serviceScope.launch {
        container.effects.settings.collect { settings ->
            val params = settings.toDspParams()
            dsp.setParams(params)
            container.audioInfo.setDspActive(!params.isNeutral)
        }
    }

    private fun observeSettings() = serviceScope.launch {
        container.settings.settings
            .map { it.pauseOnDisconnect }
            .distinctUntilChanged()
            .collect { player.setHandleAudioBecomingNoisy(it) }
    }

    private fun observeReplayGain() = serviceScope.launch {
        container.settings.settings
            .map { Triple(it.replayGain, it.replayGainPreampDb, it.replayGainNoClip) }
            .distinctUntilChanged()
            .collect { (mode, preamp, noClip) -> replayGain.setSettings(mode, preamp, noClip) }
    }

    private fun observeCrossfade() = serviceScope.launch {
        container.settings.settings
            .map { it.crossfadeSeconds to it.crossfadeKeepAlbums }
            .distinctUntilChanged()
            .collect { (seconds, keepAlbums) ->
                crossfadeSeconds = seconds
                crossfadeKeepAlbums = keepAlbums
                updateCrossfade()
            }
    }

    /**
     * Tells the transition stage where the current song's fade-out starts, when the song
     * should crossfade into the next one: crossfade on, a next song to go to (not repeating
     * this one), the song long enough, and not the next track of the same album (unless the
     * user wants albums crossfaded too).
     */
    private fun updateCrossfade() {
        val p = player
        val seconds = crossfadeSeconds
        val durationMs = p.duration
        val nextIndex = p.nextMediaItemIndex
        val current = p.currentMediaItem
        val skip = seconds <= 0 ||
            current == null ||
            durationMs == C.TIME_UNSET ||
            p.repeatMode == Player.REPEAT_MODE_ONE ||
            nextIndex == C.INDEX_UNSET ||
            durationMs * 1000 < com.resono.player.audio.dsp.Crossfade.minSongUs(seconds) ||
            (crossfadeKeepAlbums && !p.shuffleModeEnabled &&
                ReplayGainController.sameAlbum(current.mediaMetadata, p.getMediaItemAt(nextIndex).mediaMetadata))
        if (skip) {
            transition.setCrossfade(C.TIME_UNSET, 0)
            return
        }
        val speed = p.playbackParameters.speed
        val renderNow = if (p.isPlaying) {
            container.audioClock.estimatePlayingUs(System.nanoTime(), speed)
        } else {
            container.audioClock.positionUs
        }
        if (renderNow == com.resono.player.audio.dsp.AudioClock.UNSET) {
            // The sink hasn't reported a position yet; try again shortly.
            crossfadeRetry.removeCallbacksAndMessages(null)
            crossfadeRetry.postDelayed({ updateCrossfade() }, 500)
            return
        }
        val start = com.resono.player.audio.dsp.Crossfade.fadeStartUs(renderNow, p.currentPosition * 1000, durationMs * 1000, seconds)
        transition.setCrossfade(start, seconds)
    }

    private val crossfadeRetry = android.os.Handler(android.os.Looper.getMainLooper())

    /** Smart ReplayGain uses album gain while the queue plays an album in order. */
    private fun updateReplayGainContext() {
        val p = player
        val current = p.currentMediaItem?.mediaMetadata
        if (current == null || p.shuffleModeEnabled) {
            replayGain.setAlbumContext(false)
            return
        }
        val index = p.currentMediaItemIndex
        fun sameAt(i: Int) = i in 0 until p.mediaItemCount &&
            ReplayGainController.sameAlbum(p.getMediaItemAt(i).mediaMetadata, current)
        replayGain.setAlbumContext(sameAt(index - 1) || sameAt(index + 1))
    }

    /**
     * ReplayGain tags of APE, WavPack, DSD and AIFF files, which sit outside the audio data
     * our extractors read. Runs on the loading thread when such a file starts loading.
     */
    private fun readExtendedReplayGain(uri: android.net.Uri): androidx.media3.common.Metadata? {
        val tags = contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                com.resono.player.audio.formats.ExtendedAudio.replayGain(com.resono.player.audio.formats.ChannelByteSource(channel))
            }
        }
        return ReplayGainMetadata.toMetadata(tags)
    }

    private fun observeSleepTimer() = serviceScope.launch {
        container.sleepTimer.state.collectLatest { timer ->
            player.pauseAtEndOfMediaItems = false
            if (timer == null) return@collectLatest
            delay(timer.remainingMs())
            if (timer.finishCurrentTrack && player.isPlaying) {
                player.pauseAtEndOfMediaItems = true
                while (isActive && player.isPlaying) delay(500)
            } else {
                fadeOutAndPause()
            }
            container.sleepTimer.cancel()
        }
    }

    private suspend fun fadeOutAndPause() {
        val startVolume = player.volume
        try {
            val steps = 25
            for (i in 1..steps) {
                player.volume = startVolume * (1f - i / steps.toFloat())
                delay(160)
            }
            player.pause()
        } finally {
            player.volume = startVolume
        }
    }

    /**
     * Lock-screen lyrics: while enabled and the current song has synced lyrics, the
     * current line is published through the session metadata (see LyricsSessionPlayer).
     */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private fun observeLockScreenLyrics() = serviceScope.launch {
        val enabled = container.settings.lyrics.map { it.lockScreen }.distinctUntilChanged()
        combine(sessionSongId, enabled) { id, on -> if (on) id else null }
            .distinctUntilChanged()
            .flatMapLatest { id -> if (id == null) flowOf(null) else container.lyrics.observe(id) }
            .collectLatest { lyrics ->
                val parsed = lyrics?.parsed
                if (lyrics == null || parsed == null || !parsed.synced || parsed.isEmpty) {
                    sessionPlayer.setLine(null)
                    return@collectLatest
                }
                while (isActive) {
                    val position = player.currentPosition + lyrics.offsetMs
                    val index = parsed.indexAt(position)
                    val end = parsed.endOf(index)
                    // Shown until the next line (the last line for a few seconds).
                    val showing = index >= 0 && position < end
                    sessionPlayer.setLine(if (showing) parsed.lines[index].text else null)
                    // Sleep until the next change (bounded), or until a seek/play/pause.
                    val wait = if (player.isPlaying) {
                        val next = if (showing) end else parsed.lines.getOrNull(index + 1)?.startMs
                        val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
                        if (next == null) 1_000L else ((next - position) / speed).toLong().coerceIn(40L, 1_000L)
                    } else {
                        5_000L
                    }
                    withTimeoutOrNull(wait) { lyricsWake.first() }
                }
            }
    }

    /** Custom covers also replace the artwork in the notification and on the lock screen. */
    private fun observeCustomArtwork() = serviceScope.launch {
        combine(sessionSongId, container.customArtwork.versions) { id, versions -> id?.let { it to (versions[it] ?: 0L) } }
            .distinctUntilChanged()
            .collectLatest { current ->
                val bytes = if (current != null && current.second > 0L) container.customArtwork.sessionArtwork(current.first) else null
                sessionPlayer.setArtwork(bytes)
            }
    }

    private fun startPositionSaver() = serviceScope.launch {
        while (isActive) {
            delay(10_000)
            if (player.isPlaying) {
                container.queueStore.savePosition(player.currentMediaItemIndex, player.currentPosition)
            }
        }
    }

    // endregion

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) && !applyingShuffleOrder) {
                updateShuffleOrderAfterPlaylistChange()
                scheduleQueueSave()
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY)) {
                scheduleQueueSave()
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !player.isPlaying) {
                serviceScope.launch {
                    container.queueStore.savePosition(player.currentMediaItemIndex, player.currentPosition)
                }
            }
            if (events.containsAny(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) {
                serviceScope.launch { container.queueStore.saveModes(player.shuffleModeEnabled, player.repeatMode) }
                modes.value = player.shuffleModeEnabled to player.repeatMode
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) {
                countPlayIfNeeded()
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                updateReplayGainContext()
            }
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) {
                updateCrossfade()
            }
            if (events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                lyricsWake.tryEmit(Unit)
            }
            if (events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) {
                val params = player.playbackParameters
                serviceScope.launch { container.settings.setPlaybackParameters(params.speed, params.pitch) }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) applyShuffleOrderFromCurrent()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) lastCountedMediaId = null
            // The previous song's line and cover must not linger on the lock screen.
            val newId = mediaItem?.mediaId?.toLongOrNull()
            if (newId != sessionSongId.value) sessionPlayer.clear() else sessionPlayer.setLine(null)
            sessionSongId.value = newId
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveErrors = 0
        }

        override fun onPlayerError(error: PlaybackException) = handlePlaybackError(error)
    }

    /** Keeps the home-screen widgets showing the real song, play state and position. */
    private val widgetListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) {
                publishWidgetState()
            }
        }
    }

    private fun publishWidgetState(stopping: Boolean = false) {
        if (!::player.isInitialized) return
        val item = player.currentMediaItem
        val widgets = container.widgets
        if (item == null) {
            // Nothing loaded yet (or the queue was cleared): keep showing the last song, paused.
            widgets.expectPaused()
            return
        }
        val metadata = item.mediaMetadata
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            ?: metadata.extras?.getLong(EXTRA_DURATION)
            ?: 0L
        widgets.publish(
            WidgetSnapshot(
                songId = item.mediaId.toLongOrNull(),
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                durationMs = duration,
                positionMs = player.currentPosition,
                isPlaying = player.isPlaying && !stopping,
                speed = player.playbackParameters.speed,
                atElapsed = SystemClock.elapsedRealtime(),
            ),
        )
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            // DSD arrives already converted to PCM; its "codecs" field names the source (DSD64…).
            val dsd = format.codecs?.takeIf { it.startsWith("DSD") }
            val bitDepth = when {
                dsd != null -> 1
                else -> when (format.pcmEncoding) {
                    C.ENCODING_PCM_8BIT -> 8
                    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
                    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
                    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
                    else -> null
                }
            }
            val bitrate = listOf(format.averageBitrate, format.bitrate, format.peakBitrate)
                .firstOrNull { it != Format.NO_VALUE && it > 0 }
            container.audioInfo.updateSource(
                mime = if (dsd != null) "audio/x-${dsd.lowercase()}" else format.sampleMimeType,
                sampleRate = format.sampleRate.takeIf { it != Format.NO_VALUE } ?: 0,
                channels = format.channelCount.takeIf { it != Format.NO_VALUE } ?: 0,
                bitDepth = bitDepth,
                bitrate = bitrate,
            )
        }
    }

    private var shuffleSnapshotIds: List<String> = emptyList()

    private fun currentMediaIds(): List<String> =
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    /**
     * Keeps shuffle behaving the way people expect:
     *  - a new queue (or shuffle switched on) starts the shuffle at the current track;
     *  - "Play next" items play right after the current track, "Add to queue" items
     *    play after everything already queued;
     *  - removals keep the existing order.
     */
    private fun updateShuffleOrderAfterPlaylistChange() {
        val newIds = currentMediaIds()
        val oldIds = shuffleSnapshotIds
        shuffleSnapshotIds = newIds
        if (!player.shuffleModeEnabled || newIds == oldIds) return
        val insertion = detectInsertion(oldIds, newIds)
        when {
            insertion != null && oldIds.isNotEmpty() -> placeInsertedItems(insertion.first, insertion.second)
            newIds.size < oldIds.size -> Unit
            else -> applyShuffleOrderFromCurrent()
        }
    }

    private fun detectInsertion(old: List<String>, new: List<String>): Pair<Int, Int>? {
        val count = new.size - old.size
        if (count <= 0) return null
        var start = 0
        while (start < old.size && old[start] == new[start]) start++
        for (i in start until old.size) if (old[i] != new[i + count]) return null
        return start to count
    }

    private fun placeInsertedItems(start: Int, count: Int) {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        val order = ArrayList<Int>(player.mediaItemCount)
        var i = timeline.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        }
        val inserted = (start until start + count).toList()
        order.removeAll(inserted.toSet())
        val current = player.currentMediaItemIndex
        if (start == current + 1) {
            order.addAll(order.indexOf(current) + 1, inserted)
        } else {
            order.addAll(inserted)
        }
        setShuffleOrder(order.toIntArray())
    }

    /**
     * ExoPlayer's default shuffle order can place the current item in the middle of
     * the permutation, so earlier items would be skipped. Start the order at the
     * current item so every track is played once.
     */
    private fun applyShuffleOrderFromCurrent() {
        val count = player.mediaItemCount
        if (count <= 1) return
        val current = player.currentMediaItemIndex.coerceIn(0, count - 1)
        val rest = (0 until count).filter { it != current }.shuffled()
        val order = IntArray(count)
        order[0] = current
        rest.forEachIndexed { i, index -> order[i + 1] = index }
        setShuffleOrder(order)
    }

    private fun setShuffleOrder(order: IntArray) {
        if (order.size != player.mediaItemCount) return
        applyingShuffleOrder = true
        try {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, Random.nextLong()))
        } finally {
            applyingShuffleOrder = false
        }
        shuffleSnapshotIds = currentMediaIds()
    }

    private fun countPlayIfNeeded() {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        if (!player.isPlaying || mediaId == lastCountedMediaId) return
        lastCountedMediaId = mediaId
        container.help.songStarted()
        val songId = mediaId.toLongOrNull() ?: return
        serviceScope.launch { container.library.recordPlay(songId) }
    }

    /** Skips unreadable/corrupted files instead of stopping the whole queue. */
    private fun handlePlaybackError(error: PlaybackException) {
        Log.w(TAG, "Playback error ${error.errorCodeName}", error)
        val title = player.currentMediaItem?.mediaMetadata?.title ?: t("this track")
        consecutiveErrors++
        if (consecutiveErrors <= MAX_CONSECUTIVE_ERRORS && player.hasNextMediaItem()) {
            container.events.show(t("Skipped “{0}” (can't be played)", title))
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        } else {
            container.events.show(t("Couldn't play “{0}”", title))
            consecutiveErrors = 0
        }
    }

    // region Queue persistence & resumption

    private fun scheduleQueueSave() {
        saveQueueJob?.cancel()
        saveQueueJob = serviceScope.launch {
            delay(600)
            val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
            container.queueStore.saveQueue(ids, player.currentMediaItemIndex, player.currentPosition)
        }
    }

    private fun saveStateNow() {
        if (!::player.isInitialized) return
        val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        // The service scope is about to be cancelled; finish the write in the app scope.
        container.appScope.launch { container.queueStore.saveQueue(ids, index, position) }
    }

    private suspend fun loadResumableQueue(): Triple<List<MediaItem>, Int, Long>? {
        val snapshot = container.queueStore.load() ?: return null
        val songs: List<Song> = container.library.songsByIds(snapshot.ids)
        if (songs.isEmpty()) return null
        val wantedId = snapshot.ids.getOrNull(snapshot.index)
        // If every track still exists the saved index is exact (queues may contain duplicates);
        // otherwise find the saved track, or start from the top if it was deleted.
        val index = if (songs.size == snapshot.ids.size) {
            snapshot.index
        } else {
            songs.indexOfFirst { it.id == wantedId }.takeIf { it >= 0 } ?: 0
        }
        val position = if (songs.getOrNull(index)?.id == wantedId) snapshot.positionMs else 0L
        return Triple(songs.map { it.toMediaItem() }, index, position)
    }

    /** Restores the last queue (paused) when the service starts with an empty player. */
    private suspend fun restoreQueue() {
        if (player.mediaItemCount > 0) return
        val snapshot = container.queueStore.load()
        val restored = loadResumableQueue() ?: return
        if (player.mediaItemCount > 0) return // a controller started something meanwhile
        val (items, index, position) = restored
        val settings = container.settings.current()
        player.setMediaItems(items, index, position)
        player.repeatMode = snapshot?.repeatMode ?: Player.REPEAT_MODE_OFF
        player.shuffleModeEnabled = snapshot?.shuffle ?: false
        player.playbackParameters = PlaybackParameters(settings.playbackSpeed, settings.playbackPitch)
        player.playWhenReady = false
        player.prepare()
    }

    /** Keeps the notification's extra buttons (Settings › General › Notifications) in step with their state. */
    private fun observeNotificationButtons() = serviceScope.launch {
        combine(
            container.settings.settings.map { it.notificationButtons }.distinctUntilChanged(),
            combine(sessionSongId, container.library.favoriteIds) { id, favourites -> id != null && id in favourites },
            modes,
        ) { chosen, favourite, (shuffle, repeat) -> NotificationButtons.layout(chosen, favourite, shuffle, repeat) }
            .collect { layout ->
                customLayout = layout
                mediaSession?.setCustomLayout(layout)
            }
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            NotificationButtons.commands.forEach { commands.add(it) }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands.build())
                .setCustomLayout(customLayout)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                NotificationButtons.FAVOURITE -> sessionSongId.value?.let { id -> serviceScope.launch { container.library.toggleFavorite(id) } }
                NotificationButtons.SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                NotificationButtons.REPEAT -> player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                else -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.withPlayableUri() }.toMutableList())

        /** System media resumption (Android 13+ media controls, Bluetooth play button). */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                try {
                    val restored = loadResumableQueue()
                    if (restored == null) {
                        future.setException(IllegalStateException("Nothing to resume"))
                    } else {
                        future.set(MediaSession.MediaItemsWithStartPosition(restored.first, restored.second, restored.third))
                    }
                } catch (e: Exception) {
                    future.setException(e)
                }
            }
            return future
        }
    }

    // endregion

    private companion object {
        const val TAG = "PlaybackService"
        const val MAX_CONSECUTIVE_ERRORS = 5
    }
}
