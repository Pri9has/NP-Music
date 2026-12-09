package com.resono.player.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.Dimension
import com.resono.player.domain.model.CropEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Image request model for a playlist's custom cover; [version] changes on every edit (cache key). */
data class PlaylistCover(val playlistId: Long, val version: Long)

class PlaylistCoverKeyer : Keyer<PlaylistCover> {
    override fun key(data: PlaylistCover, options: Options): String = "playlist-cover:${data.playlistId}:${data.version}"
}

class PlaylistCoverFetcher(
    private val context: Context,
    private val data: PlaylistCover,
    private val options: Options,
    private val covers: PlaylistCoverRepository,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val target = (options.size.width as? Dimension.Pixels)?.px?.coerceIn(64, 1600) ?: 720
        val bitmap = covers.decodeImage(data.playlistId, target) ?: return null
        return DrawableResult(BitmapDrawable(context.resources, bitmap), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory(private val context: Context, private val covers: () -> PlaylistCoverRepository) : Fetcher.Factory<PlaylistCover> {
        override fun create(data: PlaylistCover, options: Options, imageLoader: ImageLoader): Fetcher =
            PlaylistCoverFetcher(context.applicationContext, data, options, covers())
    }
}

/** What the playlist cover editor starts from. */
class PlaylistCoverSource(val bitmap: Bitmap, val edit: CropEdit?)

/**
 * Custom playlist covers, stored as files in the app's private storage: the finished
 * cover, the image it was made from (a gallery picture or a song's artwork) and the
 * editor's settings, so the cover can be re-cropped later. Playlists without one show
 * the artwork of their first song, as before. Survives restarts; removed with the playlist.
 */
class PlaylistCoverRepository(context: Context, scope: CoroutineScope) {
    private val dir = File(context.filesDir, "playlist_covers")
    private val _versions = MutableStateFlow<Map<Long, Long>>(emptyMap())

    /** playlistId → cover version (0/absent = no custom cover). */
    val versions: StateFlow<Map<Long, Long>> = _versions.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val found = dir.listFiles()
                ?.filter { it.name.endsWith(".jpg") && !it.name.contains('-') }
                ?.mapNotNull { f -> f.nameWithoutExtension.toLongOrNull()?.let { it to f.lastModified() } }
                ?.toMap()
                .orEmpty()
            _versions.update { found + it }
        }
    }

    private fun imageFile(id: Long) = File(dir, "$id.jpg")
    private fun sourceFile(id: Long) = File(dir, "$id-source.jpg")
    private fun editFile(id: Long) = File(dir, "$id-edit.txt")

    fun hasCover(id: Long): Boolean = (_versions.value[id] ?: 0L) > 0L

    suspend fun decodeImage(id: Long, target: Int): Bitmap? = withContext(Dispatchers.IO) {
        ImageFiles.decodeFileSampled(imageFile(id), target)
    }

    /** The image the current cover was made from, with its edit; null when there is no custom cover. */
    suspend fun loadEditSource(id: Long): PlaylistCoverSource? = withContext(Dispatchers.IO) {
        val bitmap = ImageFiles.decodeFileSampled(sourceFile(id), SOURCE_MAX_PX)
            ?: ImageFiles.decodeFileSampled(imageFile(id), SOURCE_MAX_PX)
            ?: return@withContext null
        val edit = if (sourceFile(id).exists()) ImageFiles.readEdit(editFile(id)) else null
        PlaylistCoverSource(bitmap, edit)
    }

    /** Saves the cover made from [source] with [edit]; [newSource] is false when re-cropping the same image. */
    suspend fun save(id: Long, source: Bitmap, edit: CropEdit, newSource: Boolean) = withContext(Dispatchers.Default) {
        val output = CropRenderer.render(source, edit, IMAGE_MAX_PX)
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            ImageFiles.writeJpeg(output, imageFile(id), 92)
            if (newSource || !sourceFile(id).exists()) ImageFiles.writeJpeg(ImageFiles.scaleDown(source, SOURCE_MAX_PX), sourceFile(id), 90)
            ImageFiles.writeText(edit.encode(), editFile(id))
            val version = System.currentTimeMillis()
            _versions.update { it + (id to version) }
        }
    }

    /** Removes the custom cover; the playlist shows its default artwork again. */
    suspend fun remove(id: Long) = withContext(Dispatchers.IO) {
        imageFile(id).delete()
        sourceFile(id).delete()
        editFile(id).delete()
        _versions.update { it - id }
    }

    /** The cover's files for a backup, by suffix (".jpg", "-source.jpg", "-edit.txt"); empty without a cover. */
    fun exportFiles(id: Long): Map<String, File> =
        if (!imageFile(id).exists()) emptyMap() else mapOf(".jpg" to imageFile(id), "-source.jpg" to sourceFile(id), "-edit.txt" to editFile(id)).filterValues { it.exists() }

    /** Puts a cover from a backup in place; [staged] uses the suffixes of [exportFiles]. */
    suspend fun importFiles(id: Long, staged: Map<String, File>): Boolean = withContext(Dispatchers.IO) {
        val image = staged[".jpg"] ?: return@withContext false
        dir.mkdirs()
        image.copyTo(imageFile(id), overwrite = true)
        staged["-source.jpg"]?.copyTo(sourceFile(id), overwrite = true) ?: sourceFile(id).delete()
        staged["-edit.txt"]?.copyTo(editFile(id), overwrite = true) ?: editFile(id).delete()
        _versions.update { it + (id to System.currentTimeMillis()) }
        true
    }

    companion object {
        private const val SOURCE_MAX_PX = 2048
        private const val IMAGE_MAX_PX = 1200
    }
}
