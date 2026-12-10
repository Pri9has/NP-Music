package com.resono.player.domain.model

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/** A playable track from the device library (MediaStore-backed). */
data class Song(
    val id: Long,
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
    val dateAddedSec: Long,
    val path: String,
    val folder: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val bitrate: Int?,
    /** Where to play a music-folder song from; null for MediaStore songs. */
    val contentUri: String? = null,
) {
    val uri: Uri get() = contentUri?.let(Uri::parse) ?: songUri(id)

    /** Container/codec label derived from the file extension, e.g. "FLAC". */
    val formatLabel: String
        get() = when (val ext = path.substringAfterLast('.', "").uppercase()) {
            "WV" -> "WavPack"
            "DSF", "DFF" -> "DSD"
            "AIF", "AIFF", "AIFC" -> "AIFF"
            "" -> mimeType?.substringAfter('/')?.uppercase() ?: "AUDIO"
            else -> ext
        }

    companion object {
        /** Playable URI for a song id: music-folder songs (negative ids) map to their document. */
        fun songUri(id: Long): Uri =
            (if (id < 0) ExternalTracks.uri(id) else null)
                ?: ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

        fun albumArtUri(albumId: Long): Uri =
            ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    }
}

/**
 * Document URIs of the songs found in the user's music folders, by song id. The library keeps
 * it current, so code that only has an id (artwork, restored queues) can still find the file.
 */
object ExternalTracks {
    private val uris = java.util.concurrent.ConcurrentHashMap<Long, Uri>()

    fun uri(id: Long): Uri? = uris[id]

    fun replaceAll(entries: Map<Long, String>) {
        uris.keys.retainAll(entries.keys)
        entries.forEach { (id, uri) -> uris[id] = Uri.parse(uri) }
    }
}

/** Every way the library can be grouped or filtered into a song list. */
enum class CollectionType(val title: String) {
    ALBUM("Album"),
    ARTIST("Artist"),
    GENRE("Genre"),
    FOLDER("Folder"),
    COMPOSER("Composer"),
    RECENTLY_PLAYED("Recently played"),
    RECENTLY_ADDED("Recently added"),
    MOST_PLAYED("Most played"),
    FAVORITES("Favorites"),
}

/** An album, artist, genre, folder or composer with summary counts. */
data class MusicGroup(
    val type: CollectionType,
    val key: String,
    val title: String,
    val subtitle: String?,
    val songCount: Int,
    val albumCount: Int,
    val artSongId: Long,
)

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val songCount: Int,
    val artSongId: Long?,
)

data class PlaylistTrack(
    val entryId: Long,
    val position: Int,
    val song: Song,
)

data class ScanState(
    val isScanning: Boolean = false,
    val lastScanCount: Int = 0,
    val lastScanAt: Long = 0L,
    val error: String? = null,
)

data class SearchResults(
    val query: String = "",
    val songs: List<Song> = emptyList(),
    val albums: List<MusicGroup> = emptyList(),
    val artists: List<MusicGroup> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

enum class SongSort(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    DATE_ADDED("Date added"),
    DURATION("Duration"),
}

data class ImportReport(
    val playlistId: Long,
    val name: String,
    val matched: Int,
    val missing: Int,
)
