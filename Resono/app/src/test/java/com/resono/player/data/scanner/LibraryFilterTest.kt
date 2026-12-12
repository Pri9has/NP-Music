package com.resono.player.data.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFilterTest {
    private fun hidden(path: String, songs: Set<String> = emptySet(), folders: Set<String> = emptySet()) =
        LibraryFilter.isHidden(path, path.substringBeforeLast('/'), songs.map(LibraryFilter::key).toSet(), folders.map(LibraryFilter::key).toSet())

    @Test
    fun hiddenSongsAndFoldersStayOut() {
        assertTrue(hidden("/storage/emulated/0/Recorder/AutoBackup.m4a", songs = setOf("/storage/emulated/0/Recorder/AutoBackup.m4a")))
        assertTrue(hidden("/storage/emulated/0/AppX/ManualBackup/a.ogg", folders = setOf("/storage/emulated/0/AppX")))
        assertTrue(hidden("/storage/emulated/0/AppX/ManualBackup/a.ogg", folders = setOf("/STORAGE/emulated/0/appx/ManualBackup/")))
        assertFalse(hidden("/storage/emulated/0/AppXtra/song.mp3", folders = setOf("/storage/emulated/0/AppX")))
        assertFalse(hidden("/storage/emulated/0/Music/Album/01 Song.flac"))
    }

    @Test
    fun appPrivateAndDotFoldersNeverCount() {
        assertTrue(hidden("/storage/emulated/0/Android/data/com.app/files/backup.mp3"))
        assertTrue(hidden("/storage/emulated/0/Android/obb/com.game/sound.ogg"))
        assertTrue(hidden("/storage/emulated/0/.thumbnails/x.mp3"))
        assertFalse(hidden("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/song.mp3"))
        assertFalse(hidden("/storage/emulated/0/Music/.hidden-name-file.mp3"))
    }

    @Test
    fun otherAppsDataUnderAnAudioNameIsNotMusic() {
        val dir = "/storage/emulated/0/Documents/XMusic/Backups/Playlist backup/"
        // 1 KB "WAV": a playlist backup, not sound.
        assertTrue(LibraryFilter.isNotAudio(dir + "AutoPlaylist_20261212_110659416.wav", 1_086, 0))
        // A larger one Android found no length in.
        assertTrue(LibraryFilter.isNotAudio(dir + "AutoBackup_20261212_110659416.wav", 48_000, 0))
        // Real songs stay.
        assertFalse(LibraryFilter.isNotAudio("/storage/emulated/0/Music/song.mp3", 4_200_000, 215_000))
        assertFalse(LibraryFilter.isNotAudio("/storage/emulated/0/Music/short.wav", 90_000, 1_000))
        // Formats Android can't measure keep a missing length.
        assertFalse(LibraryFilter.isNotAudio("/storage/emulated/0/Music/album.ape", 30_000_000, 0))
        assertFalse(LibraryFilter.isNotAudio("/storage/emulated/0/Music/track.dsf", 600_000, 0))
        // A big common file without a length is left alone (Android may not have measured it yet).
        assertFalse(LibraryFilter.isNotAudio("/storage/emulated/0/Music/new.flac", 25_000_000, 0))
        // Unknown size is not judged by size.
        assertFalse(LibraryFilter.isNotAudio("/storage/emulated/0/Music/x.mp3", 0, 180_000))
    }
}
