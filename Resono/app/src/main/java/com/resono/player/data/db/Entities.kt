package com.resono.player.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.MusicGroup
import com.resono.player.domain.model.Song

/**
 * Local cache of the library. MediaStore songs use the MediaStore _ID as key; songs found in
 * the user's music folders (formats MediaStore doesn't list) have negative ids and a
 * [contentUri] to play them from.
 */
@Entity(
    tableName = "songs",
    indices = [Index("albumId"), Index("artist"), Index("dateAdded"), Index("folder")],
)
data class SongEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val composer: String?,
    val genre: String?,
    val durationMs: Long,
    val trackNumber: Int,
    val discNumber: Int,
    val year: Int,
    val dateAdded: Long,
    val dateModified: Long,
    val path: String,
    val folder: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val bitrate: Int?,
    /** Document URI of a music-folder song; null for MediaStore songs. */
    val contentUri: String? = null,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val songId: Long,
    val addedAt: Long,
)

@Entity(tableName = "play_history", indices = [Index("songId"), Index("playedAt")])
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAt: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "playlist_entries", indices = [Index("playlistId")])
data class PlaylistEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

@Entity(tableName = "eq_presets")
data class EqPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Comma-separated band gains in dB. */
    val gains: String,
    val preampDb: Float,
    val bassDb: Float,
    val trebleDb: Float,
)

/** Saved lyrics for one song (LRC or plain text). */
@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val songId: Long,
    /** Kept so lyrics can be re-linked if MediaStore gives the file a new id. */
    val title: String,
    val artist: String,
    val text: String,
    val source: String,
    val offsetMs: Long,
    val updatedAt: Long,
)

/** Result row for grouped library queries (albums, artists, genres...). */
data class GroupRow(
    val groupKey: String,
    val title: String,
    val subtitle: String?,
    val songCount: Int,
    val albumCount: Int,
    val artSongId: Long,
)

data class PlaylistRow(
    val id: Long,
    val name: String,
    val songCount: Int,
    val artSongId: Long?,
)

data class PlaylistSongRow(
    @Embedded val song: SongEntity,
    val entryId: Long,
    val position: Int,
)

data class SongPath(
    val id: Long,
    val path: String,
)

fun SongEntity.toSong() = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    composer = composer,
    genre = genre,
    durationMs = durationMs,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    dateAddedSec = dateAdded,
    path = path,
    folder = folder,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    bitrate = bitrate,
    contentUri = contentUri,
)

fun GroupRow.toGroup(type: CollectionType): MusicGroup {
    val displayTitle = if (type == CollectionType.FOLDER) {
        title.trimEnd('/').substringAfterLast('/').ifEmpty { title }
    } else {
        title
    }
    val displaySubtitle = if (type == CollectionType.FOLDER) title else subtitle
    return MusicGroup(type, groupKey, displayTitle, displaySubtitle, songCount, albumCount, artSongId)
}

/**
 * A user's custom cover for one song. The image itself lives in app storage
 * (files/artwork); the song file and its original artwork are never modified.
 */
@Entity(tableName = "custom_artwork")
data class CustomArtworkEntity(
    @PrimaryKey val songId: Long,
    /** Kept so the artwork can be re-linked if MediaStore gives the file a new id. */
    val title: String,
    val artist: String,
    /** Changes on every edit; part of the image cache key. */
    val version: Long,
    /** True when the user picked a replacement image (kept uncropped as the crop source). */
    val replaced: Boolean,
    /** Crop square within the source image, as fractions (see CropMath). */
    val cropLeft: Float,
    val cropTop: Float,
    val cropSize: Float,
)
