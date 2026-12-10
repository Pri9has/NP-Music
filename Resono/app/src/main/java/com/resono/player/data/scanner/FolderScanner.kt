package com.resono.player.data.scanner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.resono.player.audio.formats.ChannelByteSource
import com.resono.player.audio.formats.ExtendedAudio
import com.resono.player.audio.formats.ExtendedFormat
import com.resono.player.data.db.SongEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.FileInputStream

/** A folder the user picked (a document tree they granted access to). */
data class MusicFolder(val uri: String) {
    /** "Music/Hi-Res", or "1A2B-3C4D/Music" on an SD card. */
    val name: String
        get() {
            val id = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)) }.getOrNull() ?: return uri
            val volume = id.substringBefore(':', "")
            val path = id.substringAfter(':')
            return when {
                volume.isEmpty() -> id
                volume == "primary" -> path.ifEmpty { "Internal storage" }
                else -> if (path.isEmpty()) volume else "$volume/$path"
            }
        }
}

/**
 * The folders the user added for music Android's media index leaves out (APE, WavPack, DSD,
 * AIFF on many phones). Access is a persisted document-tree grant, so it survives restarts.
 */
class MusicFolders(private val context: Context) {
    private val prefs = context.getSharedPreferences("music_folders", Context.MODE_PRIVATE)
    private val _folders = MutableStateFlow(load())
    val folders: StateFlow<List<MusicFolder>> = _folders.asStateFlow()

    /** Keeps access to [tree]; false if Android didn't let us keep it. */
    fun add(tree: Uri): Boolean {
        return try {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            save((_folders.value.map { it.uri } + tree.toString()).distinct())
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun remove(folder: MusicFolder) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(folder.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        save(_folders.value.map { it.uri } - folder.uri)
    }

    private fun save(uris: List<String>) {
        prefs.edit().putStringSet(KEY, uris.toSet()).apply()
        _folders.value = uris.map(::MusicFolder)
    }

    private fun load(): List<MusicFolder> {
        // Folders whose grant is gone (the user revoked it in system settings) are dropped.
        val granted = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        return prefs.getStringSet(KEY, emptySet()).orEmpty().filter { it in granted }.sorted().map(::MusicFolder)
    }

    private companion object {
        const val KEY = "trees"
    }
}

/**
 * Walks the music folders for APE, WavPack, DSD and AIFF files and reads their tags with our
 * own readers. Files unchanged since the last scan (same size and date) reuse their old entry,
 * so rescans only open new or edited files.
 */
class FolderScanner(private val context: Context) {

    fun scan(folders: List<MusicFolder>, previous: List<SongEntity>): List<SongEntity> {
        val known = previous.filter { it.contentUri != null }.associateBy { it.contentUri }
        val out = LinkedHashMap<Long, SongEntity>()
        for (folder in folders) {
            try {
                walk(Uri.parse(folder.uri), folder, known, out)
            } catch (e: Exception) {
                // A folder that was moved or deleted (or lost its grant) shouldn't stop the rest.
                Log.w(TAG, "Couldn't scan ${folder.name}", e)
            }
        }
        return out.values.toList()
    }

    private fun walk(tree: Uri, folder: MusicFolder, known: Map<String?, SongEntity>, out: MutableMap<Long, SongEntity>) {
        val resolver = context.contentResolver
        val pending = ArrayDeque<String>()
        pending += DocumentsContract.getTreeDocumentId(tree)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (pending.isNotEmpty()) {
            val parent = pending.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            resolver.query(children, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending += id
                        continue
                    }
                    val format = ExtendedFormat.forFileName(name) ?: continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                    val size = if (c.isNull(3)) 0L else c.getLong(3)
                    val modifiedSec = if (c.isNull(4)) 0L else c.getLong(4) / 1000
                    val old = known[uri]
                    val entry = if (old != null && old.sizeBytes == size && old.dateModified == modifiedSec) {
                        old
                    } else {
                        probe(uri, id, name, folder, format, size, modifiedSec)
                    }
                    if (entry != null) out[entry.id] = entry
                }
            }
        }
    }

    private fun probe(uri: String, documentId: String, name: String, folder: MusicFolder, format: ExtendedFormat, size: Long, modifiedSec: Long): SongEntity? {
        val result = try {
            context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { channel -> ExtendedAudio.probe(ChannelByteSource(channel)) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read $name", e)
            null
        } ?: return null

        val path = pathFor(documentId, folder, name)
        val parent = path.substringBeforeLast('/', "/").ifEmpty { "/" }
        val tags = result.tags
        val artist = tags.artist ?: MediaStoreScanner.UNKNOWN_ARTIST
        val album = tags.album ?: parent.substringAfterLast('/').ifEmpty { MediaStoreScanner.UNKNOWN_ALBUM }
        val albumOwner = tags.albumArtist ?: artist
        return SongEntity(
            id = stableId(uri),
            title = tags.title ?: name.substringBeforeLast('.'),
            artist = artist,
            album = album,
            albumId = stableId("album\u0000${albumOwner.lowercase()}\u0000${album.lowercase()}"),
            composer = tags.composer,
            genre = tags.genre,
            durationMs = result.durationMs,
            trackNumber = tags.track,
            discNumber = tags.disc.coerceAtLeast(1),
            year = tags.year,
            dateAdded = modifiedSec,
            dateModified = modifiedSec,
            path = path,
            folder = parent,
            mimeType = mimeFor(format),
            sizeBytes = size,
            bitrate = if (result.durationMs > 0) (size * 8_000 / result.durationMs).toInt() else null,
            contentUri = uri,
        )
    }

    companion object {
        private const val TAG = "FolderScanner"

        /**
         * The file's usual path, so it groups with MediaStore folders and duplicates are spotted:
         * "primary:Music/a.ape" is /storage/emulated/0/Music/a.ape.
         */
        internal fun pathFor(documentId: String, folder: MusicFolder, name: String): String {
            val volume = documentId.substringBefore(':', "")
            val rest = documentId.substringAfter(':')
            return when {
                volume == "primary" -> "/storage/emulated/0/$rest"
                volume.isNotEmpty() && !volume.contains('/') -> "/storage/$volume/$rest"
                else -> "/${folder.name}/$name"
            }
        }

        fun mimeFor(format: ExtendedFormat): String = when (format) {
            ExtendedFormat.APE -> "audio/x-ape"
            ExtendedFormat.WAVPACK -> "audio/x-wavpack"
            ExtendedFormat.DSF -> "audio/x-dsf"
            ExtendedFormat.DFF -> "audio/x-dff"
            ExtendedFormat.AIFF -> "audio/x-aiff"
        }

        /** A negative id that stays the same for the same [key] (64-bit FNV-1a). */
        internal fun stableId(key: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (ch in key) {
                h = h xor ch.code.toLong()
                h *= 0x100000001b3L
            }
            return -(h and 0x3FFFFFFFFFFFFFFFL) - 1
        }
    }
}
