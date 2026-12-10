package com.resono.player.data.scanner

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Songs and folders the user hid from the library (for example another app's recordings or
 * backups that Android files as music). They are left out at every scan; the files themselves
 * are never touched. Stored as lower-case paths.
 */
class HiddenItems(context: Context) {
    private val prefs = context.getSharedPreferences("hidden_items", Context.MODE_PRIVATE)
    private val _songs = MutableStateFlow(prefs.getStringSet(KEY_SONGS, emptySet()).orEmpty().toSet())
    private val _folders = MutableStateFlow(prefs.getStringSet(KEY_FOLDERS, emptySet()).orEmpty().toSet())

    /** Paths of hidden songs. */
    val songs: StateFlow<Set<String>> = _songs.asStateFlow()

    /** Hidden folders; everything inside them (and their subfolders) is hidden. */
    val folders: StateFlow<Set<String>> = _folders.asStateFlow()

    fun hideSong(path: String) = update(KEY_SONGS, _songs, _songs.value + LibraryFilter.key(path))
    fun showSong(path: String) = update(KEY_SONGS, _songs, _songs.value - LibraryFilter.key(path))
    fun hideFolder(folder: String) = update(KEY_FOLDERS, _folders, _folders.value + LibraryFilter.key(folder))
    fun showFolder(folder: String) = update(KEY_FOLDERS, _folders, _folders.value - LibraryFilter.key(folder))

    fun isHidden(path: String, folder: String): Boolean = LibraryFilter.isHidden(path, folder, _songs.value, _folders.value)

    private fun update(key: String, flow: MutableStateFlow<Set<String>>, value: Set<String>) {
        prefs.edit().putStringSet(key, value).apply()
        flow.value = value
    }

    private companion object {
        const val KEY_SONGS = "songs"
        const val KEY_FOLDERS = "folders"
    }
}
