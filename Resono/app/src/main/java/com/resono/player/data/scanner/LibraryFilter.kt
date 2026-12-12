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

    /** Below this size a file holds no music (10 KB is under a second of even low-quality MP3). */
    const val MIN_AUDIO_BYTES = 10 * 1024L

    /** Formats Android always measures; one of these without a length has no sound in it. */
    private val MEASURED = setOf("wav", "mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "amr", "3gp")

    /**
     * True for files Android lists as audio that hold no sound: other apps' data (backups,
     * playlists) saved under an audio name such as "AutoBackup_….wav". Such a file is tiny, or
     * it is a common format Android could not find a length in.
     */
    fun isNotAudio(path: String, sizeBytes: Long, durationMs: Long): Boolean {
        if (sizeBytes in 1 until MIN_AUDIO_BYTES) return true
        if (durationMs > 0) return false
        val ext = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return ext in MEASURED && sizeBytes in 1 until 1_048_576L
    }
}
