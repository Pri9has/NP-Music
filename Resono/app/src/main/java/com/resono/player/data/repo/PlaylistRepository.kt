package com.resono.player.data.repo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.resono.player.data.artwork.PlaylistCoverRepository
import com.resono.player.data.db.AppDatabase
import com.resono.player.data.db.PlaylistEntity
import com.resono.player.data.db.PlaylistEntryEntity
import com.resono.player.data.db.toSong
import com.resono.player.data.playlist.PlaylistFiles
import com.resono.player.domain.model.ImportReport
import com.resono.player.domain.model.PlaylistSummary
import com.resono.player.domain.model.PlaylistTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Result of adding songs to a playlist: how many were added and how many were already in it. */
data class AddSongsResult(val added: Int, val skipped: Int)

class PlaylistRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val covers: PlaylistCoverRepository,
) {
    private val dao = db.playlistDao()

    val playlists: Flow<List<PlaylistSummary>> = dao.observePlaylists().map { rows ->
        rows.map { PlaylistSummary(it.id, it.name, it.songCount, it.artSongId) }
    }

    fun playlistName(id: Long): Flow<String?> = dao.observePlaylist(id).map { it?.name }

    fun tracks(id: Long): Flow<List<PlaylistTrack>> = dao.observeSongs(id).map { rows ->
        rows.map { PlaylistTrack(it.entryId, it.position, it.song.toSong()) }
    }

    suspend fun create(name: String, songIds: List<Long> = emptyList()): Long = withContext(Dispatchers.IO) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            val id = dao.insertPlaylist(PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now))
            val unique = songIds.distinct()
            if (unique.isNotEmpty()) {
                dao.insertEntries(unique.mapIndexed { i, songId -> PlaylistEntryEntity(playlistId = id, songId = songId, position = i) })
            }
            id
        }
    }

    /** Replaces a playlist's songs (used when restoring a backup over a playlist of the same name). */
    suspend fun replaceSongs(id: Long, songIds: List<Long>) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteEntriesOf(id)
            val unique = songIds.distinct()
            if (unique.isNotEmpty()) {
                dao.insertEntries(unique.mapIndexed { i, songId -> PlaylistEntryEntity(playlistId = id, songId = songId, position = i) })
            }
            dao.touch(id, System.currentTimeMillis())
        }
    }

    suspend fun rename(id: Long, name: String) = withContext(Dispatchers.IO) {
        dao.rename(id, name.trim(), System.currentTimeMillis())
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteEntriesOf(id)
            dao.deletePlaylist(id)
        }
        covers.remove(id)
    }

    /**
     * Adds [songIds] to the end of the playlist. Songs already in it (or repeated in the
     * list) are skipped, so a playlist never gets the same song twice by accident.
     */
    suspend fun addSongs(id: Long, songIds: List<Long>): AddSongsResult = withContext(Dispatchers.IO) {
        if (songIds.isEmpty()) return@withContext AddSongsResult(0, 0)
        db.withTransaction {
            val existing = dao.getEntries(id).mapTo(HashSet()) { it.songId }
            val fresh = songIds.distinct().filter { it !in existing }
            if (fresh.isNotEmpty()) {
                val start = dao.maxPosition(id) + 1
                dao.insertEntries(fresh.mapIndexed { i, songId -> PlaylistEntryEntity(playlistId = id, songId = songId, position = start + i) })
                dao.touch(id, System.currentTimeMillis())
            }
            AddSongsResult(added = fresh.size, skipped = songIds.size - fresh.size)
        }
    }

    /** Ids of the songs in a playlist (for marking songs that are already in it). */
    fun songIds(id: Long): Flow<Set<Long>> = dao.observeSongs(id).map { rows -> rows.mapTo(HashSet()) { it.song.id } }

    suspend fun removeEntry(playlistId: Long, entryId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteEntry(entryId)
            renumber(playlistId)
        }
    }

    suspend fun move(playlistId: Long, from: Int, to: Int) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val entries = dao.getEntries(playlistId).toMutableList()
            if (from !in entries.indices || to !in entries.indices || from == to) return@withTransaction
            entries.add(to, entries.removeAt(from))
            dao.updateEntries(entries.mapIndexed { i, e -> e.copy(position = i) })
            dao.touch(playlistId, System.currentTimeMillis())
        }
    }

    private suspend fun renumber(playlistId: Long) {
        val entries = dao.getEntries(playlistId)
        dao.updateEntries(entries.mapIndexed { i, e -> e.copy(position = i) })
    }

    /** Imports an M3U/M3U8/PLS/WPL document chosen with the system file picker. */
    suspend fun import(uri: Uri): ImportReport = withContext(Dispatchers.IO) {
        val fileName = displayName(uri) ?: "Imported playlist"
        val content = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("Could not open the playlist file")
        val entries = PlaylistFiles.parse(content, fileName)
        val library = db.songDao().getAllPaths().map { it.id to it.path }
        val matched = PlaylistFiles.match(entries, library)
        val ids = matched.filterNotNull()
        val name = fileName.substringBeforeLast('.').ifBlank { "Imported playlist" }
        val id = create(name, ids)
        ImportReport(id, name, matched = ids.size, missing = matched.size - ids.size)
    }

    /** Writes the playlist as an extended M3U8 file to a document the user created. */
    suspend fun export(id: Long, target: Uri): Int = withContext(Dispatchers.IO) {
        val rows = dao.getSongs(id)
        val text = PlaylistFiles.writeM3u(rows.map {
            PlaylistFiles.ExportTrack(it.song.path, it.song.title, it.song.artist, it.song.durationMs)
        })
        context.contentResolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: error("Could not write the playlist file")
        rows.size
    }

    suspend fun nameOf(id: Long): String? = withContext(Dispatchers.IO) { dao.getPlaylist(id)?.name }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
}
