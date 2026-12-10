package com.resono.player.data.tags

import android.content.Context
import com.resono.player.data.db.SongEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/**
 * Tags the user edited in N Music, by file path. The music files themselves are never
 * written: the edits are applied to the library each time it is scanned, and travel with
 * backups.
 */
class TagEdits(context: Context) {
    private val file = File(context.filesDir, "tag_edits.json")
    private val _edits = MutableStateFlow(load())
    val edits: StateFlow<Map<String, TagEdit>> = _edits.asStateFlow()

    fun get(path: String): TagEdit? = _edits.value[key(path)]

    @Synchronized
    fun set(path: String, edit: TagEdit) = save(_edits.value + (key(path) to edit.cleaned()))

    @Synchronized
    fun remove(path: String) = save(_edits.value - key(path))

    /** [song] as the library shows it: with the user's edits, if any. */
    fun apply(song: SongEntity): SongEntity {
        val edit = get(song.path) ?: return song
        val album = edit.album.ifBlank { song.album }
        return song.copy(
            title = edit.title.ifBlank { song.title },
            artist = edit.artist.ifBlank { song.artist },
            album = album,
            albumId = if (album.equals(song.album, ignoreCase = true)) song.albumId else TagMath.albumIdFor(album, song.folder),
            genre = edit.genre.ifBlank { null },
            composer = edit.composer.ifBlank { null },
            year = edit.year,
            trackNumber = edit.track,
        )
    }

    private fun key(path: String) = path.trim().lowercase()

    private fun save(map: Map<String, TagEdit>) {
        val json = JSONObject()
        map.forEach { (path, e) -> json.put(path, toJson(e)) }
        val temp = File(file.parentFile, "tag_edits.tmp")
        temp.writeText(json.toString())
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
        _edits.value = map
    }

    private fun load(): Map<String, TagEdit> = try {
        if (!file.isFile) {
            emptyMap()
        } else {
            val json = JSONObject(file.readText())
            json.keys().asSequence().associateWith { fromJson(json.getJSONObject(it)) }
        }
    } catch (e: Exception) {
        emptyMap()
    }

    companion object {
        fun toJson(e: TagEdit): JSONObject = JSONObject()
            .put("title", e.title).put("artist", e.artist).put("album", e.album)
            .put("genre", e.genre).put("composer", e.composer).put("year", e.year).put("track", e.track)

        fun fromJson(o: JSONObject) = TagEdit(
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            genre = o.optString("genre"),
            composer = o.optString("composer"),
            year = o.optInt("year"),
            track = o.optInt("track"),
        )
    }
}
