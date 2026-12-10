package com.resono.player.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What is actually happening on the audio path, reported by the player (source
 * format) and by the DSP stage (PCM format handed to Android's mixer). Nothing
 * here is inferred from file names.
 */
data class AudioPathInfo(
    val sourceMime: String? = null,
    val sourceSampleRate: Int = 0,
    val sourceChannels: Int = 0,
    val sourceBitDepth: Int? = null,
    val sourceBitrate: Int? = null,
    val outputSampleRate: Int = 0,
    val outputChannels: Int = 0,
    val outputEncoding: String? = null,
    val dspActive: Boolean = false,
    /** The ReplayGain being applied in dB, or null when it's off or the song has no tags. */
    val replayGainDb: Float? = null,
)

class AudioInfoRepository {
    private val _info = MutableStateFlow(AudioPathInfo())
    val info: StateFlow<AudioPathInfo> = _info.asStateFlow()

    fun updateSource(mime: String?, sampleRate: Int, channels: Int, bitDepth: Int?, bitrate: Int?) =
        _info.update {
            it.copy(
                sourceMime = mime,
                sourceSampleRate = sampleRate,
                sourceChannels = channels,
                sourceBitDepth = bitDepth,
                sourceBitrate = bitrate,
            )
        }

    fun updateOutput(sampleRate: Int, channels: Int, encoding: String) =
        _info.update { it.copy(outputSampleRate = sampleRate, outputChannels = channels, outputEncoding = encoding) }

    fun setDspActive(active: Boolean) = _info.update { it.copy(dspActive = active) }

    fun setReplayGain(db: Float?) = _info.update { it.copy(replayGainDb = db) }
}

data class OutputDevice(
    val name: String,
    val kind: String,
    /** True when Android reported this as the route for media (API 33+); otherwise a best guess. */
    val confirmedRoute: Boolean,
    val maxSampleRate: Int?,
)

object OutputDevices {

    fun current(context: Context): OutputDevice? {
        val am = context.getSystemService(AudioManager::class.java) ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            am.getAudioDevicesForAttributes(attrs).firstOrNull()?.let { return it.toOutput(confirmed = true) }
        }
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val best = PRIORITY.firstNotNullOfOrNull { type -> devices.firstOrNull { it.type == type } }
        return best?.toOutput(confirmed = false)
    }

    private fun AudioDeviceInfo.toOutput(confirmed: Boolean): OutputDevice {
        val kind = kindOf(type)
        val product = productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL }
        return OutputDevice(
            name = product ?: kind,
            kind = kind,
            confirmedRoute = confirmed,
            maxSampleRate = sampleRates.maxOrNull(),
        )
    }

    private val PRIORITY = listOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        26, // TYPE_BLE_HEADSET (API 31)
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
    )

    private fun kindOf(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        26, 27 -> "Bluetooth LE Audio"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio device (DAC)"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        else -> "Audio output"
    }
}
