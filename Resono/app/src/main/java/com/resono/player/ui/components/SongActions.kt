package com.resono.player.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.Song

/** App-wide song actions, provided once by the scaffold so every list can use them. */
class SongActions(
    val play: (songs: List<Song>, index: Int) -> Unit,
    val shuffle: (songs: List<Song>) -> Unit,
    val playNext: (songs: List<Song>) -> Unit,
    val addToQueue: (songs: List<Song>) -> Unit,
    val addToPlaylist: (songs: List<Song>) -> Unit,
    val toggleFavorite: (song: Song) -> Unit,
    val openCollection: (type: CollectionType, key: String) -> Unit,
    val openPlaylist: (id: Long) -> Unit,
    val openNowPlaying: () -> Unit,
    val openEqualizer: () -> Unit,
    /** Opens the cover editor (crop, replace, restore); [pick] starts by choosing a new image. */
    val editArtwork: (songId: Long, pick: Boolean) -> Unit = { _, _ -> },
    /** Opens the song picker for adding songs to a playlist. */
    val addSongsToPlaylist: (playlistId: Long) -> Unit = {},
    /** Opens the crop editor for a playlist cover; [source] is a PlaylistCoverSourceKind, [songId] for SONG. */
    val editPlaylistCover: (playlistId: Long, source: String, songId: Long) -> Unit = { _, _, _ -> },
)

val LocalSongActions = staticCompositionLocalOf<SongActions> { error("SongActions not provided") }

/** Current song id (for highlighting) and favourite ids, provided by the scaffold. */
val LocalCurrentSongId = compositionLocalOf<Long?> { null }
val LocalFavoriteIds = compositionLocalOf<Set<Long>> { emptySet() }
