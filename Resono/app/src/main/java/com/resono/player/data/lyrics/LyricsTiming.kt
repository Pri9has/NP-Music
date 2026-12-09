package com.resono.player.data.lyrics

import com.resono.player.domain.model.LyricLine

/** Pure timing maths used by the lyrics display styles (unit-tested). */
object LyricsTiming {
    /** Characters of [line] the Typewriter style has typed at [pos]. */
    fun typedCount(line: LyricLine, lineEndMs: Long, pos: Long, animationSpeed: Float): Int {
        val text = line.text
        val revealed: Int = if (line.words.size > 1) {
            var count = 0
            var chars = 0
            for ((i, word) in line.words.withIndex()) {
                val start = word.startMs
                val end = line.words.getOrNull(i + 1)?.startMs ?: lineEndMs
                val len = word.text.length
                count = when {
                    pos >= end -> chars + len
                    pos >= start -> chars + (len * (pos - start) / (end - start).coerceAtLeast(1)).toInt()
                    else -> count
                }
                if (pos < end) break
                chars += len
            }
            count
        } else {
            val total = (text.length * 45L / animationSpeed.coerceIn(0.25f, 4f)).toLong()
                .coerceAtMost(((lineEndMs - line.startMs) * 0.7f).toLong().coerceAtLeast(200L))
            (text.length * (pos - line.startMs) / total.coerceAtLeast(1)).toInt()
        }.coerceIn(0, text.length)
        return revealed
    }
}
