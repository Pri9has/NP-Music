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
import com.resono.player.audio.formats.DecoderTrim
import com.resono.player.audio.formats.FormatException
import com.resono.player.audio.formats.WavPackBlock
import com.resono.player.audio.formats.WavPackInfo

/**
 * WavPack (.wv): one packet per frame (all blocks from the initial to the final one, as FFmpeg's
 * demuxer makes them) for our FFmpeg decoder. WavPack has no index, so a seek jumps to an
 * estimated position, finds the next frame, corrects itself if it landed too far off, and trims
 * the decoded frame to the exact time.
 */
@UnstableApi
class WavPackExtractor(
    /** Tags to pass on with the format (ReplayGain); read lazily, on the loading thread. */
    private val metadata: () -> androidx.media3.common.Metadata? = { null },
) : Extractor {
    private lateinit var track: TrackOutput
    private lateinit var output: ExtractorOutput
    private var info: WavPackInfo? = null
    private var fileLength = C.LENGTH_UNSET.toLong()
    private var started = false
    private var resyncing = false
    private var resyncAttempts = 0
    private var targetSample = 0L
    private var targetTimeUs = 0L
    private var buffer = ByteArray(256 * 1024)
    private val window = ByteArray(64 * 1024)

    override fun sniff(input: ExtractorInput): Boolean = sniffHead(input, WavPackBlock.HEADER_SIZE) { WavPackInfo.sniff(it) }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val info = info ?: return readHeader(input)
        if (!started) {
            input.skipFully((info.firstBlockPosition - input.position).toInt().coerceAtLeast(0))
            started = true
        }
        if (resyncing) return resync(input, seekPosition, info)

        // Gather one frame after an 8-byte gap, used for the trim prefix when a seek needs it.
        var total = DecoderTrim.SIZE
        var firstIndex = -1L
        var frameSamples = 0L
        val header = ByteArray(WavPackBlock.HEADER_SIZE)
        while (true) {
            if (!input.peekFully(header, 0, header.size, true)) break
            input.resetPeekPosition()
            val block = WavPackBlock.parse(header) ?: break // an APE tag or the end
            if (buffer.size < total + block.totalBytes) buffer = buffer.copyOf(maxOf(buffer.size * 2, total + block.totalBytes))
            if (!input.readFully(buffer, total, block.totalBytes, true)) break
            if (block.samples == 0L) continue // the stored WAV header/trailer: nothing to decode
            if (firstIndex < 0) {
                firstIndex = block.blockIndex
                frameSamples = block.samples
            }
            total += block.totalBytes
            if (block.isFinal) break
        }
        if (firstIndex < 0) return Extractor.RESULT_END_OF_INPUT
        // After a seek, frames that end before the target are dropped whole.
        if (targetSample > 0 && firstIndex + frameSamples <= targetSample) return Extractor.RESULT_CONTINUE

        val trim = targetSample - firstIndex
        val data = ParsableByteArray(buffer, total)
        val timeUs: Long
        if (trim > 0) {
            DecoderTrim.write(buffer, 0, trim)
            timeUs = targetTimeUs
        } else {
            data.position = DecoderTrim.SIZE
            timeUs = firstIndex * 1_000_000L / info.sampleRate
        }
        targetSample = 0
        val size = data.bytesLeft()
        track.sampleData(data, size)
        track.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        return Extractor.RESULT_CONTINUE
    }

    private fun readHeader(input: ExtractorInput): Int {
        fileLength = input.length
        var size = 64 * 1024
        var parsed: WavPackInfo
        while (true) {
            val head = peek(input, size)
            try {
                parsed = WavPackInfo.parse(head)
                break
            } catch (e: FormatException) {
                if (head.size < size || size >= 4 * 1024 * 1024) throw malformed(e)
                size *= 4
            }
        }
        if (parsed.isDsd) throw unsupported("DSD in WavPack isn't supported")
        info = parsed
        track.format(
            Format.Builder()
                .setSampleMimeType(WavPackInfo.MIME)
                .setCodecs("wavpack")
                .setSampleRate(parsed.sampleRate)
                .setChannelCount(parsed.channels)
                .setMetadata(metadata())
                .build(),
        )
        val durationUs = parsed.durationUs
        val seekable = durationUs > 0 && fileLength > parsed.firstBlockPosition
        output.seekMap(
            if (!seekable) {
                SeekMap.Unseekable(if (durationUs > 0) durationUs else C.TIME_UNSET)
            } else {
                object : SeekMap {
                    override fun isSeekable() = true
                    override fun getDurationUs() = durationUs
                    override fun getSeekPoints(timeUs: Long) = SeekMap.SeekPoints(SeekPoint(timeUs, estimate(parsed, timeUs, 1.0)))
                }
            },
        )
        return Extractor.RESULT_CONTINUE
    }

    /** A byte position a little before [timeUs], assuming a steady bitrate. */
    private fun estimate(info: WavPackInfo, timeUs: Long, leadSeconds: Double): Long {
        val dataBytes = (fileLength - info.firstBlockPosition).toDouble()
        val fraction = (timeUs - leadSeconds * 1_000_000).coerceAtLeast(0.0) / info.durationUs
        return (info.firstBlockPosition + dataBytes * fraction).toLong().coerceIn(info.firstBlockPosition, fileLength - 1)
    }

    /** After a seek: find the next frame start; re-aim if it is past the target or far before it. */
    private fun resync(input: ExtractorInput, seekPosition: PositionHolder, info: WavPackInfo): Int {
        val n = peekWindow(input)
        if (n < WavPackBlock.HEADER_SIZE) {
            resyncing = false
            return Extractor.RESULT_END_OF_INPUT
        }
        var found = -1
        var block: WavPackBlock? = null
        var i = 0
        while (i <= n - WavPackBlock.HEADER_SIZE) {
            if (window[i] == 'w'.code.toByte()) {
                val b = WavPackBlock.parse(window, i)
                if (b != null && b.isInitial && b.samples > 0) {
                    found = i
                    block = b
                    break
                }
            }
            i++
        }
        if (block == null) {
            input.skipFully(n - WavPackBlock.HEADER_SIZE + 1)
            return Extractor.RESULT_CONTINUE
        }
        val position = input.position + found
        val bytesPerSample = (fileLength - info.firstBlockPosition).toDouble() / info.totalSamples
        val overshoot = block.blockIndex - targetSample
        val undershoot = targetSample - (block.blockIndex + block.samples)
        if (resyncAttempts < 4 && (overshoot > 0 || undershoot > info.sampleRate * 8L)) {
            resyncAttempts++
            val correction = if (overshoot > 0) -(overshoot + info.sampleRate) * bytesPerSample * 1.5 else (undershoot - info.sampleRate) * bytesPerSample
            seekPosition.position = (position + correction.toLong()).coerceIn(info.firstBlockPosition, fileLength - 1)
            return Extractor.RESULT_SEEK
        }
        input.skipFully(found)
        resyncing = false
        return Extractor.RESULT_CONTINUE
    }

    private fun peekWindow(input: ExtractorInput): Int {
        input.resetPeekPosition()
        var done = 0
        while (done < window.size) {
            val r = input.peek(window, done, window.size - done)
            if (r == C.RESULT_END_OF_INPUT) break
            done += r
        }
        input.resetPeekPosition()
        return done
    }

    override fun seek(position: Long, timeUs: Long) {
        val info = info ?: return
        started = position >= info.firstBlockPosition
        resyncing = timeUs > 0
        resyncAttempts = 0
        targetTimeUs = timeUs
        targetSample = timeUs * info.sampleRate / 1_000_000L
    }

    override fun release() = Unit
}
