package com.resono.player

import com.resono.player.domain.model.SongMatcher
import com.resono.player.domain.model.SongRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongMatcherTest {

    private fun ref(title: String, artist: String, duration: Long, path: String, album: String = "Album") =
        SongRef(title, artist, album, duration, path)

    private val library = listOf(
        1L to ref("Neon Skies", "Aurora Lane", 214_000, "/storage/emulated/0/Music/Aurora Lane/Neon Skies.flac"),
        2L to ref("Tidal Lights", "Low Tide", 198_500, "/storage/emulated/0/Music/Low Tide/Tidal Lights.mp3"),
        3L to ref("Intro", "Low Tide", 61_000, "/storage/emulated/0/Music/Low Tide/01 Intro.mp3"),
        4L to ref("Intro", "Low Tide", 95_000, "/storage/emulated/0/Music/Low Tide Live/01 Intro.mp3"),
        5L to ref("Track 07", "<unknown>", 180_000, "/storage/1A2B-3C4D/Recordings/voice_note_7.m4a"),
    )
    private val matcher = SongMatcher(library)

    @Test
    fun samePathMatches() {
        assertEquals(1L, matcher.find(ref("Neon Skies", "Aurora Lane", 214_000, "/storage/emulated/0/Music/Aurora Lane/Neon Skies.flac")))
    }

    @Test
    fun samePathOnAnotherVolumeOrPhoneMatches() {
        assertEquals(2L, matcher.find(ref("x", "y", 198_000, "/storage/emulated/10/Music/Low Tide/Tidal Lights.mp3")))
        assertEquals(2L, matcher.find(ref("x", "y", 0, "/sdcard/music/low tide/tidal lights.mp3")))
    }

    @Test
    fun titleAndArtistWithSimilarLengthMatchAfterFilesMoved() {
        assertEquals(1L, matcher.find(ref("neon  skies", "AURORA LANE", 215_500, "/storage/emulated/0/Download/ns.flac")))
    }

    @Test
    fun duplicatesTitlesPickTheClosestLength() {
        assertEquals(3L, matcher.find(ref("Intro", "Low Tide", 60_000, "/elsewhere/a.mp3")))
        assertEquals(4L, matcher.find(ref("Intro", "Low Tide", 96_000, "/elsewhere/b.mp3")))
    }

    @Test
    fun clearlyDifferentRecordingIsNotMatched() {
        assertNull(matcher.find(ref("Neon Skies", "Aurora Lane", 320_000, "/other/Neon Skies (Extended).flac")))
        assertNull(matcher.find(ref("Intro", "Low Tide", 140_000, "/elsewhere/c.mp3")))
    }

    @Test
    fun aSingleSongAcceptsASmallReEncodeDifference() {
        assertEquals(2L, matcher.find(ref("Tidal Lights", "Low Tide", 205_000, "/other/tidal.mp3")))
    }

    @Test
    fun fileNameAndLengthAreTheLastResort() {
        assertEquals(5L, matcher.find(ref("Voice note", "", 179_000, "/storage/emulated/0/Old/voice_note_7.m4a")))
    }

    @Test
    fun unknownSongsAreNotMatched() {
        assertNull(matcher.find(ref("Never Heard", "Nobody", 200_000, "/x/y.mp3")))
    }

    @Test
    fun relativePathStripsTheStorageRoot() {
        assertEquals("music/a/b.mp3", SongRef.relativePath("/storage/emulated/0/Music/A/b.mp3"))
        assertEquals("music/a/b.mp3", SongRef.relativePath("/storage/0123-4567/Music/A/b.mp3"))
        assertEquals("music/a/b.mp3", SongRef.relativePath("/sdcard/Music/A/b.mp3"))
    }
}
