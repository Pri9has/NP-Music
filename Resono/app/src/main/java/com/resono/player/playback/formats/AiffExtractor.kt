package com.resono.player.playback.formats

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import com.resono.player.audio.formats.AiffInfo
import com.resono.player.audio.formats.AiffSamples
import com.resono.player.audio.formats.FormatException

/** AIFF and AIFF-C: plain PCM, passed to the player in 0.1 s pieces with exact seeking. */
@UnstableApi
class AiffExtractor(
    /** Tags to pass on with the format (ReplayGain); read lazily, on the loading thread. */
    private val metadata: () -> androidx.media3.common.Metadata? = { null },
) : Extractor {
    private lateinit var track: TrackOutput
    private lateinit var output: ExtractorOutput
    private var info: AiffInfo? = null
    private var started = false
    private var framesRead = 0L
    private var buffer = ByteArray(0)
    private var converted = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean = AiffInfo.sniff(peek(input, 12))

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val info = info ?: return readHeader(input)
        if (!started) {
            input.skipFully((info.dataStart - input.position).toInt().coerceAtLeast(0))
            started = true
        }
        val left = info.sampleFrames - framesRead
        if (left <= 0) return Extractor.RESULT_END_OF_INPUT
        val frames = minOf(left, maxOf(1, info.sampleRate / 10).toLong()).toInt()
        val want = frames * info.bytesPerFrame
        if (buffer.size < want) {
            buffer = ByteArray(want)
            converted = ByteArray(want)
        }
        val got = readUpTo(input, buffer, 0, want) / info.bytesPerFrame * info.bytesPerFrame
        if (got <= 0) return Extractor.RESULT_END_OF_INPUT
        val size = AiffSamples.convert(info, buffer, got, converted)
        track.sampleData(ParsableByteArray(converted, size), size)
        track.sampleMetadata(framesRead * 1_000_000L / info.sampleRate, C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        framesRead += got / info.bytesPerFrame
        return Extractor.RESULT_CONTINUE
    }

    private fun readHeader(input: ExtractorInput): Int {
        var size = 64 * 1024
        var parsed: AiffInfo
        while (true) {
            val head = peek(input, size)
            try {
                parsed = AiffInfo.parse(head)
                break
            } catch (e: FormatException) {
                if (head.size < size || size >= 1 shl 20) throw malformed(e)
                size *= 4
            }
        }
        val encoding = pcmEncoding(parsed) ?: throw unsupported("This AIFF sample format isn't supported")
        info = parsed
        track.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(encoding)
                .setCodecs("aiff")
                .setSampleRate(parsed.sampleRate)
                .setChannelCount(parsed.channels)
                .setAverageBitrate(parsed.sampleRate * parsed.bytesPerFrame * 8)
                .setMetadata(metadata())
                .build(),
        )
        output.seekMap(object : SeekMap {
            override fun isSeekable() = true
            override fun getDurationUs() = parsed.durationUs
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val frame = (timeUs * parsed.sampleRate / 1_000_000L).coerceIn(0, maxOf(0, parsed.sampleFrames - 1))
                return SeekMap.SeekPoints(SeekPoint(frame * 1_000_000L / parsed.sampleRate, parsed.dataStart + frame * parsed.bytesPerFrame))
            }
        })
        return Extractor.RESULT_CONTINUE
    }

    private fun pcmEncoding(info: AiffInfo): Int? = when (info.encoding) {
        AiffInfo.Encoding.FLOAT32_BE, AiffInfo.Encoding.FLOAT64_BE -> C.ENCODING_PCM_FLOAT
        AiffInfo.Encoding.BIG_ENDIAN -> when (info.bytesPerSample) {
            1 -> C.ENCODING_PCM_8BIT
            2 -> C.ENCODING_PCM_16BIT_BIG_ENDIAN
            3 -> C.ENCODING_PCM_24BIT_BIG_ENDIAN
            4 -> C.ENCODING_PCM_32BIT_BIG_ENDIAN
            else -> null
        }
        AiffInfo.Encoding.LITTLE_ENDIAN -> when (info.bytesPerSample) {
            1 -> C.ENCODING_PCM_8BIT
            2 -> C.ENCODING_PCM_16BIT
            3 -> C.ENCODING_PCM_24BIT
            4 -> C.ENCODING_PCM_32BIT
            else -> null
        }
    }

    override fun seek(position: Long, timeUs: Long) {
        val info = info ?: return
        started = position >= info.dataStart
        framesRead = if (started) (position - info.dataStart) / info.bytesPerFrame else 0L
    }

    override fun release() = Unit
}
