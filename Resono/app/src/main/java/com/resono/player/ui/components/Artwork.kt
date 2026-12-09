package com.resono.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.resono.player.data.artwork.Artwork
import com.resono.player.data.artwork.PlaylistCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** songId → custom artwork version, provided at the app root so every cover updates when one is edited. */
val LocalArtworkVersions = compositionLocalOf<Map<Long, Long>> { emptyMap() }

/** The image request model for [songId], including its custom artwork version. */
@Composable
fun artworkModel(songId: Long): Artwork = Artwork(songId, LocalArtworkVersions.current[songId] ?: 0L)

/**
 * Cover art for a track. The whole image is always shown: it is scaled to fit
 * (never cropped, stretched or distorted), so portrait and landscape covers get
 * neutral bars instead of losing their edges. A placeholder shows until it loads.
 */
@Composable
fun ArtworkImage(
    songId: Long?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    placeholderIconSize: Dp = 24.dp,
) {
    CoverImage(songId?.takeIf { it >= 0 }?.let { artworkModel(it) }, modifier, shape, placeholderIconSize)
}

/** playlistId → custom cover version, provided at the app root so playlist covers update when edited. */
val LocalPlaylistCoverVersions = compositionLocalOf<Map<Long, Long>> { emptyMap() }

/**
 * A playlist's cover: its custom cover if the user made one, otherwise the artwork
 * of [fallbackSongId] (its first song), as playlists always showed.
 */
@Composable
fun PlaylistCoverImage(
    playlistId: Long,
    fallbackSongId: Long?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    placeholderIconSize: Dp = 24.dp,
) {
    val version = LocalPlaylistCoverVersions.current[playlistId] ?: 0L
    if (version > 0L) {
        CoverImage(PlaylistCover(playlistId, version), modifier, shape, placeholderIconSize)
    } else {
        ArtworkImage(fallbackSongId, modifier, shape, placeholderIconSize)
    }
}

/**
 * Shows a cover image model (song artwork or playlist cover). The whole image is
 * always shown: scaled to fit, never cropped, stretched or distorted. A placeholder
 * shows until it loads.
 */
@Composable
fun CoverImage(
    model: Any?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    placeholderIconSize: Dp = 24.dp,
) {
    val scheme = MaterialTheme.colorScheme
    var loaded by remember(model) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (loaded) {
                    SolidColor(scheme.surfaceVariant)
                } else {
                    Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.primary.copy(alpha = 0.22f)))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(placeholderIconSize),
            )
        }
        if (model != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(model)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { loaded = it is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Dominant colour of a track's artwork, used to tint the Now Playing background. */
@Composable
fun rememberArtworkColor(songId: Long?, fallback: Color): Color {
    val context = LocalContext.current
    val model = songId?.takeIf { it >= 0 }?.let { artworkModel(it) }
    var color by remember(model) { mutableStateOf<Color?>(null) }
    LaunchedEffect(model) {
        if (model == null) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(model)
            .size(128)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request)
        if (result is SuccessResult) {
            color = withContext(Dispatchers.Default) {
                val palette = Palette.from(result.drawable.toBitmap()).generate()
                val swatch = palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch
                swatch?.let { Color(it.rgb) }
            }
        }
    }
    return color ?: fallback
}

/**
 * A few harmonious colours from a track's artwork (vibrant first), for decoration
 * that should match the cover. Empty until loaded or when there is no artwork.
 */
@Composable
fun rememberArtworkPalette(songId: Long?): List<Color> {
    val context = LocalContext.current
    val model = songId?.takeIf { it >= 0 }?.let { artworkModel(it) }
    var colors by remember(model) { mutableStateOf<List<Color>>(emptyList()) }
    LaunchedEffect(model) {
        if (model == null) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(model)
            .size(128)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request)
        if (result is SuccessResult) {
            colors = withContext(Dispatchers.Default) {
                val palette = Palette.from(result.drawable.toBitmap()).generate()
                listOfNotNull(
                    palette.vibrantSwatch,
                    palette.lightVibrantSwatch,
                    palette.mutedSwatch,
                    palette.darkVibrantSwatch,
                    palette.dominantSwatch,
                ).map { Color(it.rgb) }.distinct()
            }
        }
    }
    return colors
}
