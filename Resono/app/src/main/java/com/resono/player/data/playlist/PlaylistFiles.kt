package com.resono.player.data.playlist

/**
 * Pure parsing/writing for playlist files, kept free of Android types so it can
 * be unit-tested on the JVM. Supports M3U/M3U8, PLS and WPL.
 */
object PlaylistFiles {

    data class Entry(val location: String, val title: String? = null)

    data class ExportTrack(val path: String, val title: String, val artist: String, val durationMs: Long)

    fun parse(content: String, fileName: String): List<Entry> {
        val lower = fileName.lowercase()
        val text = content.removePrefix("﻿")
        return when {
            lower.endsWith(".pls") || text.trimStart().startsWith("[playlist]", ignoreCase = true) -> parsePls(text)
            lower.endsWith(".wpl") || text.contains("<smil", ignoreCase = true) -> parseWpl(text)
            else -> parseM3u(text)
        }
    }

    private fun parseM3u(text: String): List<Entry> {
        val entries = ArrayList<Entry>()
        var pendingTitle: String? = null
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) ->
                    pendingTitle = line.substringAfter(',', "").trim().ifEmpty { null }
                line.startsWith("#") -> Unit
                else -> {
                    entries += Entry(normalize(line), pendingTitle)
                    pendingTitle = null
                }
            }
        }
        return entries
    }

    private fun parsePls(text: String): List<Entry> {
        val files = sortedMapOf<Int, String>()
        val titles = HashMap<Int, String>()
        val fileRegex = Regex("""^File(\d+)\s*=\s*(.+)$""", RegexOption.IGNORE_CASE)
        val titleRegex = Regex("""^Title(\d+)\s*=\s*(.+)$""", RegexOption.IGNORE_CASE)
        text.lineSequence().map { it.trim() }.forEach { line ->
            fileRegex.find(line)?.let { files[it.groupValues[1].toInt()] = it.groupValues[2].trim() }
            titleRegex.find(line)?.let { titles[it.groupValues[1].toInt()] = it.groupValues[2].trim() }
        }
        return files.map { (index, location) -> Entry(normalize(location), titles[index]) }
    }

    private fun parseWpl(text: String): List<Entry> {
        val mediaRegex = Regex("""<media\b[^>]*\bsrc\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
        return mediaRegex.findAll(text).map { Entry(normalize(decodeXml(it.groupValues[1]))) }.toList()
    }

    private fun normalize(location: String): String {
        var value = location.trim()
        if (value.startsWith("file://", ignoreCase = true)) {
            value = java.net.URLDecoder.decode(value.substring(7), "UTF-8")
        }
        return value.replace('\\', '/')
    }

    private fun decodeXml(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    /**
     * Matches playlist entries to library tracks: exact path first, then the
     * longest matching path suffix (handles playlists made on a PC or another
     * device), then the bare file name.
     */
    fun match(entries: List<Entry>, library: List<Pair<Long, String>>): List<Long?> {
        val byPath = HashMap<String, Long>()
        val byName = HashMap<String, MutableList<Pair<Long, String>>>()
        library.forEach { (id, path) ->
            val normalized = path.replace('\\', '/')
            byPath[normalized.lowercase()] = id
            byName.getOrPut(normalized.substringAfterLast('/').lowercase()) { mutableListOf() } += id to normalized.lowercase()
        }
        return entries.map { entry ->
            val location = entry.location.lowercase()
            byPath[location]?.let { return@map it }
            val candidates = byName[location.substringAfterLast('/')] ?: return@map null
            if (candidates.size == 1) return@map candidates.first().first
            candidates.maxByOrNull { (_, path) -> commonSuffixSegments(path, location) }?.first
        }
    }

    private fun commonSuffixSegments(a: String, b: String): Int {
        val sa = a.split('/').asReversed()
        val sb = b.split('/').asReversed()
        var count = 0
        while (count < sa.size && count < sb.size && sa[count] == sb[count]) count++
        return count
    }

    fun writeM3u(tracks: List<ExportTrack>): String = buildString {
        append("#EXTM3U\n")
        tracks.forEach { track ->
            append("#EXTINF:").append(track.durationMs / 1000).append(',')
                .append(track.artist).append(" - ").append(track.title).append('\n')
            append(track.path).append('\n')
        }
    }
}
