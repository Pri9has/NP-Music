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
    version = 4,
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

        /** v4 adds songs from the user's music folders (APE, WavPack, DSD, AIFF), played by URI. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `songs` ADD COLUMN `contentUri` TEXT")
            }
        }

        // When the schema changes, bump the version and add a Migration so user
        // playlists, favourites, history and lyrics survive app updates.
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "resono.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
