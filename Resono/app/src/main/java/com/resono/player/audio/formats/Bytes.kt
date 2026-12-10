package com.resono.player.audio.formats

import java.io.IOException

// Plain Kotlin (no Android), so every format reader here is unit-tested on the JVM.

/** Thrown when a file is not in the expected format or uses a variant we can't play. */
class FormatException(message: String) : IOException(message)

internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF
internal fun ByteArray.le16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
internal fun ByteArray.le24(at: Int): Int = le16(at) or (u8(at + 2) shl 16)
internal fun ByteArray.le32(at: Int): Long = (le16(at).toLong()) or (le16(at + 2).toLong() shl 16)
internal fun ByteArray.le64(at: Int): Long = le32(at) or (le32(at + 4) shl 32)
internal fun ByteArray.be16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)
internal fun ByteArray.be32(at: Int): Long = (be16(at).toLong() shl 16) or be16(at + 2).toLong()
internal fun ByteArray.be64(at: Int): Long = (be32(at) shl 32) or be32(at + 4)
internal fun ByteArray.tag(at: Int): String = String(this, at, 4, Charsets.ISO_8859_1)
internal fun ByteArray.startsWith(text: String, at: Int = 0): Boolean =
    at + text.length <= size && text.indices.all { this[at + it] == text[it].code.toByte() }

internal fun putLe32(out: ByteArray, at: Int, value: Long) {
    out[at] = value.toByte()
    out[at + 1] = (value shr 8).toByte()
    out[at + 2] = (value shr 16).toByte()
    out[at + 3] = (value shr 24).toByte()
}

/**
 * Random access to a file's bytes. The library scanner reads headers and tags through this;
 * playback goes through Media3's extractors instead.
 */
interface ByteSource {
    val length: Long

    /** Reads up to [len] bytes at [position]; returns how many were read (0 at the end). */
    fun read(position: Long, buffer: ByteArray, offset: Int, len: Int): Int

    fun readFully(position: Long, len: Int): ByteArray {
        val out = ByteArray(len)
        var done = 0
        while (done < len) {
            val n = read(position + done, out, done, len - done)
            if (n <= 0) throw FormatException("Unexpected end of file")
            done += n
        }
        return out
    }

    /** Up to [len] bytes at [position], fewer near the end of the file. */
    fun readUpTo(position: Long, len: Int): ByteArray {
        if (position >= length || len <= 0) return ByteArray(0)
        return readFully(position, minOf(len.toLong(), length - position).toInt())
    }
}

/** A [ByteSource] over a seekable channel (a local file or a file descriptor). */
class ChannelByteSource(private val channel: java.nio.channels.FileChannel) : ByteSource {
    override val length: Long = channel.size()

    override fun read(position: Long, buffer: ByteArray, offset: Int, len: Int): Int {
        if (position >= length) return 0
        val n = channel.read(java.nio.ByteBuffer.wrap(buffer, offset, len), position)
        return if (n < 0) 0 else n
    }
}

/** Size of an ID3v2 tag at the very start of [head] (header, body and footer), or 0. */
internal fun id3v2Size(head: ByteArray, at: Int = 0): Int {
    if (!head.startsWith("ID3", at) || head.size < at + 10) return 0
    val size = ((head.u8(at + 6) and 0x7F) shl 21) or ((head.u8(at + 7) and 0x7F) shl 14) or
        ((head.u8(at + 8) and 0x7F) shl 7) or (head.u8(at + 9) and 0x7F)
    val footer = if (head.u8(at + 5) and 0x10 != 0) 10 else 0
    return 10 + size + footer
}
