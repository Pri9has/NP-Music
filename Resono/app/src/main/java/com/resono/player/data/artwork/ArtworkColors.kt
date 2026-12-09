package com.resono.player.data.artwork

import android.content.Context
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Colours taken from a track's cover. Shared by the Now Playing screen and the home-screen widgets. */
object ArtworkColors {

    /**
     * The colour the Now Playing screen tints its Original background with: the cover's
     * vibrant swatch, else its dominant, else its muted swatch; null without artwork.
     */
    suspend fun coverTint(context: Context, artwork: Artwork): Int? {
        val request = ImageRequest.Builder(context)
            .data(artwork)
            .size(128)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
        return withContext(Dispatchers.Default) {
            val palette = Palette.from(result.drawable.toBitmap()).generate()
            (palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch)?.rgb
        }
    }
}
