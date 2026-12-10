package com.resono.player.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.resono.player.data.db.CustomArtworkDao
import com.resono.player.data.db.CustomArtworkEntity
import com.resono.player.data.repo.LibraryRepository
import com.resono.player.domain.model.CropEdit
import com.resono.player.domain.model.CropGeometry
import com.resono.player.domain.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** What the crop editor starts from. */
class ArtworkEditSource(
    val bitmap: Bitmap,
    /** True when [bitmap] is a replacement image the user picked earlier. */
    val replaced: Boolean,
    /** The edit saved last time (crop, rotation, perspective), if any. */
    val edit: CropEdit?,
)

/**
 * Custom covers chosen by the user (edited originals or replacement images). They
 * are stored in the app's private storage and linked to songs in the database; the
 * music file and its embedded artwork are never changed, so "Restore original"
 * simply removes the custom cover. The editor's settings are kept next to the image,
 * so editing again starts from the last crop.
 */
class CustomArtworkRepository(
    private val context: Context,
    private val dao: CustomArtworkDao,
    private val library: LibraryRepository,
    scope: CoroutineScope,
) {
    private val dir = File(context.filesDir, "artwork")

    /** songId → custom artwork version, for cache keys. Empty until the database is read. */
    val versions: StateFlow<Map<Long, Long>> = dao.observeAll()
        .map { list -> list.associate { it.songId to it.version } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun versionOf(songId: Long): Long = versions.value[songId] ?: 0L

    private fun imageFile(songId: Long) = File(dir, "$songId.jpg")
    private fun sourceFile(songId: Long) = File(dir, "$songId-source.jpg")
    private fun editFile(songId: Long) = File(dir, "$songId-edit.txt")

    suspend fun get(songId: Long): CustomArtworkEntity? = withContext(Dispatchers.IO) { dao.get(songId) }

    /** The custom cover, decoded to about [target] pixels, or null if there is none. */
    suspend fun decodeImage(songId: Long, target: Int): Bitmap? = withContext(Dispatchers.IO) {
        ImageFiles.decodeFileSampled(imageFile(songId), target)
    }

    /** The cover as the app shows it (custom if set, otherwise the original), for use as a source image. */
    suspend fun loadDisplayedArtwork(songId: Long, maxPx: Int = SOURCE_MAX_PX): Bitmap? = withContext(Dispatchers.IO) {
        val custom = if (versionOf(songId) > 0) ImageFiles.decodeFileSampled(imageFile(songId), maxPx) else null
        (custom ?: OriginalArtwork.load(context, songId, maxPx, preferEmbedded = true))?.let { ImageFiles.software(it) }
    }

    /** The image to edit: the replacement picked earlier, otherwise the original artwork, with the last edit. */
    suspend fun loadEditSource(songId: Long): ArtworkEditSource? = withContext(Dispatchers.IO) {
        val entity = dao.get(songId)
        val replacedSource = if (entity?.replaced == true) ImageFiles.decodeFileSampled(sourceFile(songId), SOURCE_MAX_PX) else null
        val bitmap = replacedSource
            ?: OriginalArtwork.load(context, songId, SOURCE_MAX_PX, preferEmbedded = true)?.let { ImageFiles.software(it) }
            ?: return@withContext null
        val replaced = replacedSource != null
        // A saved edit belongs to the image it was made on, so it is reused only for that image.
        val edit = if (entity == null || entity.replaced != replaced) {
            null
        } else {
            ImageFiles.readEdit(editFile(songId))
                // Covers saved before 1.2 have only a square crop of the source.
                ?: CropGeometry.fromLegacySquare(entity.cropLeft, entity.cropTop, entity.cropSize, bitmap.width, bitmap.height)
        }
        ArtworkEditSource(bitmap, replaced, edit)
    }

    /** Loads a picked gallery image, upright and at most [SOURCE_MAX_PX] on its longer side. */
    suspend fun loadPickedImage(uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        ImageFiles.decodeUri(context, uri, SOURCE_MAX_PX) ?: throw IOException("That image couldn't be opened")
    }

    /**
     * Saves an edited cover for [song]: [source] is what was edited and [edit] how.
     * [replacement] says whether [source] is a picked image (kept so it can be edited
     * again later); [newSource] is false when it is the same replacement as before.
     */
    suspend fun saveEdited(song: Song, source: Bitmap, edit: CropEdit, replacement: Boolean, newSource: Boolean) =
        withContext(Dispatchers.Default) {
            val output = CropRenderer.render(source, edit, IMAGE_MAX_PX)
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                ImageFiles.writeJpeg(output, imageFile(song.id), 92)
                when {
                    replacement && newSource -> ImageFiles.writeJpeg(source, sourceFile(song.id), 90)
                    !replacement -> sourceFile(song.id).delete()
                }
                ImageFiles.writeText(edit.encode(), editFile(song.id))
                dao.upsert(
                    CustomArtworkEntity(
                        songId = song.id,
                        title = song.title,
                        artist = song.artist,
                        version = System.currentTimeMillis(),
                        replaced = replacement,
                        // The full edit lives in the edit file; these keep the old square-crop columns filled.
                        cropLeft = 0f,
                        cropTop = 0f,
                        cropSize = 1f,
                    ),
                )
            }
        }

    /**
     * Uses a downloaded cover ([bytes]) for every song in [songs], as a square crop of the
     * whole picture that can still be edited later.
     */
    suspend fun saveDownloaded(songs: List<Song>, bytes: ByteArray) = withContext(Dispatchers.Default) {
        val bitmap = ImageFiles.decodeBytes(bytes, SOURCE_MAX_PX) ?: throw IOException("That image couldn't be opened")
        val edit = com.resono.player.domain.model.CropGeometry.initialEdit(
            bitmap.width, bitmap.height, com.resono.player.domain.model.AspectPreset.SQUARE,
        )
        songs.forEach { saveEdited(it, bitmap, edit, replacement = true, newSource = true) }
    }

    /** Removes the custom cover; the original artwork shows again. */
    suspend fun restoreOriginal(songId: Long) = withContext(Dispatchers.IO) {
        dao.delete(songId)
        imageFile(songId).delete()
        sourceFile(songId).delete()
        editFile(songId).delete()
    }

    /**
     * If MediaStore re-indexed the file under a new id, moves its custom cover over.
     * Only done when the old id is gone from the library, so two different songs
     * with the same title and artist never share a cover.
     */
    suspend fun relinkIfMissing(song: Song) = withContext(Dispatchers.IO) {
        if (dao.get(song.id) != null) return@withContext
        val old = dao.findByMetadata(song.title, song.artist) ?: return@withContext
        if (old.songId == song.id || library.songsByIds(listOf(old.songId)).isNotEmpty()) return@withContext
        if (!imageFile(old.songId).exists()) return@withContext
        imageFile(old.songId).renameTo(imageFile(song.id))
        if (sourceFile(old.songId).exists()) sourceFile(old.songId).renameTo(sourceFile(song.id))
        if (editFile(old.songId).exists()) editFile(old.songId).renameTo(editFile(song.id))
        dao.delete(old.songId)
        dao.upsert(old.copy(songId = song.id, version = System.currentTimeMillis()))
    }

    /** A small JPEG of the custom cover for the media notification and lock screen. */
    suspend fun sessionArtwork(songId: Long): ByteArray? = withContext(Dispatchers.IO) {
        val bitmap = ImageFiles.decodeFileSampled(imageFile(songId), SESSION_PX) ?: return@withContext null
        ByteArrayOutputStream().use { out ->
            ImageFiles.scaleDown(bitmap, SESSION_PX).compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
    }

    /** The custom cover's files for a backup, by suffix (".jpg", "-source.jpg", "-edit.txt"). */
    fun exportFiles(songId: Long): Map<String, File> =
        if (!imageFile(songId).exists()) emptyMap() else mapOf(".jpg" to imageFile(songId), "-source.jpg" to sourceFile(songId), "-edit.txt" to editFile(songId)).filterValues { it.exists() }

    /** Puts a custom cover from a backup in place for [song]; [staged] uses the suffixes of [exportFiles]. */
    suspend fun importFiles(song: Song, replaced: Boolean, staged: Map<String, File>): Boolean = withContext(Dispatchers.IO) {
        val image = staged[".jpg"] ?: return@withContext false
        dir.mkdirs()
        image.copyTo(imageFile(song.id), overwrite = true)
        staged["-source.jpg"]?.copyTo(sourceFile(song.id), overwrite = true) ?: sourceFile(song.id).delete()
        staged["-edit.txt"]?.copyTo(editFile(song.id), overwrite = true) ?: editFile(song.id).delete()
        dao.upsert(
            CustomArtworkEntity(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                version = System.currentTimeMillis(),
                replaced = replaced && sourceFile(song.id).exists(),
                cropLeft = 0f,
                cropTop = 0f,
                cropSize = 1f,
            ),
        )
        true
    }

    companion object {
        private const val SOURCE_MAX_PX = 2048
        private const val IMAGE_MAX_PX = 1200
        private const val SESSION_PX = 512
    }
}
