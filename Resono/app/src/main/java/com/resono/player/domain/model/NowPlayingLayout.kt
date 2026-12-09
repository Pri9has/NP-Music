package com.resono.player.domain.model

import kotlin.math.max
import kotlin.math.min

/**
 * Where the cover and lyrics go in the cover + lyrics modes, in dp (pure maths,
 * unit-tested). [coverTop] and [coverSide] place the cover, [gap] separates it from
 * the lyrics, and [lyricsInset] is the bottom part of the lyrics area kept clear of
 * the current line (the controls sit there, or empty space when centred).
 */
data class CoverLyricsGeometry(
    val coverTop: Float,
    val coverSide: Float,
    val gap: Float,
    val lyricsInset: Float,
) {
    /** Linear blend towards [other]; t = 0 gives this, t = 1 gives [other]. */
    fun lerp(other: CoverLyricsGeometry, t: Float): CoverLyricsGeometry {
        val f = t.coerceIn(0f, 1f)
        fun mix(a: Float, b: Float) = a + (b - a) * f
        return CoverLyricsGeometry(
            coverTop = mix(coverTop, other.coverTop),
            coverSide = mix(coverSide, other.coverSide),
            gap = mix(gap, other.gap),
            lyricsInset = mix(lyricsInset, other.lyricsInset),
        )
    }
}

object NowPlayingLayout {
    /** Gap between cover and lyrics while the interface shows. */
    const val VISIBLE_GAP = 14f
    /** Gap between cover and lyrics in the centred (interface hidden) composition. */
    const val CENTERED_GAP = 24f

    /**
     * The immersive composition used while the interface is hidden: the cover
     * (slightly larger when there is room) and a lyrics window below it, centred
     * vertically in the whole screen, so the space above the cover equals the space
     * below the lyrics window.
     */
    fun centered(width: Float, fullHeight: Float): CoverLyricsGeometry {
        val side = max(0f, min(width, min(fullHeight * 0.42f, 320f)))
        val window = max(0f, min(fullHeight * 0.3f, 260f))
        val block = side + CENTERED_GAP + window
        val top = max(0f, (fullHeight - block) / 2f)
        return CoverLyricsGeometry(
            coverTop = top,
            coverSide = side,
            gap = CENTERED_GAP,
            lyricsInset = max(0f, fullHeight - (top + block)),
        )
    }
}
