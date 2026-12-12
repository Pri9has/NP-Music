package com.resono.player.data.scanner

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.resono.player.domain.model.Song
import com.resono.player.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Deletes a song's file from the phone. On Android 10 and later Android itself asks the user to
 * confirm (N Music may only delete other apps' files that way); on Android 9 and older it needs
 * the storage permission first. The user always confirms in N Music before this starts.
 */
object SongFiles {

    sealed interface Step {
        /** Android asks the user; launch this and call [afterConfirm] when it returns OK. */
        class Confirm(val sender: IntentSender, internal val deleteAfter: Boolean) : Step
        /** Android 9 and older: ask for the storage permission, then start again. */
        data object NeedsPermission : Step
        data object Deleted : Step
        class Failed(val message: String) : Step
    }

    suspend fun start(context: Context, song: Song): Step = withContext(Dispatchers.IO) {
        val uri = mediaUri(context, song) ?: return@withContext deleteDocument(context, song)
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> askAndroid(context, song, uri)
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> deleteOnQ(context, uri)
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                Step.NeedsPermission
            else -> deleteLegacy(context, song, uri)
        }
    }

    /** Android 11 and later: Android shows its own "Allow N Music to delete…" and deletes it. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun askAndroid(context: Context, song: Song, uri: Uri): Step = try {
        Step.Confirm(MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender, deleteAfter = false)
    } catch (e: Exception) {
        deleteDocument(context, song)
    }

    /** Android 10: deleting another app's file asks the user once, then is tried again. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun deleteOnQ(context: Context, uri: Uri): Step = try {
        if (context.contentResolver.delete(uri, null, null) > 0) Step.Deleted else failed()
    } catch (e: RecoverableSecurityException) {
        Step.Confirm(e.userAction.actionIntent.intentSender, deleteAfter = true)
    } catch (e: Exception) {
        failed()
    }

    /** After the user agreed in Android's dialog. */
    suspend fun afterConfirm(context: Context, song: Song, step: Step.Confirm): Step = withContext(Dispatchers.IO) {
        if (!step.deleteAfter) return@withContext Step.Deleted // Android deleted it itself.
        val uri = mediaUri(context, song) ?: return@withContext failed()
        try {
            if (context.contentResolver.delete(uri, null, null) > 0) Step.Deleted else failed()
        } catch (e: Exception) {
            failed()
        }
    }

    /** The song in Android's media index: by its id, or (for songs from added folders) by its path. */
    private fun mediaUri(context: Context, song: Song): Uri? {
        if (song.id > 0) return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id)
        @Suppress("DEPRECATION")
        val id = runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DATA} = ?",
                arrayOf(song.path),
                null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull() ?: return null
        return ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)
    }

    /** Android 9 and older, with the storage permission. */
    private fun deleteLegacy(context: Context, song: Song, uri: Uri): Step {
        val file = File(song.path)
        val removed = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
        runCatching { context.contentResolver.delete(uri, null, null) }
        return if (removed) Step.Deleted else failed()
    }

    /** A song from an added folder that Android doesn't index: through the folder's access. */
    private fun deleteDocument(context: Context, song: Song): Step {
        val document = song.contentUri?.let(Uri::parse)?.takeIf { DocumentsContract.isDocumentUri(context, it) }
            ?: return failed()
        return try {
            if (DocumentsContract.deleteDocument(context.contentResolver, document)) Step.Deleted else failed()
        } catch (e: Exception) {
            Step.Failed(t("N Music can only read that folder, so it can't delete this file. Delete it with your Files app."))
        }
    }

    private fun failed() = Step.Failed(t("Couldn't delete the file"))
}
