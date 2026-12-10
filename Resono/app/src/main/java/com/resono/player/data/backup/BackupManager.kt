package com.resono.player.data.backup

import com.resono.player.i18n.t
import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.resono.player.BuildConfig
import com.resono.player.audio.AudioEffectsRepository
import com.resono.player.data.artwork.CustomArtworkRepository
import com.resono.player.data.artwork.PlaylistCoverRepository
import com.resono.player.data.db.AppDatabase
import com.resono.player.data.db.EqPresetEntity
import com.resono.player.data.db.FavoriteEntity
import com.resono.player.data.db.LyricsEntity
import com.resono.player.data.db.PlayHistoryEntity
import com.resono.player.data.db.SongEntity
import com.resono.player.data.db.toSong
import com.resono.player.data.repo.PlaylistRepository
import com.resono.player.data.repo.safeData
import com.resono.player.domain.model.SongMatcher
import com.resono.player.domain.model.SongRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a backup can hold; each part can be restored on its own. */
enum class BackupPart(val label: String) {
    SETTINGS("Settings, equalizer and backgrounds"),
    PLAYLISTS("Playlists and their covers"),
    FAVORITES("Favourites and listening history"),
    LYRICS("Lyrics"),
    COVERS("Custom album covers"),
    TAGS("Tag edits"),
}

/** A backup's summary: when and by which version it was made, and how much of each part it holds. */
data class BackupInfo(
    val createdAt: Long,
    val appVersion: String,
    val counts: Map<BackupPart, Int>,
)

data class RestoreReport(
    /** How many items of each part were restored. */
    val restored: Map<BackupPart, Int>,
    /** Songs in the backup that couldn't be found on this phone (their entries were skipped). */
    val missingSongs: Int,
)

/** A problem the user can understand and fix. */
class BackupException(message: String) : Exception(message)

/**
 * Backs up and restores what the user made in N Music: settings (theme, Now Playing
 * backgrounds, lyrics style, equalizer), saved EQ presets, playlists with their covers,
 * favourites and listening history, lyrics, and custom album covers.
 *
 * A backup is a plain ZIP file the user saves wherever they like (Drive, Downloads, a
 * computer). Music files are not copied: songs are referred to by path, title, artist
 * and length, and found again on restore (on this phone or a new one) by [SongMatcher].
 *
 * Layout: manifest.json, settings.json, library.json, then covers/<song>.jpg and
 * playlists/<playlist>.jpg images (with their "-source.jpg" and "-edit.txt" files).
 */
