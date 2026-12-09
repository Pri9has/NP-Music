package com.resono.player.data.lyrics

import com.resono.player.domain.model.LyricLine
import com.resono.player.domain.model.LyricWord
import com.resono.player.domain.model.ParsedLyrics
import java.util.Locale

/**
 * Parses LRC lyrics (plain JVM code, unit-tested):
 *  - line tags `[mm:ss.xx]`, several per line for repeated lines
 *  - enhanced word tags `<mm:ss.xx>` for word-level karaoke
 *  - `[offset:±ms]` (positive shows lyrics earlier, as in the LRC spec)
 *  - metadata tags such as `[ti:]`, `[ar:]` are skipped
 * Text without any time tags is returned as plain (unsynced) lyrics.
 */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val metaTag = Regex("""^\[([A-Za-z#]+):(.*)]$""")
    private val wordTag = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

    fun parse(text: String): ParsedLyrics {
        var offset = 0L
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<String>()

        text.removePrefix("\uFEFF").lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) {
                plain += ""
                return@forEach
            }
            metaTag.matchEntire(line)?.let { meta ->
                if (meta.groupValues[1].equals("offset", ignoreCase = true)) {
                    offset = meta.groupValues[2].trim().removePrefix("+").toLongOrNull() ?: 0L
                }
                return@forEach
            }
            var rest = line
            val times = ArrayList<Long>()
            while (true) {
                val m = timeTag.find(rest) ?: break
                if (m.range.first != 0) break
                times += toMs(m)
                rest = rest.substring(m.range.last + 1)
            }
            if (times.isEmpty()) {
                plain += line
                return@forEach
            }
            val (clean, words) = parseWords(rest, times.first())
            times.forEach { t ->
                val shift = t - times.first()
                timed += LyricLine(t, clean, words.map { it.copy(startMs = it.startMs + shift) })
            }
        }

        if (timed.isNotEmpty()) {
            val lines = timed
                .map { l ->
                    LyricLine(
                        startMs = (l.startMs - offset).coerceAtLeast(0),
                        text = l.text,
                        words = l.words.map { it.copy(startMs = (it.startMs - offset).coerceAtLeast(0)) },
                    )
                }
                .sortedBy { it.startMs }
            return ParsedLyrics(lines, synced = true)
        }
        val trimmed = plain.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        return ParsedLyrics(trimmed.map { LyricLine(-1, it) }, synced = false)
    }

    /** Splits `<t>word <t>word` into timed words; returns the clean line text too. */
    private fun parseWords(text: String, lineStart: Long): Pair<String, List<LyricWord>> {
        val matches = wordTag.findAll(text).toList()
        if (matches.isEmpty()) return text.trim() to emptyList()
        val words = ArrayList<LyricWord>()
        val before = text.substring(0, matches.first().range.first)
        if (before.isNotBlank()) words += LyricWord(lineStart, before)
        matches.forEachIndexed { i, m ->
            val end = matches.getOrNull(i + 1)?.range?.first ?: text.length
            val segment = text.substring(m.range.last + 1, end)
            if (segment.isNotEmpty()) words += LyricWord(toMs(m), segment)
        }
        val clean = words.joinToString("") { it.text }.trim()
        val trimmedWords = words.filter { it.text.isNotBlank() }
        return clean to trimmedWords
    }

    private fun toMs(m: MatchResult): Long {
        val minutes = m.groupValues[1].toLong()
        val seconds = m.groupValues[2].toLong()
        val frac = m.groupValues[3]
        val fracMs = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return minutes * 60_000 + seconds * 1_000 + fracMs
    }

    /** `[mm:ss.xx]` for a position, used by the editor's "insert time" tool. */
    fun formatTag(positionMs: Long): String {
        val ms = positionMs.coerceAtLeast(0)
        val minutes = ms / 60_000
        val seconds = (ms % 60_000) / 1_000
        val hundredths = (ms % 1_000) / 10
        return String.format(Locale.US, "[%02d:%02d.%02d]", minutes, seconds, hundredths)
    }

    /** Replaces (or adds) the leading time tag of a single line. */
    fun retag(line: String, positionMs: Long): String {
        var rest = line.trimStart()
        while (true) {
            val m = timeTag.find(rest) ?: break
            if (m.range.first != 0) break
            rest = rest.substring(m.range.last + 1)
        }
        return formatTag(positionMs) + rest
    }
}

/** Picks the right lyrics from provider search results using title, artist and duration. */
object LyricsMatcher {
    data class Scored<T>(val item: T, val score: Double, val confident: Boolean)

    private val brackets = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val feat = Regex("""\b(feat\.?|ft\.?|featuring)\b.*$""")
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")

    fun normalize(value: String): String = value.lowercase()
        .replace(brackets, " ")
        .replace(feat, " ")
        .replace(punctuation, " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    private fun similarity(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        return when {
            x.isEmpty() || y.isEmpty() -> 0.0
            x == y -> 1.0
            x.contains(y) || y.contains(x) -> 0.75
            else -> {
                val wx = x.split(' ').toSet()
                val wy = y.split(' ').toSet()
                wx.intersect(wy).size.toDouble() / maxOf(wx.size, wy.size) * 0.6
            }
        }
    }

    /**
     * Scores candidates; ones with a clearly different title or duration (>10 s off)
     * are dropped. "Confident" means title and artist match and duration is within 2 s.
     */
    fun <T> rank(
        candidates: List<T>,
        title: String,
        artist: String?,
        durationSec: Double?,
        titleOf: (T) -> String,
        artistOf: (T) -> String,
        durationOf: (T) -> Double,
        isSynced: (T) -> Boolean,
    ): List<Scored<T>> = candidates.mapNotNull { c ->
        val t = similarity(titleOf(c), title)
        if (t < 0.5) return@mapNotNull null
        val a = if (artist.isNullOrBlank() || artist.equals("Unknown artist", ignoreCase = true)) 0.5 else similarity(artistOf(c), artist)
        val diff = durationSec?.takeIf { it > 0 }?.let { kotlin.math.abs(durationOf(c) - it) }
        if (diff != null && diff > 10.0) return@mapNotNull null
        val d = diff?.let { 1.0 - it / 10.0 } ?: 0.5
        val score = t * 0.45 + a * 0.3 + d * 0.25 + if (isSynced(c)) 0.1 else 0.0
        val confident = t >= 1.0 && a >= 0.75 && (diff == null || diff <= 2.0)
        Scored(c, score, confident)
    }.sortedByDescending { it.score }
}
