package com.resono.player.domain.model

import kotlin.math.abs

/**
 * A song as a backup refers to it: enough to find the same music file again on another
 * phone, or after MediaStore gives it a new id.
 */
data class SongRef(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val path: String,
) {
    companion object {
        private val storageRoot = Regex("""^/(?:storage/emulated/\d+|storage/[^/]+|sdcard|mnt/sdcard|mnt/media_rw/[^/]+)/""", RegexOption.IGNORE_CASE)

        /** The path inside its storage volume ("Music/Album/01.flac"), lower case, for comparing across phones. */
        fun relativePath(path: String): String = path.trim().replace('\\', '/').replaceFirst(storageRoot, "").lowercase()

        fun fileName(path: String): String = path.trim().replace('\\', '/').substringAfterLast('/').lowercase()

        /** Lower case with collapsed spaces; "<unknown>" (MediaStore's placeholder) counts as empty. */
        fun normalize(text: String): String {
            val t = text.trim().lowercase().replace(Regex("""\s+"""), " ")
            return if (t == "<unknown>" || t == "unknown artist") "" else t
        }
    }
}

/**
 * Finds songs from a backup in the current library (pure Kotlin, unit-tested). In order:
 * the same path, the same path on another storage volume or phone, the same title and
 * artist with nearly the same length, and finally the same file name and length.
 * A song is never matched to a recording of clearly different length.
 */
class SongMatcher(library: List<Pair<Long, SongRef>>) {
    private val byPath = library.groupBy({ it.second.path }, { it.first })
    private val byRelative = library.groupBy({ SongRef.relativePath(it.second.path) }, { it })
    private val byTitleArtist = library.groupBy({ key(it.second) }, { it })
    private val byFileName = library.groupBy({ SongRef.fileName(it.second.path) }, { it })

    private fun key(ref: SongRef) = SongRef.normalize(ref.title) + "\u0000" + SongRef.normalize(ref.artist)

    fun find(ref: SongRef): Long? {
        byPath[ref.path]?.singleOrNull()?.let { return it }
        if (ref.path.isNotBlank()) {
            byRelative[SongRef.relativePath(ref.path)]?.let { candidates -> closest(ref, candidates, CLOSE_MS)?.let { return it } }
        }
        if (SongRef.normalize(ref.title).isNotEmpty()) {
            val candidates = byTitleArtist[key(ref)].orEmpty()
            closest(ref, candidates, CLOSE_MS)?.let { return it }
            // One song with that title and artist: accept a small re-encode difference.
            candidates.singleOrNull()?.let { (id, song) -> if (lengthsAgree(ref, song, LOOSE_MS)) return id }
        }
        if (ref.path.isNotBlank()) {
            byFileName[SongRef.fileName(ref.path)]?.let { candidates ->
                if (ref.durationMs > 0) closest(ref, candidates, CLOSE_MS)?.let { return it }
            }
        }
        return null
    }

    /** The candidate whose length is nearest to [ref]'s, if within [toleranceMs] (any, when lengths are unknown). */
    private fun closest(ref: SongRef, candidates: List<Pair<Long, SongRef>>, toleranceMs: Long): Long? {
        if (candidates.isEmpty()) return null
        if (ref.durationMs <= 0) return candidates.singleOrNull()?.first
        return candidates
            .filter { lengthsAgree(ref, it.second, toleranceMs) }
            .minByOrNull { if (it.second.durationMs <= 0) Long.MAX_VALUE else abs(it.second.durationMs - ref.durationMs) }
            ?.first
    }

    private fun lengthsAgree(a: SongRef, b: SongRef, toleranceMs: Long): Boolean =
        a.durationMs <= 0 || b.durationMs <= 0 || abs(a.durationMs - b.durationMs) <= toleranceMs

    private companion object {
        const val CLOSE_MS = 3_000L
        const val LOOSE_MS = 10_000L
    }
}
