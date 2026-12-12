package com.resono.player.data.scanner

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Which app saved a file, as Android recorded it when the file was made (Android 10 and later).
 * Shown in Audio information and in the hidden-songs list, so it is plain where files that turn
 * up as music come from. Looked up on the phone only; nothing is sent anywhere.
 */
object FileOwner {

    /** [found]: Android knows the file. [packageName]: the app that saved it, if recorded. */
    data class Result(val found: Boolean, val packageName: String?)

    suspend fun forSong(context: Context, songId: Long): Result? {
        if (songId <= 0) return null // Songs from added folders aren't in Android's index.
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        return query(context, uri, null, null)
    }

    @Suppress("DEPRECATION") // The file path column is the only way to find a file by its path.
    suspend fun forPath(context: Context, path: String): Result? {
        // Hidden paths are kept in lower case; LIKE matches regardless of case.
        val pattern = path.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return query(context, MediaStore.Files.getContentUri("external"), "${MediaStore.MediaColumns.DATA} LIKE ? ESCAPE '\\'", arrayOf(pattern))
    }

    /** The app's name and package, "N Music" for this app, or just the package. */
    fun label(context: Context, packageName: String): String {
        if (packageName == context.packageName) return "N Music"
        val pm = context.packageManager
        val name = try {
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        return if (name.isNullOrBlank() || name == packageName) packageName else "$name ($packageName)"
    }

    private suspend fun query(context: Context, uri: android.net.Uri, selection: String?, args: Array<String>?): Result? =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
            runCatching {
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME), selection, args, null)?.use { c ->
                    if (c.moveToFirst()) Result(found = true, packageName = c.getString(0)?.takeIf { it.isNotBlank() }) else Result(false, null)
                }
            }.getOrNull()
        }
}
