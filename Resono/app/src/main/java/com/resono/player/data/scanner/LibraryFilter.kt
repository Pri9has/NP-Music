package com.resono.player.data.scanner

/** Which scanned files stay out of the library. Pure, so it is unit-tested. */
object LibraryFilter {
    fun key(path: String): String = path.trim().trimEnd('/').lowercase()

    /**
     * True for files the user hid, files in hidden folders (or their subfolders), and files in
     * places that never hold a music library: dot-folders and apps' private Android/data and
     * Android/obb folders.
     */
    fun isHidden(path: String, folder: String, hiddenSongs: Set<String>, hiddenFolders: Set<String>): Boolean {
        val p = key(path)
        val f = key(folder)
        if (p in hiddenSongs) return true
        if (hiddenFolders.any { f == it || f.startsWith("$it/") }) return true
        val segments = p.split('/').filter { it.isNotEmpty() }
        // The file name itself may start with a dot only if the folders don't; check folders.
        if (segments.dropLast(1).any { it.startsWith('.') }) return true
        val android = segments.indexOf("android")
        if (android >= 0 && segments.getOrNull(android + 1).let { it == "data" || it == "obb" }) return true
        return false
    }
}
