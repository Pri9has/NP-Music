package com.resono.player.playback.formats

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Metadata
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorsFactory
import com.resono.player.audio.formats.FormatException
import com.resono.player.audio.formats.id3v2Size

/**
 * Media3's extractors plus ours for APE, WavPack, DSD (DSF/DFF) and AIFF. Ours go first: they
 * only accept files that start with their exact signatures, so they never take another format's
 * file, while some built-in extractors scan for sync patterns and could misread DSD data.
 */
@UnstableApi
class ResonoExtractorsFactory(
    private val defaults: DefaultExtractorsFactory,
    /** Reads the tags our formats keep outside the audio stream (ReplayGain), for a file. */
    private val tagReader: ((Uri) -> Metadata?)? = null,
) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> = ours(null) + defaults.createExtractors()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        ours(uri) + defaults.createExtractors(uri, responseHeaders)

    private fun ours(uri: Uri?): Array<Extractor> {
        val reader = tagReader
        val metadata: () -> Metadata? =
            if (uri == null || reader == null) ({ null }) else ({ runCatching { reader(uri) }.getOrNull() })
        return arrayOf(ApeExtractor(metadata), WavPackExtractor(metadata), DsdExtractor(metadata), AiffExtractor(metadata))
    }
}

/** Peeks up to [length] bytes from the current peek position (fewer at the end of the input). */
internal fun peek(input: ExtractorInput, length: Int): ByteArray {
    input.resetPeekPosition()
    val out = ByteArray(length)
    var done = 0
    while (done < length) {
        val n = input.peek(out, done, length - done)
        if (n == C.RESULT_END_OF_INPUT) break
        done += n
    }
    input.resetPeekPosition()
    return if (done == length) out else out.copyOf(done)
}

/** Sniffs with [test] on the first [length] bytes after any ID3v2 tag at the start. */
internal inline fun sniffHead(input: ExtractorInput, length: Int, test: (ByteArray) -> Boolean): Boolean {
    val first = peek(input, 10)
    val skip = id3v2Size(first)
    if (skip > 1 shl 24) return false
    val head = peek(input, skip + length)
    return test(head)
}

/** Reads up to [length] bytes, fewer only at the end of the input; returns the count read. */
internal fun readUpTo(input: ExtractorInput, target: ByteArray, offset: Int, length: Int): Int {
    var done = 0
    while (done < length) {
        val n = input.read(target, offset + done, length - done)
        if (n == C.RESULT_END_OF_INPUT) break
        done += n
    }
    return done
}

internal fun malformed(e: FormatException): ParserException = ParserException.createForMalformedContainer(e.message, e)

internal fun unsupported(message: String): ParserException = ParserException.createForUnsupportedContainerFeature(message)
