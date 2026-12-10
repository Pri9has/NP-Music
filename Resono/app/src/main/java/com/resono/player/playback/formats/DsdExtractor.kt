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
import com.resono.player.audio.formats.DsdDecimator
import com.resono.player.audio.formats.DsdInfo
import com.resono.player.audio.formats.FormatException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * DSD (.dsf, .dff): converts the 1-bit stream to 32-bit float PCM at 88.2 or 96 kHz here, with
 * [DsdDecimator], so playback needs no decoder. Seeks land on the exact sample: conversion
 * restarts a little earlier, output before the target is dropped, and a 4 ms fade hides the
 * filter's restart.
 */
@UnstableApi
class DsdExtractor(
    /** Tags to pass on with the format (ReplayGain); read lazily, on the loading thread. */
    private val metadata: () -> androidx.media3.common.Metadata? = { null },
) : Extractor {
    private lateinit var track: TrackOutput
    private lateinit var output: ExtractorOutput
    private var info: DsdInfo? = null
    private var decimator: DsdDecimator? = null
    private var started = false
    /** Next byte to read, counted within one channel's stream. */
    private var channelByte = 0L
    private var framesOut = 0L
    private var discardUntil = 0L
    private var fadeLeft = 0
    private var fadeLength = 1
    private var read = ByteArray(0)
    private var floats = FloatArray(0)
    private var bytes = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean = DsdInfo.sniff(peek(input, 32))

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val info = info ?: return readHeader(input)
        val decimator = decimator ?: return Extractor.RESULT_END_OF_INPUT
        val bytesPerChannel = (info.sampleCount + 7) / 8
        if (channelByte >= bytesPerChannel) return Extractor.RESULT_END_OF_INPUT
        if (!started) {
            input.skipFully((info.dataStart - input.position).toInt().coerceAtLeast(0))
            started = true
        }

        val channels = info.channels
        if (info.isDff) {
            // Bytes interleave channel by channel; read about 16 kB per channel at a time.
            val perChannel = minOf(16_384L, bytesPerChannel - channelByte).toInt()
            val want = perChannel * channels
            if (read.size < want) read = ByteArray(want)
            val got = readUpTo(input, read, 0, want) / channels
            if (got <= 0) return Extractor.RESULT_END_OF_INPUT
            for (ch in 0 until channels) decimator.feed(ch, read, ch, got, channels)
            channelByte += got
        } else {
            // One block per channel in turn; the last group is padded beyond the real samples.
            val group = info.groupBytes
            if (read.size < group) read = ByteArray(group)
            if (readUpTo(input, read, 0, group) < group) return Extractor.RESULT_END_OF_INPUT
            val valid = minOf(info.blockSizePerChannel.toLong(), bytesPerChannel - channelByte).toInt()
            for (ch in 0 until channels) decimator.feed(ch, read, ch * info.blockSizePerChannel, valid)
            channelByte += info.blockSizePerChannel
        }

        val frames = decimator.available()
        if (frames <= 0) return Extractor.RESULT_CONTINUE
        if (floats.size < frames * channels) floats = FloatArray(frames * channels)
        val n = decimator.drain(floats)
        var first = 0
        if (framesOut < discardUntil) first = minOf(n.toLong(), discardUntil - framesOut).toInt()
        val startFrame = framesOut + first
        framesOut += n
        val count = n - first
        if (count <= 0) return Extractor.RESULT_CONTINUE

        if (fadeLeft > 0) {
            for (f in 0 until minOf(count, fadeLeft)) {
                val g = (fadeLength - fadeLeft + f).toFloat() / fadeLength
                for (ch in 0 until channels) floats[(first + f) * channels + ch] *= g
            }
            fadeLeft = (fadeLeft - count).coerceAtLeast(0)
        }
        val size = count * channels * 4
        if (bytes.size < size) bytes = ByteArray(size)
        ByteBuffer.wrap(bytes, 0, size).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(floats, first * channels, count * channels)
        track.sampleData(ParsableByteArray(bytes, size), size)
        track.sampleMetadata(startFrame * 1_000_000L / info.pcmRate, C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        return Extractor.RESULT_CONTINUE
    }

    private fun readHeader(input: ExtractorInput): Int {
        val fileLength = input.length
        var size = 4096
        var parsed: DsdInfo
        while (true) {
            val head = peek(input, size)
            try {
                parsed = DsdInfo.parse(head, fileLength)
                break
            } catch (e: FormatException) {
                if (head.size < size || size >= 1 shl 20 || head.startsWith("DSD ")) throw malformed(e)
                size *= 4
            }
        }
        info = parsed
        decimator = DsdDecimator(parsed.channels, parsed.decimation, parsed.lsbFirst)
        fadeLength = parsed.pcmRate / 250
        track.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .setCodecs(parsed.label)
                .setSampleRate(parsed.pcmRate)
                .setChannelCount(parsed.channels)
                .setAverageBitrate(parsed.dsdRate * parsed.channels)
                .setMetadata(metadata())
                .build(),
        )
        output.seekMap(object : SeekMap {
            override fun isSeekable() = true
            override fun getDurationUs() = parsed.durationUs
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val byte = startByteFor(parsed, timeUs)
                val position = if (parsed.isDff) parsed.dataStart + byte * parsed.channels else parsed.dataStart + byte / parsed.blockSizePerChannel * parsed.groupBytes
                return SeekMap.SeekPoints(SeekPoint(byte * 8 * 1_000_000L / parsed.dsdRate, position))
            }
        })
        return Extractor.RESULT_CONTINUE
    }

    /** First byte (per channel) to convert for a seek to [timeUs]: a whole block (DSF) or a stride (DFF), slightly early. */
    private fun startByteFor(info: DsdInfo, timeUs: Long): Long {
        val stride = info.decimation / 8
        val byte = (timeUs * (info.dsdRate / 8) / 1_000_000L - 4L * info.decimation).coerceAtLeast(0)
        return if (info.isDff) byte / stride * stride else byte / info.blockSizePerChannel * info.blockSizePerChannel
    }

    override fun seek(position: Long, timeUs: Long) {
        val info = info ?: return
        val decimator = decimator ?: return
        val stride = info.decimation / 8
        channelByte = if (position <= info.dataStart) {
            0L
        } else if (info.isDff) {
            (position - info.dataStart) / info.channels
        } else {
            (position - info.dataStart) / info.groupBytes * info.blockSizePerChannel
        }
        started = position >= info.dataStart
        decimator.reset()
        framesOut = channelByte / stride
        discardUntil = timeUs * info.pcmRate / 1_000_000L
        fadeLeft = if (timeUs > 0) fadeLength else 0
    }

    override fun release() = Unit
}

private fun ByteArray.startsWith(text: String): Boolean =
    size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }
