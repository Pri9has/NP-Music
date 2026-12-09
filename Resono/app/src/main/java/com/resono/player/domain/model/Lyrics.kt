package com.resono.player.domain.model

/** One timed word inside a line (enhanced LRC `<mm:ss.xx>` tags). */
data class LyricWord(val startMs: Long, val text: String)

/** One lyric line. [startMs] is -1 for unsynced (plain) lyrics. */
data class LyricLine(
    val startMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val synced: Boolean,
) {
    val isEmpty: Boolean get() = lines.none { it.text.isNotBlank() }
    val hasWordTiming: Boolean get() = synced && lines.any { it.words.size > 1 }

    /** Index of the line playing at [positionMs], or -1 before the first line / for plain lyrics. */
    fun indexAt(positionMs: Long): Int {
        if (!synced || lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startMs <= positionMs) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    /** When line [index] ends: the next line's start, or a fixed tail for the last line. */
    fun endOf(index: Int): Long {
        val line = lines.getOrNull(index) ?: return 0L
        return lines.getOrNull(index + 1)?.startMs ?: (line.startMs + LAST_LINE_MS)
    }

    companion object {
        val EMPTY = ParsedLyrics(emptyList(), synced = false)
        const val LAST_LINE_MS = 5_000L
    }
}

/** A saved lyrics record for a song. */
data class SongLyrics(
    val songId: Long,
    val text: String,
    val source: String,
    /** Positive = show lyrics earlier, negative = later (per-song timing fix). */
    val offsetMs: Long,
    val parsed: ParsedLyrics,
)

/** A lyrics match offered by the online provider. */
data class LyricsCandidate(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val durationSec: Double,
    val syncedLyrics: String?,
    val plainLyrics: String?,
) {
    val isSynced: Boolean get() = !syncedLyrics.isNullOrBlank()
    val bestText: String? get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics?.takeIf { it.isNotBlank() }
}
