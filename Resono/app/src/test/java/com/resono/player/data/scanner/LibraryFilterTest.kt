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
}
