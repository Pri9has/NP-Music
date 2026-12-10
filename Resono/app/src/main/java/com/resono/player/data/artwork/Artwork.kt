package com.resono.player.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.Dimension
import com.resono.player.audio.formats.ChannelByteSource
import com.resono.player.audio.formats.ExtendedAudio
import com.resono.player.domain.model.ExternalTracks
import com.resono.player.domain.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Image request model for a track's cover. [version] is the custom artwork version
 * (0 = none); it is part of the cache key, so an edited cover replaces the old one
 * everywhere at once.
 */
data class Artwork(val songId: Long, val version: Long = 0L)

class ArtworkKeyer : Keyer<Artwork> {
    override fun key(data: Artwork, options: Options): String = "artwork:${data.songId}:${data.version}"
}

/**
 * Loads cover art for a track: the user's custom cover if there is one, otherwise
 * the MediaStore thumbnail on Android 10+, then the picture embedded in the file's
 * tags. Returns null when there is no art so the UI shows its placeholder.
 */
class ArtworkFetcher(
    private val context: Context,
    private val data: Artwork,
    private val options: Options,
    private val custom: CustomArtworkRepository,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val target = (options.size.width as? Dimension.Pixels)?.px?.coerceIn(64, 1600) ?: 720
        val bitmap = (if (data.version > 0) custom.decodeImage(data.songId, target) else null)
            ?: OriginalArtwork.load(context, data.songId, target)
            ?: return@withContext null
        DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val context: Context, private val custom: () -> CustomArtworkRepository) : Fetcher.Factory<Artwork> {
        override fun create(data: Artwork, options: Options, imageLoader: ImageLoader): Fetcher =
            ArtworkFetcher(context.applicationContext, data, options, custom())
    }
}

/** The artwork that comes with the song (never modified by the app). */
object OriginalArtwork {

    /**
     * [preferEmbedded] reads the tag picture first, which is usually the highest
     * resolution (used by the crop editor); lists prefer the faster thumbnail.
     */
    fun load(context: Context, songId: Long, target: Int, preferEmbedded: Boolean = false): Bitmap? =
        if (songId < 0) {
            loadFromFolderFile(context, songId, target)
        } else if (preferEmbedded) {
            loadEmbedded(context, songId, target) ?: loadThumbnail(context, songId, target)
        } else {
            loadThumbnail(context, songId, target) ?: loadEmbedded(context, songId, target)
        }

    private fun loadThumbnail(context: Context, songId: Long, target: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            context.contentResolver.loadThumbnail(Song.songUri(songId), Size(target, target), null)
        } catch (e: Exception) {
            null
        }
    }

    /** Music-folder songs (APE, WavPack, DSD, AIFF): the cover in their APEv2 or ID3 tag. */
    private fun loadFromFolderFile(context: Context, songId: Long, target: Int): Bitmap? {
        val uri = ExternalTracks.uri(songId) ?: return null
        return try {
            val bytes = context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                java.io.FileInputStream(pfd.fileDescriptor).channel.use { ExtendedAudio.picture(ChannelByteSource(it)) }
            } ?: return null
            decodeSampled(bytes, target)
        } catch (e: Exception) {
            null
        }
    }

    private fun decodeSampled(bytes: ByteArray, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun loadEmbedded(context: Context, songId: Long, target: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Song.songUri(songId))
            val bytes = retriever.embeddedPicture ?: return null
            decodeSampled(bytes, target)
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Nothing useful to do if releasing fails.
            }
        }
    }
}