class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val settingsStore: DataStore<Preferences>,
    private val effectsStore: DataStore<Preferences>,
    private val effects: AudioEffectsRepository,
    private val playlists: PlaylistRepository,
    private val playlistCovers: PlaylistCoverRepository,
    private val customArtwork: CustomArtworkRepository,
    private val library: com.resono.player.data.repo.LibraryRepository,
) {

    fun suggestedFileName(): String = "N-Music-backup-${LocalDate.now()}.zip"

    // region Create

    suspend fun create(target: Uri): BackupInfo = withContext(Dispatchers.IO) {
        val songs = db.songDao().getAll().associateBy { it.id }
        val refs = JSONArray()
        val refIndex = HashMap<Long, Int>()

        /** The song's index in the backup's song table; songs no longer in the library keep their title and artist. */
        fun ref(songId: Long, title: String? = null, artist: String? = null): Int? {
            refIndex[songId]?.let { return it }
            val song: SongEntity? = songs[songId]
            val json = when {
                song != null -> songJson(song.title, song.artist, song.album, song.durationMs, song.path)
                title != null -> songJson(title, artist.orEmpty(), "", 0L, "")
                else -> return null
            }
            refs.put(json)
            return (refs.length() - 1).also { refIndex[songId] = it }
        }

        val files = ArrayList<Pair<String, File>>()
        val counts = LinkedHashMap<BackupPart, Int>()

        // Playlists (with covers).
        val playlistDao = db.playlistDao()
        val playlistsJson = JSONArray()
        playlistDao.getAllPlaylists().forEachIndexed { i, playlist ->
            val entries = playlistDao.getEntries(playlist.id).sortedBy { it.position }.mapNotNull { ref(it.songId) }
            val cover = playlistCovers.exportFiles(playlist.id)
            cover.forEach { (suffix, file) -> files += "playlists/$i$suffix" to file }
            playlistsJson.put(
                JSONObject()
                    .put("name", playlist.name)
                    .put("created", playlist.createdAt)
                    .put("updated", playlist.updatedAt)
                    .put("songs", JSONArray(entries))
                    .put("cover", cover.isNotEmpty()),
            )
        }
        counts[BackupPart.PLAYLISTS] = playlistsJson.length()

        // Favourites and history.
        val stats = db.statsDao()
        val favorites = JSONArray()
        stats.getFavorites().forEach { f -> ref(f.songId)?.let { favorites.put(JSONObject().put("s", it).put("at", f.addedAt)) } }
        val history = JSONArray()
        stats.getHistory().forEach { h -> ref(h.songId)?.let { history.put(JSONObject().put("s", it).put("at", h.playedAt)) } }
        counts[BackupPart.FAVORITES] = favorites.length()

        // Lyrics.
        val lyrics = JSONArray()
        db.lyricsDao().getAll().forEach { l ->
            ref(l.songId, l.title, l.artist)?.let {
                lyrics.put(
                    JSONObject().put("s", it).put("text", l.text).put("source", l.source)
                        .put("offset", l.offsetMs).put("updated", l.updatedAt),
                )
            }
        }
        counts[BackupPart.LYRICS] = lyrics.length()

        // Custom covers.
        val covers = JSONArray()
        db.customArtworkDao().getAll().forEach { c ->
            val coverFiles = customArtwork.exportFiles(c.songId)
            if (coverFiles.isEmpty()) return@forEach
            val index = ref(c.songId, c.title, c.artist) ?: return@forEach
            coverFiles.forEach { (suffix, file) -> files += "covers/$index$suffix" to file }
            covers.put(JSONObject().put("s", index).put("replaced", c.replaced))
        }
        counts[BackupPart.COVERS] = covers.length()

        // Tag edits, matched to the backup's song table like everything else.
        val tags = JSONArray()
        val byPath = songs.values.associateBy { it.path.trim().lowercase() }
        library.tagEdits.edits.value.forEach { (path, tagEdit) ->
            val song = byPath[path] ?: return@forEach
            ref(song.id)?.let { tags.put(JSONObject().put("s", it).put("edit", com.resono.player.data.tags.TagEdits.toJson(tagEdit))) }
        }
        counts[BackupPart.TAGS] = tags.length()

        // Settings.
        val settings = JSONObject()
            .put("settings", prefsToJson(settingsStore.safeData().first()))
            .put("effects", prefsToJson(effectsStore.safeData().first()))
            .put("eqPresets", JSONArray(effects.exportPresets().map { presetJson(it) }))
        counts[BackupPart.SETTINGS] = 1

        val library = JSONObject()
            .put("songs", refs)
            .put("playlists", playlistsJson)
            .put("favorites", favorites)
            .put("history", history)
            .put("lyrics", lyrics)
            .put("covers", covers)
            .put("tags", tags)

        val info = BackupInfo(System.currentTimeMillis(), BuildConfig.VERSION_NAME, counts)
        // "wt" truncates an existing file; not every storage provider supports it.
        val output = try {
            context.contentResolver.openOutputStream(target, "wt")
        } catch (e: Exception) {
            context.contentResolver.openOutputStream(target)
        } ?: throw BackupException(t("Couldn't save the backup there. Try another folder."))
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putText(MANIFEST, manifestJson(info).toString(2))
            zip.putText(SETTINGS, settings.toString())
            zip.putText(LIBRARY, library.toString())
            for ((name, file) in files) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        info
    }

    private fun songJson(title: String, artist: String, album: String, duration: Long, path: String) =
        JSONObject().put("title", title).put("artist", artist).put("album", album).put("duration", duration).put("path", path)

    private fun presetJson(p: EqPresetEntity) =
        JSONObject().put("name", p.name).put("gains", p.gains).put("preamp", p.preampDb.toDouble())
            .put("bass", p.bassDb.toDouble()).put("treble", p.trebleDb.toDouble())

    private fun manifestJson(info: BackupInfo) = JSONObject()
        .put("format", FORMAT)
        .put("version", VERSION)
        .put("app", info.appVersion)
        .put("build", BuildConfig.VERSION_CODE)
        .put("created", info.createdAt)
        .put("counts", JSONObject().apply { info.counts.forEach { (part, n) -> put(part.name, n) } })

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    // endregion

    // region Inspect and restore

    /** Reads a backup's summary, so the user can choose what to restore. */
    suspend fun inspect(source: Uri): BackupInfo = withContext(Dispatchers.IO) {
        openZip(source).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == MANIFEST) return@withContext parseManifest(zip.readText())
            }
        }
        throw notABackup()
    }

    suspend fun restore(source: Uri, parts: Set<BackupPart>): RestoreReport = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "restore").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            var manifestSeen = false
            var settingsJson: JSONObject? = null
            var libraryJson: JSONObject? = null
            openZip(source).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when {
                        entry.name == MANIFEST -> {
                            parseManifest(zip.readText())
                            manifestSeen = true
                        }
                        entry.name == SETTINGS -> settingsJson = JSONObject(zip.readText())
                        entry.name == LIBRARY -> libraryJson = JSONObject(zip.readText())
                        IMAGE_NAME.matches(entry.name) -> {
                            val out = File(staging, entry.name)
                            out.parentFile?.mkdirs()
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }
            if (!manifestSeen) throw notABackup()
            val restored = LinkedHashMap<BackupPart, Int>()

            settingsJson?.takeIf { BackupPart.SETTINGS in parts }?.let { json ->
                json.optJSONArray("settings")?.let { arr -> settingsStore.edit { it.clear(); it.putJson(arr) } }
                json.optJSONArray("effects")?.let { arr -> effectsStore.edit { it.clear(); it.putJson(arr) } }
                effects.reload()
                json.optJSONArray("eqPresets")?.let { effects.importPresets(parsePresets(it)) }
                restored[BackupPart.SETTINGS] = 1
            }

            val libraryParts = parts - BackupPart.SETTINGS
            var missing = 0
            val lib = libraryJson
            if (libraryParts.isNotEmpty() && lib != null) {
                val library = db.songDao().getAll()
                if (library.isEmpty()) {
                    throw BackupException(t("Your music library is empty. Let N Music finish finding your music, then restore again."))
                }
                val resolved = resolveSongs(lib.optJSONArray("songs") ?: JSONArray(), library)
                val byId = library.associateBy { it.id }
                val unmatched = HashSet<Int>()
                fun song(index: Int): SongEntity? = resolved.getOrNull(index)?.let { byId[it] }.also { if (it == null) unmatched += index }

                if (BackupPart.PLAYLISTS in parts) restored[BackupPart.PLAYLISTS] = restorePlaylists(lib, staging, ::song)
                if (BackupPart.FAVORITES in parts) restored[BackupPart.FAVORITES] = restoreFavorites(lib, ::song)
                if (BackupPart.LYRICS in parts) restored[BackupPart.LYRICS] = restoreLyrics(lib, ::song)
                if (BackupPart.COVERS in parts) restored[BackupPart.COVERS] = restoreCovers(lib, staging, ::song)
                if (BackupPart.TAGS in parts) restored[BackupPart.TAGS] = restoreTags(lib, ::song)
                missing = unmatched.size
            }
            RestoreReport(restored, missing)
        } catch (e: JSONException) {
            throw BackupException(t("This backup file is damaged and couldn't be read."))
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun resolveSongs(refs: JSONArray, library: List<SongEntity>): List<Long?> {
        val matcher = SongMatcher(library.map { it.id to SongRef(it.title, it.artist, it.album, it.durationMs, it.path) })
        return List(refs.length()) { i ->
            val r = refs.getJSONObject(i)
            matcher.find(
                SongRef(
                    title = r.optString("title"),
                    artist = r.optString("artist"),
                    album = r.optString("album"),
                    durationMs = r.optLong("duration"),
                    path = r.optString("path"),
                ),
            )
        }
    }

    private suspend fun restorePlaylists(lib: JSONObject, staging: File, song: (Int) -> SongEntity?): Int {
        val arr = lib.optJSONArray("playlists") ?: return 0
        val existing = db.playlistDao().getAllPlaylists().associateBy { it.name.trim().lowercase() }
        var count = 0
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i)
            val name = p.optString("name").trim()
            if (name.isEmpty()) continue
            val songs = p.optJSONArray("songs") ?: JSONArray()
            val ids = (0 until songs.length()).mapNotNull { song(songs.getInt(it))?.id }.distinct()
            // A playlist with the same name is updated in place, so restoring twice never duplicates it.
            val id = existing[name.lowercase()]?.id?.also { playlists.replaceSongs(it, ids) } ?: playlists.create(name, ids)
            if (p.optBoolean("cover")) playlistCovers.importFiles(id, staged(staging, "playlists/$i"))
            count++
        }
        return count
    }

    private suspend fun restoreFavorites(lib: JSONObject, song: (Int) -> SongEntity?): Int {
        val stats = db.statsDao()
        val favorites = lib.optJSONArray("favorites") ?: JSONArray()
        var count = 0
        for (i in 0 until favorites.length()) {
            val f = favorites.getJSONObject(i)
            val s = song(f.getInt("s")) ?: continue
            stats.addFavorite(FavoriteEntity(s.id, f.optLong("at", System.currentTimeMillis())))
            count++
        }
        val history = lib.optJSONArray("history") ?: JSONArray()
        val known = stats.getHistory().mapTo(HashSet()) { it.songId to it.playedAt }
        val plays = ArrayList<PlayHistoryEntity>()
        for (i in 0 until history.length()) {
            val h = history.getJSONObject(i)
            val s = song(h.getInt("s")) ?: continue
            val at = h.optLong("at")
            if (at > 0 && known.add(s.id to at)) plays += PlayHistoryEntity(songId = s.id, playedAt = at)
        }
        plays.chunked(500).forEach { stats.insertPlays(it) }
        return count
    }

    private suspend fun restoreTags(lib: JSONObject, song: (Int) -> SongEntity?): Int {
        val arr = lib.optJSONArray("tags") ?: return 0
        var count = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val s = song(o.getInt("s")) ?: continue
            val tagEdit = com.resono.player.data.tags.TagEdits.fromJson(o.optJSONObject("edit") ?: continue)
            if (!tagEdit.isValid) continue
            library.tagEdits.set(s.path, tagEdit)
            count++
        }
        if (count > 0) library.scan()
        return count
    }

    private suspend fun restoreLyrics(lib: JSONObject, song: (Int) -> SongEntity?): Int {
        val arr = lib.optJSONArray("lyrics") ?: return 0
        val dao = db.lyricsDao()
        var count = 0
        for (i in 0 until arr.length()) {
            val l = arr.getJSONObject(i)
            val s = song(l.getInt("s")) ?: continue
            val text = l.optString("text")
            if (text.isBlank()) continue
            dao.upsert(
                LyricsEntity(
                    songId = s.id,
                    title = s.title,
                    artist = s.artist,
                    text = text,
                    source = l.optString("source", "backup"),
                    offsetMs = l.optLong("offset"),
                    updatedAt = l.optLong("updated", System.currentTimeMillis()),
                ),
            )
            count++
        }
        return count
    }

    private suspend fun restoreCovers(lib: JSONObject, staging: File, song: (Int) -> SongEntity?): Int {
        val arr = lib.optJSONArray("covers") ?: return 0
        var count = 0
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            val index = c.getInt("s")
            val s = song(index) ?: continue
            if (customArtwork.importFiles(s.toSong(), c.optBoolean("replaced"), staged(staging, "covers/$index"))) count++
        }
        return count
    }

    /** The staged files of one image set, by suffix. */
    private fun staged(staging: File, base: String): Map<String, File> =
        listOf(".jpg", "-source.jpg", "-edit.txt")
            .associateWith { File(staging, base + it) }
            .filterValues { it.exists() }

    private fun parsePresets(arr: JSONArray): List<EqPresetEntity> = List(arr.length()) { i ->
        val p = arr.getJSONObject(i)
        EqPresetEntity(
            name = p.optString("name"),
            gains = p.optString("gains"),
            preampDb = p.optDouble("preamp", 0.0).toFloat(),
            bassDb = p.optDouble("bass", 0.0).toFloat(),
            trebleDb = p.optDouble("treble", 0.0).toFloat(),
        )
    }

    private fun parseManifest(text: String): BackupInfo {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw notABackup()
        }
        if (json.optString("format") != FORMAT) throw notABackup()
        if (json.optInt("version") > VERSION) {
            throw BackupException(t("This backup was made by a newer version of N Music. Update the app, then try again."))
        }
        val counts = json.optJSONObject("counts")
        return BackupInfo(
            createdAt = json.optLong("created"),
            appVersion = json.optString("app"),
            counts = BackupPart.entries.associateWith { counts?.optInt(it.name) ?: 0 },
        )
    }

    private fun notABackup() = BackupException(t("This file isn't an N Music backup."))

    private fun openZip(source: Uri): ZipInputStream {
        val input: InputStream = try {
            context.contentResolver.openInputStream(source)
        } catch (e: Exception) {
            null
        } ?: throw BackupException(t("Couldn't open that file."))
        return ZipInputStream(input.buffered())
    }

    private fun ZipInputStream.readText(): String {
        val bytes = readBytes()
        if (bytes.size > MAX_JSON_BYTES) throw IOException("Backup section too large")
        return String(bytes, Charsets.UTF_8)
    }

    // endregion

    // region Preferences <-> JSON

    private fun prefsToJson(p: Preferences): JSONArray = JSONArray().apply {
        for ((key, value) in p.asMap()) {
            val o = JSONObject().put("k", key.name)
            when (value) {
                is Boolean -> o.put("t", "b").put("v", value)
                is Int -> o.put("t", "i").put("v", value)
                is Long -> o.put("t", "l").put("v", value)
                is Float -> o.put("t", "f").put("v", value.toDouble())
                is Double -> o.put("t", "d").put("v", value)
                is String -> o.put("t", "s").put("v", value)
                is Set<*> -> o.put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
                else -> continue
            }
            put(o)
        }
    }

    private fun MutablePreferences.putJson(arr: JSONArray) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val k = o.optString("k")
            if (k.isEmpty()) continue
            when (o.optString("t")) {
                "b" -> this[booleanPreferencesKey(k)] = o.getBoolean("v")
                "i" -> this[intPreferencesKey(k)] = o.getInt("v")
                "l" -> this[longPreferencesKey(k)] = o.getLong("v")
                "f" -> this[floatPreferencesKey(k)] = o.getDouble("v").toFloat()
                "d" -> this[doublePreferencesKey(k)] = o.getDouble("v")
                "s" -> this[stringPreferencesKey(k)] = o.getString("v")
                "ss" -> {
                    val values = o.getJSONArray("v")
                    this[stringSetPreferencesKey(k)] = (0 until values.length()).mapTo(HashSet()) { values.getString(it) }
                }
            }
        }
    }

    // endregion

    private companion object {
        const val FORMAT = "n-music-backup"
        const val VERSION = 1
        const val MANIFEST = "manifest.json"
        const val SETTINGS = "settings.json"
        const val LIBRARY = "library.json"
        const val MAX_JSON_BYTES = 64 * 1024 * 1024
        /** Only image sets written by [create]; anything else in the ZIP is ignored (no path tricks). */
        val IMAGE_NAME = Regex("""^(covers|playlists)/\d{1,6}(-source)?\.jpg$|^(covers|playlists)/\d{1,6}-edit\.txt$""")
    }
}
