package com.resono.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The player the MediaSession publishes. It forwards everything to the real player,
 * except that the published metadata can be decorated: while a synced lyric line is
 * set it replaces the artist, and a custom cover replaces the artwork. This is how
 * they reach the lock screen, the media notification and other system media
 * controls using only the public MediaSession API (no privileged or hidden APIs).
 *
 * The in-app UI is unaffected: it reads each queue item's own metadata.
 * All methods must be called on the player's application (main) thread.
 */
@OptIn(UnstableApi::class)
class LyricsSessionPlayer(player: Player) : ForwardingPlayer(player) {

    /** Listeners registered through this player (the session's), notified on line changes. */
    private val listeners = LinkedHashSet<Player.Listener>()

    /**
     * Registered on the real player after every session listener, so that when the
     * real player reports new metadata (e.g. tags read from the file) while a line is
     * shown, the session ends up with the decorated metadata again.
     */
    private val redispatcher = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            if (line != null || artwork != null) dispatch()
        }
    }

    /** The lyric line currently published, or null to publish the original metadata. */
    var line: String? = null
        private set

    /** JPEG bytes of the current song's custom cover, or null for its own artwork. */
    var artwork: ByteArray? = null
        private set

    override fun getMediaMetadata(): MediaMetadata {
        val base = super.getMediaMetadata()
        val text = line
        val art = artwork
        if (text == null && art == null) return base
        return base.buildUpon().apply {
            if (text != null) {
                setArtist("♪ $text")
                setSubtitle(text)
            }
            if (art != null) {
                setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                setArtworkUri(null)
            }
        }.build()
    }

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        listeners += listener
        // Keep the redispatcher last in the real player's listener list.
        wrappedPlayer.removeListener(redispatcher)
        wrappedPlayer.addListener(redispatcher)
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        listeners -= listener
        if (listeners.isEmpty()) wrappedPlayer.removeListener(redispatcher)
    }

    /** Publishes [text] (null or blank restores the original metadata) and notifies the session. */
    fun setLine(text: String?) {
        val value = text?.trim()?.takeIf { it.isNotEmpty() }
        if (value == line) return
        line = value
        dispatch()
    }

    /** Publishes a custom cover (null restores the song's own artwork) and notifies the session. */
    fun setArtwork(bytes: ByteArray?) {
        if (bytes === artwork || (bytes != null && artwork != null && bytes.contentEquals(artwork))) return
        artwork = bytes
        dispatch()
    }

    /** Drops the line and custom cover (on song change) with a single notification. */
    fun clear() {
        if (line == null && artwork == null) return
        line = null
        artwork = null
        dispatch()
    }

    private fun dispatch() {
        val metadata = mediaMetadata
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
        for (listener in listeners.toList()) {
            listener.onMediaMetadataChanged(metadata)
            listener.onEvents(this, events)
        }
    }
}
