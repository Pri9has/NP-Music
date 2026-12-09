package com.resono.player

import com.resono.player.data.playlist.PlaylistFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistFilesTest {

    private val library = listOf(
        1L to "/storage/emulated/0/Music/Artist/Album/01 Intro.flac",
        2L to "/storage/emulated/0/Music/Artist/Album/02 Song.flac",
        3L to "/storage/emulated/0/Music/Other/02 Song.flac",
        4L to "/storage/emulated/0/Download/track.mp3",
    )

    @Test
    fun parsesExtendedM3uWithTitles() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:215,Artist - Intro\n/storage/emulated/0/Music/Artist/Album/01 Intro.flac\n\n# comment\nfile:///storage/emulated/0/Download/track.mp3\n"
        val entries = PlaylistFiles.parse(text, "mix.m3u8")
        assertEquals(2, entries.size)
        assertEquals("Artist - Intro", entries[0].title)
        assertEquals("/storage/emulated/0/Download/track.mp3", entries[1].location)
    }

    @Test
    fun parsesPlsInNumericOrder() {
        val text = "[playlist]\nFile2=/b.mp3\nTitle2=B\nFile1=/a.mp3\nNumberOfEntries=2\nVersion=2\n"
        val entries = PlaylistFiles.parse(text, "x.pls")
        assertEquals(listOf("/a.mp3", "/b.mp3"), entries.map { it.location })
        assertEquals("B", entries[1].title)
    }

    @Test
    fun parsesWplAndDecodesEntities() {
        val text = """<?wpl version="1.0"?><smil><body><seq><media src="C:\Music\Rock &amp; Roll\a.mp3"/></seq></body></smil>"""
        val entries = PlaylistFiles.parse(text, "list.wpl")
        assertEquals("C:/Music/Rock & Roll/a.mp3", entries.single().location)
    }

    @Test
    fun matchesByExactPathThenBySuffix() {
        val entries = listOf(
            PlaylistFiles.Entry("/storage/emulated/0/Music/Artist/Album/01 Intro.flac"),
            PlaylistFiles.Entry("D:/Music/Other/02 Song.flac"),
            PlaylistFiles.Entry("Album/02 Song.flac"),
            PlaylistFiles.Entry("/nowhere/missing.ogg"),
        )
        val ids = PlaylistFiles.match(entries, library)
        assertEquals(1L, ids[0])
        assertEquals(3L, ids[1])
        assertEquals(2L, ids[2])
        assertNull(ids[3])
    }

    @Test
    fun writesExtendedM3u() {
        val text = PlaylistFiles.writeM3u(listOf(PlaylistFiles.ExportTrack("/m/a.flac", "Title", "Artist", 61_500)))
        assertTrue(text.startsWith("#EXTM3U\n"))
        assertTrue(text.contains("#EXTINF:61,Artist - Title\n/m/a.flac\n"))
    }
}
