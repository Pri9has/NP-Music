package com.resono.player.playback.formats

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import com.resono.player.audio.formats.ApeInfo
import com.resono.player.audio.formats.DecoderTrim
import com.resono.player.audio.formats.FormatException

/**
 * Monkey's Audio (.ape): hands whole frames to our FFmpeg decoder in the layout FFmpeg's own
 * demuxer produces (see [ApeInfo]). Frames overlap by up to a few bytes because each starts on a
 * 4-byte boundary, so the tail of the previous frame is kept rather than seeking back.
 */
@UnstableApi
class ApeExtractor(
    /** Tags to pass on with the format (ReplayGain); read lazily, on the loading thread. */
    private val metadata: () -> androidx.media3.common.Metadata? = { null },
) : Extractor {
    private lateinit var track: TrackOutput
    private lateinit var output: ExtractorOutput
    private var info: ApeInfo? = null
    private var fileLength = C.LENGTH_UNSET.toLong()
    private var frame = 0
    private var pendingTrim = 0L
    private var pendingTrimTimeUs = C.TIME_UNSET
    private var buffer = ByteArray(0)
    private var tail = ByteArray(0)
    private var tailEnd = -1L

    override fun sniff(input: ExtractorInput): Boolean = sniffHead(input, 64) { ApeInfo.sniff(it) }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val info = info ?: return readHeader(input)
        if (frame >= info.totalFrames) return Extractor.RESULT_END_OF_INPUT
        val start = info.framePosition(frame)
        val size = if (fileLength > 0) info.frameDataSize(frame, fileLength) else info.frameReadSize(frame).toInt()
        val position = input.position
        if (start > position) {
            input.skipFully((start - position).toInt())
        } else if (start < position && !(tailEnd == position && position - start <= tail.size)) {
            seekPosition.position = start
            return Extractor.RESULT_SEEK
        }

        val trim = pendingTrim > 0
        val prefix = (if (trim) DecoderTrim.SIZE else 0) + ApeInfo.PREFIX_SIZE
        if (buffer.size < prefix + size) buffer = ByteArray(prefix + size + size / 8)
        var filled = 0
        if (start < position) {
            val overlap = (position - start).toInt()
            System.arraycopy(tail, tail.size - overlap, buffer, prefix, overlap)
            filled = overlap
        }
        filled += readUpTo(input, buffer, prefix + filled, size - filled)
        if (filled <= 0) return Extractor.RESULT_END_OF_INPUT

        tail = buffer.copyOfRange(prefix + filled - minOf(filled, 16), prefix + filled)
        tailEnd = start + filled
        if (trim) DecoderTrim.write(buffer, 0, pendingTrim)
        info.writePrefix(buffer, prefix - ApeInfo.PREFIX_SIZE, frame)
        val total = prefix + filled
        track.sampleData(ParsableByteArray(buffer, total), total)
        val timeUs = if (trim) pendingTrimTimeUs else info.frameStartSample(frame) * 1_000_000L / info.sampleRate
        track.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, total, 0, null)
        pendingTrim = 0
        frame++
        return Extractor.RESULT_CONTINUE
    }

    private fun readHeader(input: ExtractorInput): Int {
        fileLength = input.length
        var head = peek(input, 64)
        var need = ApeInfo.headerBytesNeeded(head)
        while (need > head.size) {
            head = peek(input, need)
            if (head.size < need) throw malformed(FormatException("APE header is incomplete"))
            need = ApeInfo.headerBytesNeeded(head)
        }
        val parsed = try {
            ApeInfo.parse(head, fileLength)
        } catch (e: FormatException) {
            throw malformed(e)
        }
        input.resetPeekPosition()
        info = parsed
        track.format(
            Format.Builder()
                .setSampleMimeType(ApeInfo.MIME)
                .setCodecs("ape")
                .setSampleRate(parsed.sampleRate)
                .setChannelCount(parsed.channels)
                .setInitializationData(listOf(parsed.extraData, byteArrayOf(parsed.bitsPerSample.toByte())))
                .setAverageBitrate(if (fileLength > 0) (fileLength * 8_000_000L / parsed.durationUs.coerceAtLeast(1)).toInt() else Format.NO_VALUE)
                .setMetadata(metadata())
                .build(),
        )
        output.seekMap(object : SeekMap {
            override fun isSeekable() = true
            override fun getDurationUs() = parsed.durationUs
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val f = parsed.frameForSample(timeUs * parsed.sampleRate / 1_000_000L)
                val frameTimeUs = parsed.frameStartSample(f) * 1_000_000L / parsed.sampleRate
                return SeekMap.SeekPoints(SeekPoint(frameTimeUs, parsed.framePosition(f)))
            }
        })
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        val info = info ?: return
        val sample = timeUs * info.sampleRate / 1_000_000L
        frame = info.frameForSample(sample)
        pendingTrim = sample - info.frameStartSample(frame)
        pendingTrimTimeUs = timeUs
        tailEnd = -1
    }

    override fun release() = Unit
}
