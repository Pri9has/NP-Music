package com.resono.player.data.tags

/** Edited tags of one song. Blank text means "no value". Pure, so it is unit-tested. */
data class TagEdit(
    val title: String,
    val artist: String,
    val album: String,
    val genre: String = "",
    val composer: String = "",
    val year: Int = 0,
    val track: Int = 0,
) {
    /** The edit with surrounding spaces removed and numbers kept in range. */
    fun cleaned(): TagEdit = TagEdit(
        title = title.trim(),
        artist = artist.trim(),
        album = album.trim(),
        genre = genre.trim(),
        composer = composer.trim(),
        year = year.takeIf { it in 1..9999 } ?: 0,
        track = track.takeIf { it in 1..999 } ?: 0,
    )

    /** A title is required; everything else may be empty. */
    val isValid: Boolean get() = title.isNotBlank()
}

object TagMath {
    /**
     * The album id for songs whose album name was edited. Songs given the same album name in
     * the same folder group together; the id is negative so it never meets one of Android's.
     */
    fun albumIdFor(album: String, folder: String): Long {
        var hash = -0x340d631b7bdddcdbL // FNV-1a 64-bit offset basis
        for (ch in album.trim().lowercase() + "\u0000" + folder.trim().trimEnd('/').lowercase()) {
            hash = hash xor ch.code.toLong()
            hash *= 0x100000001b3L
        }
        return -((hash and Long.MAX_VALUE) % 1_000_000_000_000_000L) - 1
    }

    /** Parses a number field ("7", " 2019 ", "3/12"); 0 when empty or not a number. */
    fun number(text: String): Int = text.trim().takeWhile { it.isDigit() }.take(4).toIntOrNull() ?: 0
}
