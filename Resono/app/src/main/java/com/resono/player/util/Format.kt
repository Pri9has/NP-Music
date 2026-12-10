package com.resono.player.util

import java.util.Locale

fun formatDuration(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) + 500) / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatTotalDuration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

fun formatSampleRate(hz: Int): String =
    if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", hz / 1000f)

fun formatBitrate(bps: Int): String = "${bps / 1000} kbps"

fun pluralSongs(count: Int): String = if (count == 1) "1 song" else "$count songs"

fun formatDb(db: Float): String = when {
    db > 0.05f -> String.format(Locale.US, "+%.1f dB", db)
    db < -0.05f -> String.format(Locale.US, "%.1f dB", db)
    else -> "0 dB"
}

fun mimeToCodec(mime: String?): String? = when (mime?.lowercase()) {
    null -> null
    "audio/mpeg", "audio/mp3" -> "MP3"
    "audio/flac", "audio/x-flac" -> "FLAC"
    "audio/mp4a-latm", "audio/aac", "audio/mp4" -> "AAC"
    "audio/alac" -> "ALAC"
    "audio/vorbis", "audio/ogg" -> "Vorbis"
    "audio/opus" -> "Opus"
    "audio/raw", "audio/wav", "audio/x-wav" -> "PCM"
    "audio/x-ape" -> "APE"
    "audio/x-wavpack" -> "WavPack"
    "audio/x-aiff", "audio/aiff" -> "AIFF"
    "audio/ac3" -> "AC-3"
    "audio/eac3" -> "E-AC-3"
    else -> if (mime.startsWith("audio/x-dsd")) mime.substringAfter("audio/x-").uppercase() else mime.substringAfter('/').uppercase()
}
