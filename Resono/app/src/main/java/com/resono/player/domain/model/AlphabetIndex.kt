package com.resono.player.domain.model

import java.text.Normalizer

/** One entry of the A–Z rail: its label and the first list position it jumps to (−1 when no song starts with it). */
data class AlphabetSection(val label: String, val firstIndex: Int) {
    val enabled: Boolean get() = firstIndex >= 0
}

/**
 * The dictionary-style index for a sorted song list (pure Kotlin, unit-tested).
 * Sections are `#` (digits and symbols), A–Z, and `অ` when the list has titles
 * in Bengali. Built in one pass over the list, so it stays cheap for libraries of
 * many thousands of songs, and it follows the list's real order (ascending or
 * descending), so jumping and highlighting always agree with what is on screen.
 */
class AlphabetIndex private constructor(
    val sections: List<AlphabetSection>,
    private val sectionOfItem: IntArray,
) {
    val size: Int get() = sectionOfItem.size

    /** Index into [sections] of the section the item at [position] belongs to (−1 for an empty list). */
    fun sectionAt(position: Int): Int {
        if (sectionOfItem.isEmpty()) return -1
        return sectionOfItem[position.coerceIn(0, sectionOfItem.lastIndex)]
    }

    /** Label of the item at [position], or null for an empty list. */
    fun labelAt(position: Int): String? = sectionAt(position).takeIf { it >= 0 }?.let { sections[it].label }

    /** Where to jump for the section at [sectionIndex]; null when no song starts with it. */
    fun targetFor(sectionIndex: Int): Int? = sections.getOrNull(sectionIndex)?.firstIndex?.takeIf { it >= 0 }

    companion object {
        const val SYMBOLS = "#"
        const val BENGALI = "অ"
        private val LETTERS = ('A'..'Z').map { it.toString() }

        /** The section label for a sort key: its first letter without accents, `অ` for Bengali, otherwise `#`. */
        fun labelFor(key: String): String {
            val first = key.trimStart().firstOrNull() ?: return SYMBOLS
            // Fast path for plain ASCII, which most titles start with.
            if (first in 'A'..'Z') return first.toString()
            if (first in 'a'..'z') return first.uppercaseChar().toString()
            if (first.code < 128) return SYMBOLS
            if (first in 'ঀ'..'৿') return BENGALI
            val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).firstOrNull() ?: return SYMBOLS
            val upper = base.uppercaseChar()
            return if (upper in 'A'..'Z') upper.toString() else SYMBOLS
        }

        fun build(keys: List<String>): AlphabetIndex {
            val labels = Array(keys.size) { labelFor(keys[it]) }
            val hasBengali = labels.any { it == BENGALI }
            val order = buildList {
                add(SYMBOLS)
                addAll(LETTERS)
                if (hasBengali) add(BENGALI)
            }
            val positionOf = order.withIndex().associate { (i, label) -> label to i }
            val first = IntArray(order.size) { -1 }
            val sectionOfItem = IntArray(keys.size)
            labels.forEachIndexed { i, label ->
                val s = positionOf.getValue(label)
                sectionOfItem[i] = s
                if (first[s] < 0) first[s] = i
            }
            return AlphabetIndex(order.mapIndexed { i, label -> AlphabetSection(label, first[i]) }, sectionOfItem)
        }
    }
}

/** Position ↔ fraction maths for the fast-scroll bar (pure Kotlin, unit-tested). */
object FastScrollMath {
    /**
     * How far through the list the view is, 0–1. [firstIndex] and [firstOffsetPx] describe
     * the first visible item, [itemSizePx] its height, [visibleCount] how many items fit.
     */
    fun fraction(firstIndex: Int, firstOffsetPx: Int, itemSizePx: Int, totalCount: Int, visibleCount: Int): Float {
        val scrollable = totalCount - visibleCount
        if (totalCount <= 0 || scrollable <= 0) return 0f
        val partial = if (itemSizePx > 0) firstOffsetPx.toFloat() / itemSizePx else 0f
        return ((firstIndex + partial) / scrollable).coerceIn(0f, 1f)
    }

    /** The first item to show for a thumb at [fraction]. */
    fun indexFor(fraction: Float, totalCount: Int, visibleCount: Int): Int {
        if (totalCount <= 0) return 0
        val scrollable = (totalCount - visibleCount).coerceAtLeast(0)
        return Math.round(fraction.coerceIn(0f, 1f) * scrollable).coerceIn(0, totalCount - 1)
    }

    /** The rail entry under a finger at [y] on a rail of [height] with [count] evenly spaced entries. */
    fun entryAt(y: Float, height: Float, count: Int): Int {
        if (count <= 0 || height <= 0f) return 0
        return (y / height * count).toInt().coerceIn(0, count - 1)
    }
}
