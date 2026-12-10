package com.resono.player.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class ExternalUriRow(val id: Long, val contentUri: String)

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM songs")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM songs")
    suspend fun getAll(): List<SongEntity>

    /** Callers must chunk [ids] (SQLite variable limit is 999 on older Android). */
    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<SongEntity>

    @Query("SELECT id, path FROM songs")
    suspend fun getAllPaths(): List<SongPath>

    /** Songs from the user's music folders and where to play them from. */
    @Query("SELECT id, contentUri FROM songs WHERE contentUri IS NOT NULL")
    fun observeExternalUris(): Flow<List<ExternalUriRow>>

    @Query("DELETE FROM songs")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(songs: List<SongEntity>)

    @Query(
        "SELECT CAST(albumId AS TEXT) AS groupKey, album AS title, MAX(artist) AS subtitle, " +
            "COUNT(*) AS songCount, 1 AS albumCount, MIN(id) AS artSongId " +
            "FROM songs GROUP BY albumId ORDER BY album COLLATE NOCASE",
    )
    fun observeAlbums(): Flow<List<GroupRow>>

    @Query(
        "SELECT artist AS groupKey, artist AS title, NULL AS subtitle, COUNT(*) AS songCount, " +
            "COUNT(DISTINCT albumId) AS albumCount, MIN(id) AS artSongId " +
            "FROM songs GROUP BY artist ORDER BY artist COLLATE NOCASE",
    )
    fun observeArtists(): Flow<List<GroupRow>>

    @Query(
        "SELECT genre AS groupKey, genre AS title, NULL AS subtitle, COUNT(*) AS songCount, " +
            "COUNT(DISTINCT albumId) AS albumCount, MIN(id) AS artSongId " +
            "FROM songs WHERE genre IS NOT NULL AND genre != '' GROUP BY genre ORDER BY genre COLLATE NOCASE",
    )
    fun observeGenres(): Flow<List<GroupRow>>

    @Query(
        "SELECT composer AS groupKey, composer AS title, NULL AS subtitle, COUNT(*) AS songCount, " +
            "COUNT(DISTINCT albumId) AS albumCount, MIN(id) AS artSongId " +
            "FROM songs WHERE composer IS NOT NULL AND composer != '' GROUP BY composer ORDER BY composer COLLATE NOCASE",
    )
    fun observeComposers(): Flow<List<GroupRow>>

    @Query(
        "SELECT folder AS groupKey, folder AS title, NULL AS subtitle, COUNT(*) AS songCount, " +
            "COUNT(DISTINCT albumId) AS albumCount, MIN(id) AS artSongId " +
            "FROM songs GROUP BY folder ORDER BY folder COLLATE NOCASE",
    )
    fun observeFolders(): Flow<List<GroupRow>>

    @Query("SELECT * FROM songs WHERE albumId = :albumId ORDER BY discNumber, trackNumber, title COLLATE NOCASE")
    fun observeByAlbum(albumId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE artist = :artist ORDER BY album COLLATE NOCASE, discNumber, trackNumber")
    fun observeByArtist(artist: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE genre = :genre ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE, trackNumber")
    fun observeByGenre(genre: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE composer = :composer ORDER BY album COLLATE NOCASE, trackNumber")
    fun observeByComposer(composer: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE folder = :folder ORDER BY path COLLATE NOCASE")
    fun observeByFolder(folder: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs ORDER BY dateAdded DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int): Flow<List<SongEntity>>

    @Query(
        "SELECT * FROM songs WHERE title LIKE :pattern OR artist LIKE :pattern OR album LIKE :pattern " +
            "ORDER BY title COLLATE NOCASE LIMIT 300",
    )
    fun searchSongs(pattern: String): Flow<List<SongEntity>>

    @Query(
        "SELECT CAST(albumId AS TEXT) AS groupKey, album AS title, MAX(artist) AS subtitle, " +
            "COUNT(*) AS songCount, 1 AS albumCount, MIN(id) AS artSongId " +
            "FROM songs WHERE album LIKE :pattern GROUP BY albumId ORDER BY album COLLATE NOCASE LIMIT 50",
    )
    fun searchAlbums(pattern: String): Flow<List<GroupRow>>

    @Query(
        "SELECT artist AS groupKey, artist AS title, NULL AS subtitle, COUNT(*) AS songCount, " +
            "COUNT(DISTINCT albumId) AS albumCount, MIN(id) AS artSongId " +
            "FROM songs WHERE artist LIKE :pattern GROUP BY artist ORDER BY artist COLLATE NOCASE LIMIT 50",
    )
    fun searchArtists(pattern: String): Flow<List<GroupRow>>
}

@Dao
interface StatsDao {
    @Query("SELECT songId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Query("SELECT s.* FROM songs s INNER JOIN favorites f ON f.songId = s.id ORDER BY f.addedAt DESC")
    fun observeFavorites(): Flow<List<SongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun removeFavorite(songId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    suspend fun isFavorite(songId: Long): Boolean

    @Insert
    suspend fun insertPlay(play: PlayHistoryEntity)

    @Insert
    suspend fun insertPlays(plays: List<PlayHistoryEntity>)

    @Query("SELECT * FROM favorites")
    suspend fun getFavorites(): List<FavoriteEntity>

    @Query("SELECT * FROM play_history")
    suspend fun getHistory(): List<PlayHistoryEntity>

    @Query(
        "SELECT s.* FROM songs s INNER JOIN " +
            "(SELECT songId, MAX(playedAt) AS lastPlayed FROM play_history GROUP BY songId) h " +
            "ON h.songId = s.id ORDER BY h.lastPlayed DESC LIMIT :limit",
    )
    fun observeRecentlyPlayed(limit: Int): Flow<List<SongEntity>>

    @Query(
        "SELECT s.* FROM songs s INNER JOIN " +
            "(SELECT songId, COUNT(*) AS plays FROM play_history GROUP BY songId) h " +
            "ON h.songId = s.id ORDER BY h.plays DESC, s.title COLLATE NOCASE LIMIT :limit",
    )
    fun observeMostPlayed(limit: Int): Flow<List<SongEntity>>

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()
}

@Dao
interface PlaylistDao {
    @Query(
        "SELECT p.id AS id, p.name AS name, " +
            "(SELECT COUNT(*) FROM playlist_entries e WHERE e.playlistId = p.id) AS songCount, " +
            "(SELECT e2.songId FROM playlist_entries e2 WHERE e2.playlistId = p.id ORDER BY e2.position LIMIT 1) AS artSongId " +
            "FROM playlists p ORDER BY p.name COLLATE NOCASE",
    )
    fun observePlaylists(): Flow<List<PlaylistRow>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observePlaylist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylist(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists ORDER BY createdAt")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query(
        "SELECT s.*, e.id AS entryId, e.position AS position FROM playlist_entries e " +
            "INNER JOIN songs s ON s.id = e.songId WHERE e.playlistId = :playlistId ORDER BY e.position",
    )
    fun observeSongs(playlistId: Long): Flow<List<PlaylistSongRow>>

    @Query(
        "SELECT s.*, e.id AS entryId, e.position AS position FROM playlist_entries e " +
            "INNER JOIN songs s ON s.id = e.songId WHERE e.playlistId = :playlistId ORDER BY e.position",
    )
    suspend fun getSongs(playlistId: Long): List<PlaylistSongRow>

    @Query("SELECT * FROM playlist_entries WHERE playlistId = :playlistId ORDER BY position")
    suspend fun getEntries(playlistId: Long): List<PlaylistEntryEntity>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_entries WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert
    suspend fun insertEntries(entries: List<PlaylistEntryEntity>)

    @Update
    suspend fun updateEntries(entries: List<PlaylistEntryEntity>)

    @Query("UPDATE playlists SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE playlists SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :playlistId")
    suspend fun deleteEntriesOf(playlistId: Long)

    @Query("DELETE FROM playlist_entries WHERE id = :entryId")
    suspend fun deleteEntry(entryId: Long)
}

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM eq_presets ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<EqPresetEntity>>

    @Query("SELECT * FROM eq_presets ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<EqPresetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(preset: EqPresetEntity): Long

    @Query("DELETE FROM eq_presets WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    fun observe(songId: Long): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    suspend fun get(songId: Long): LyricsEntity?

    @Query("SELECT * FROM lyrics")
    suspend fun getAll(): List<LyricsEntity>

    @Query("SELECT * FROM lyrics WHERE title = :title COLLATE NOCASE AND artist = :artist COLLATE NOCASE ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findByMetadata(title: String, artist: String): LyricsEntity?

    @Upsert
    suspend fun upsert(lyrics: LyricsEntity)

    @Query("UPDATE lyrics SET offsetMs = :offsetMs, updatedAt = :now WHERE songId = :songId")
    suspend fun setOffset(songId: Long, offsetMs: Long, now: Long)

    @Query("DELETE FROM lyrics WHERE songId = :songId")
    suspend fun delete(songId: Long)
}

@Dao
interface CustomArtworkDao {
    @Query("SELECT * FROM custom_artwork")
    fun observeAll(): Flow<List<CustomArtworkEntity>>

    @Query("SELECT * FROM custom_artwork WHERE songId = :songId")
    suspend fun get(songId: Long): CustomArtworkEntity?

    @Query("SELECT * FROM custom_artwork")
    suspend fun getAll(): List<CustomArtworkEntity>

    @Query("SELECT * FROM custom_artwork WHERE title = :title COLLATE NOCASE AND artist = :artist COLLATE NOCASE ORDER BY version DESC LIMIT 1")
    suspend fun findByMetadata(title: String, artist: String): CustomArtworkEntity?

    @Upsert
    suspend fun upsert(entity: CustomArtworkEntity)

    @Query("DELETE FROM custom_artwork WHERE songId = :songId")
    suspend fun delete(songId: Long)
}
