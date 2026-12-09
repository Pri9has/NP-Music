package com.resono.player.data.scanner

import android.content.Context
import android.database.Cursor
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.resono.player.data.db.SongEntity
import java.io.File

/**
 * Reads the device's indexed audio from MediaStore. Formats MediaStore does not
 * index (some devices skip APE/DSF) will not appear until a file-system scanner
 * is added; see README "Format support".
 */
class MediaStoreScanner(private val context: Context) {

    fun scan(): List<SongEntity> {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val sdk = Build.VERSION.SDK_INT

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.COMPOSER)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (sdk >= Build.VERSION_CODES.Q) add(MediaStore.Audio.Media.RELATIVE_PATH)
            if (sdk >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.GENRE)
                add(MediaStore.Audio.Media.BITRATE)
            }
        }.toTypedArray()

        val legacyGenres = if (sdk < Build.VERSION_CODES.R) loadLegacyGenres() else emptyMap()
        val songs = ArrayList<SongEntity>()

        resolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null,
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val composerCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.COMPOSER)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val modifiedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            @Suppress("DEPRECATION")
            val dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val relPathCol = if (sdk >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
            val genreCol = if (sdk >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
            val bitrateCol = if (sdk >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Audio.Media.BITRATE) else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val displayName = c.stringOrNull(nameCol).orEmpty()
                val data = c.stringOrNull(dataCol)
                val relativePath = c.stringOrNull(relPathCol)
                val path = when {
                    !data.isNullOrBlank() -> data
                    relativePath != null -> "/$relativePath$displayName"
                    else -> displayName
                }
                val folder = File(path).parent ?: relativePath ?: "/"
                val rawTrack = c.intOrZero(trackCol)
                // MediaStore encodes disc as thousands: 2005 = disc 2, track 5.
                val disc = (rawTrack / 1000).coerceAtLeast(1)
                val track = rawTrack % 1000

                songs += SongEntity(
                    id = id,
                    title = c.stringOrNull(titleCol).cleanTag()
                        ?: displayName.substringBeforeLast('.'),
                    artist = c.stringOrNull(artistCol).cleanTag() ?: UNKNOWN_ARTIST,
                    album = c.stringOrNull(albumCol).cleanTag()
                        ?: folder.substringAfterLast('/').ifEmpty { UNKNOWN_ALBUM },
                    albumId = c.getLong(albumIdCol),
                    composer = c.stringOrNull(composerCol).cleanTag(),
                    genre = if (genreCol >= 0) c.stringOrNull(genreCol).cleanTag() else legacyGenres[id],
                    durationMs = c.getLong(durationCol),
                    trackNumber = track,
                    discNumber = disc,
                    year = c.intOrZero(yearCol),
                    dateAdded = c.getLong(addedCol),
                    dateModified = c.getLong(modifiedCol),
                    path = path,
                    folder = folder,
                    mimeType = c.stringOrNull(mimeCol),
                    sizeBytes = c.getLong(sizeCol),
                    bitrate = if (bitrateCol >= 0 && !c.isNull(bitrateCol)) c.getInt(bitrateCol) else null,
                )
            }
        }
        return songs
    }

    /** Before Android 11 the genre is only reachable through the Genres.Members tables. */
    private fun loadLegacyGenres(): Map<Long, String> {
        val result = HashMap<Long, String>()
        val resolver = context.contentResolver
        try {
            resolver.query(
                MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null, null, null,
            )?.use { genres ->
                while (genres.moveToNext()) {
                    val genreId = genres.getLong(0)
                    val name = genres.getString(1).cleanTag() ?: continue
                    resolver.query(
                        MediaStore.Audio.Genres.Members.getContentUri("external", genreId),
                        arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                        null, null, null,
                    )?.use { members ->
                        while (members.moveToNext()) result[members.getLong(0)] = name
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Legacy genre lookup failed", e)
        }
        return result
    }

    private fun Cursor.stringOrNull(index: Int): String? =
        if (index < 0 || isNull(index)) null else getString(index)

    private fun Cursor.intOrZero(index: Int): Int =
        if (index < 0 || isNull(index)) 0 else getInt(index)

    private fun String?.cleanTag(): String? =
        this?.trim()?.takeIf { it.isNotEmpty() && it != "<unknown>" }

    companion object {
        private const val TAG = "MediaStoreScanner"
        const val UNKNOWN_ARTIST = "Unknown artist"
        const val UNKNOWN_ALBUM = "Unknown album"
    }
}
