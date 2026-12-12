package com.resono.player.data.repo

import com.resono.player.data.scanner.LibraryFilter
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.room.withTransaction
import com.resono.player.data.db.AppDatabase
import com.resono.player.data.db.FavoriteEntity
import com.resono.player.data.db.GroupRow
import com.resono.player.data.db.PlayHistoryEntity
import com.resono.player.data.db.SongEntity
import com.resono.player.data.db.toGroup
import com.resono.player.data.db.toSong
import com.resono.player.data.scanner.FolderScanner
import com.resono.player.data.scanner.MediaStoreScanner
import com.resono.player.data.scanner.MusicFolder
import com.resono.player.data.scanner.HiddenItems
import com.resono.player.data.tags.TagEdit
import com.resono.player.data.tags.TagEdits
import com.resono.player.data.scanner.MusicFolders
import com.resono.player.domain.model.ExternalTracks
import android.net.Uri
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.MusicGroup
import com.resono.player.domain.model.ScanState
import com.resono.player.domain.model.SearchResults
import com.resono.player.domain.model.Song
import com.resono.player.domain.model.SongSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LibraryRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
) {
    private val songDao = db.songDao()
    private val statsDao = db.statsDao()
    private val scanner = MediaStoreScanner(context)
    private val folderScanner = FolderScanner(context)

    /** Folders the user added for formats Android's media index leaves out. */
    val musicFolders = MusicFolders(context)

    /** Songs and folders the user hid from the library. */
    val hidden = HiddenItems(context)

    /** Tags edited in the app (the files stay unchanged). */
    val tagEdits = TagEdits(context)
    private val scanMutex = Mutex()
    private val _scanState = MutableStateFlow(ScanState())
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    private var observer: ContentObserver? = null
    private var rescanJob: Job? = null

    val songs: Flow<List<Song>> = songDao.observeAll().asSongs()
    val songCount: Flow<Int> = songDao.observeCount()

    val albums: Flow<List<MusicGroup>> = songDao.observeAlbums().asGroups(CollectionType.ALBUM)
    val artists: Flow<List<MusicGroup>> = songDao.observeArtists().asGroups(CollectionType.ARTIST)
    val genres: Flow<List<MusicGroup>> = songDao.observeGenres().asGroups(CollectionType.GENRE)
    val folders: Flow<List<MusicGroup>> = songDao.observeFolders().asGroups(CollectionType.FOLDER)
    val composers: Flow<List<MusicGroup>> = songDao.observeComposers().asGroups(CollectionType.COMPOSER)

    val favoriteIds: Flow<Set<Long>> = statsDao.observeFavoriteIds().map { it.toSet() }

    /** How many songs came from the music folders. */
    val folderSongCount: Flow<Int> = songDao.observeExternalUris().map { it.size }

    init {
        // Code that only has a song id (artwork, restored queues) finds music-folder files here.
        scope.launch {
            songDao.observeExternalUris().collect { rows -> ExternalTracks.replaceAll(rows.associate { it.id to it.contentUri }) }
        }
    }

    /** Adds a folder the user picked and scans it; false if access couldn't be kept. */
    fun addMusicFolder(tree: Uri): Boolean {
        if (!musicFolders.add(tree)) return false
        scope.launch { scan() }
        return true
    }

    fun removeMusicFolder(folder: MusicFolder) {
        musicFolders.remove(folder)
        scope.launch { scan() }
    }

    fun sortedSongs(sort: SongSort, descending: Boolean): Flow<List<Song>> = songs.map { list ->
        val sorted = when (sort) {
            SongSort.TITLE -> list
            SongSort.ARTIST -> list.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER, Song::artist)
                    .thenBy(String.CASE_INSENSITIVE_ORDER, Song::album)
                    .thenBy(Song::discNumber).thenBy(Song::trackNumber),
            )
            SongSort.ALBUM -> list.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER, Song::album)
                    .thenBy(Song::discNumber).thenBy(Song::trackNumber),
            )
            SongSort.DATE_ADDED -> list.sortedByDescending { it.dateAddedSec }
            SongSort.DURATION -> list.sortedByDescending { it.durationMs }
        }
        if (descending) sorted.asReversed() else sorted
    }

    fun collection(type: CollectionType, key: String, limit: Int = 500): Flow<List<Song>> = when (type) {
        CollectionType.ALBUM -> key.toLongOrNull()?.let { songDao.observeByAlbum(it).asSongs() } ?: flowOf(emptyList())
        CollectionType.ARTIST -> songDao.observeByArtist(key).asSongs()
        CollectionType.GENRE -> songDao.observeByGenre(key).asSongs()
        CollectionType.FOLDER -> songDao.observeByFolder(key).asSongs()
        CollectionType.COMPOSER -> songDao.observeByComposer(key).asSongs()
        CollectionType.RECENTLY_PLAYED -> statsDao.observeRecentlyPlayed(limit).asSongs()
        CollectionType.RECENTLY_ADDED -> songDao.observeRecentlyAdded(limit).asSongs()
        CollectionType.MOST_PLAYED -> statsDao.observeMostPlayed(limit).asSongs()
        CollectionType.FAVORITES -> statsDao.observeFavorites().asSongs()
    }

    fun search(query: String): Flow<SearchResults> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return flowOf(SearchResults())
        val pattern = "%$trimmed%"
        return combine(
            songDao.searchSongs(pattern).asSongs(),
            songDao.searchAlbums(pattern).asGroups(CollectionType.ALBUM),
            songDao.searchArtists(pattern).asGroups(CollectionType.ARTIST),
        ) { songs, albums, artists -> SearchResults(trimmed, songs, albums, artists) }
    }

    suspend fun songsByIds(ids: List<Long>): List<Song> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val byId = HashMap<Long, SongEntity>(ids.size)
        ids.distinct().chunked(900).forEach { chunk ->
            songDao.getByIds(chunk).forEach { byId[it.id] = it }
        }
        ids.mapNotNull { byId[it]?.toSong() }
    }

    suspend fun toggleFavorite(songId: Long): Boolean = withContext(Dispatchers.IO) {
        if (statsDao.isFavorite(songId)) {
            statsDao.removeFavorite(songId)
            false
        } else {
            statsDao.addFavorite(FavoriteEntity(songId, System.currentTimeMillis()))
            true
        }
    }

    suspend fun recordPlay(songId: Long) = withContext(Dispatchers.IO) {
        statsDao.insertPlay(PlayHistoryEntity(songId = songId, playedAt = System.currentTimeMillis()))
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) { statsDao.clearHistory() }

    /**
     * Saves edited tags for [song] (or, with null, goes back to the file's own tags). The library
     * shows the edit at once; the file is not changed.
     */
    suspend fun editTags(song: Song, edit: TagEdit?) {
        if (edit == null) {
            tagEdits.remove(song.path)
            scan()
            return
        }
        tagEdits.set(song.path, edit)
        withContext(Dispatchers.IO) {
            songDao.getByIds(listOf(song.id)).firstOrNull()?.let { songDao.insertAll(listOf(tagEdits.apply(it))) }
        }
        // A full scan then rebuilds the row from the file plus the edit (album grouping included).
        scope.launch { scan() }
    }

    /** Hides [song] from the library (the file stays where it is). */
    suspend fun hideSong(song: Song) {
        hidden.hideSong(song.path)
        scan()
    }

    /** Hides every song in [folder] and its subfolders. */
    suspend fun hideFolder(folder: String) {
        hidden.hideFolder(folder)
        scan()
    }

    suspend fun showSong(path: String) {
        hidden.showSong(path)
        scan()
    }

    suspend fun showFolder(folder: String) {
        hidden.showFolder(folder)
        scan()
    }

    /** Full rescan; skips the database write when nothing changed. */
    suspend fun scan() = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            _scanState.update { it.copy(isScanning = true, error = null) }
            try {
                val media = scanner.scan()
                val existing = songDao.getAll()
                val folders = musicFolders.folders.value
                val fromFolders = if (folders.isEmpty()) emptyList() else folderScanner.scan(folders, existing)
                // A file both indexes know comes from the folder scan, which reads its tags properly.
                val folderPaths = fromFolders.mapTo(HashSet()) { it.path.lowercase() }
                // Other apps' data saved under an audio name (backups and the like) is not music.
                val music = media.filterNot { LibraryFilter.isNotAudio(it.path, it.sizeBytes, it.durationMs) }
                val scanned = (music.filterNot { it.path.lowercase() in folderPaths } + fromFolders)
                    .filterNot { hidden.isHidden(it.path, it.folder) }
                    .map(tagEdits::apply)
                if (scanned.size != existing.size || scanned.toSet() != existing.toSet()) {
                    db.withTransaction {
                        songDao.deleteAll()
                        songDao.insertAll(scanned)
                    }
                }
                _scanState.value = ScanState(
                    isScanning = false,
                    lastScanCount = scanned.size,
                    lastScanAt = System.currentTimeMillis(),
                )
            } catch (e: SecurityException) {
                _scanState.update { it.copy(isScanning = false, error = "Permission to read audio files was denied.") }
            } catch (e: Exception) {
                Log.e(TAG, "Library scan failed", e)
                _scanState.update { it.copy(isScanning = false, error = e.message ?: "Scan failed") }
            }
        }
    }

    /** Scans once and then rescans automatically when MediaStore reports changes. */
    fun startWatching() {
        if (observer != null) return
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = scheduleRescan()
        }
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, obs)
        observer = obs
        scope.launch { scan() }
    }

    private fun scheduleRescan() {
        rescanJob?.cancel()
        rescanJob = scope.launch {
            delay(2_000)
            scan()
        }
    }

    private fun Flow<List<SongEntity>>.asSongs(): Flow<List<Song>> = map { list -> list.map { it.toSong() } }

    private fun Flow<List<GroupRow>>.asGroups(type: CollectionType): Flow<List<MusicGroup>> =
        map { rows -> rows.map { it.toGroup(type) } }

    private companion object {
        const val TAG = "LibraryRepository"
    }
}
