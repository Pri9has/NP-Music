package com.resono.player.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SongEntity::class,
        FavoriteEntity::class,
        PlayHistoryEntity::class,
        PlaylistEntity::class,
        PlaylistEntryEntity::class,
        EqPresetEntity::class,
        LyricsEntity::class,
        CustomArtworkEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun statsDao(): StatsDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun eqPresetDao(): EqPresetDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun customArtworkDao(): CustomArtworkDao

    companion object {
        /** v2 adds saved lyrics. Existing playlists, favourites and history are kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lyrics` (" +
                        "`songId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                        "`text` TEXT NOT NULL, `source` TEXT NOT NULL, `offsetMs` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`songId`))",
                )
            }
        }

        /** v3 adds custom artwork. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `custom_artwork` (" +
                        "`songId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                        "`version` INTEGER NOT NULL, `replaced` INTEGER NOT NULL, `cropLeft` REAL NOT NULL, " +
                        "`cropTop` REAL NOT NULL, `cropSize` REAL NOT NULL, PRIMARY KEY(`songId`))",
                )
            }
        }

        // When the schema changes, bump the version and add a Migration so user
        // playlists, favourites, history and lyrics survive app updates.
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "resono.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
