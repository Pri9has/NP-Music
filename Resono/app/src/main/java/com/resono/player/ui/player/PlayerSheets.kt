package com.resono.player.ui.player

import com.resono.player.i18n.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.audio.AudioPathInfo
import com.resono.player.audio.OutputDevice
import com.resono.player.domain.model.Song
import com.resono.player.util.formatBitrate
import com.resono.player.util.formatDuration
import com.resono.player.util.formatSampleRate
import com.resono.player.util.mimeToCodec
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val container = LocalContext.current.appContainer
    val timer by container.sleepTimer.state.collectAsStateWithLifecycle()
    var finishTrack by remember { mutableStateOf(timer?.finishCurrentTrack ?: false) }
    var custom by remember { mutableFloatStateOf(20f) }
    var remaining by remember { mutableLongStateOf(timer?.remainingMs() ?: 0L) }

    LaunchedEffect(timer) {
        while (timer != null) {
            remaining = timer?.remainingMs() ?: 0L
            delay(1_000)
        }
    }

    PlayerSheet(onDismiss) {
        Text(t("Sleep timer"), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        if (timer != null) {
            Text(
                t("Pausing in {0}", formatDuration(remaining)) + if (timer?.finishCurrentTrack == true) t(" (after the current track)") else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Text(
                t("Playback fades out and pauses when the timer ends."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 15, 30, 45, 60, 90).forEach { minutes ->
                FilterChip(
                    selected = false,
                    onClick = {
                        container.sleepTimer.start(minutes, finishTrack)
                        onDismiss()
                    },
                    label = { Text(t("{0} min", minutes)) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(t("Custom: {0} min", custom.roundToInt()), style = MaterialTheme.typography.labelLarge)
        Slider(value = custom, onValueChange = { custom = it }, valueRange = 1f..180f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Finish the current track first"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = finishTrack, onCheckedChange = { finishTrack = it })
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                container.sleepTimer.start(custom.roundToInt(), finishTrack)
                onDismiss()
            }) { Text(t("Start {0} min", custom.roundToInt())) }
            if (timer != null) {
                OutlinedButton(onClick = {
                    container.sleepTimer.cancel()
                    onDismiss()
                }) { Text(t("Turn off timer")) }
            }
        }
    }
}

private fun pitchToSemitones(pitch: Float): Float = (12.0 * ln(pitch.toDouble()) / ln(2.0)).toFloat()
private fun semitonesToPitch(semitones: Float): Float = 2.0.pow(semitones / 12.0).toFloat()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedPitchSheet(speed: Float, pitch: Float, onDismiss: () -> Unit) {
    val player = LocalContext.current.appContainer.player
    var speedValue by remember { mutableFloatStateOf(speed) }
    var semitones by remember { mutableFloatStateOf(pitchToSemitones(pitch)) }

    PlayerSheet(onDismiss) {
        Text(t("Tempo & pitch"), style = MaterialTheme.typography.titleLarge)
        Text(
            t("Time-stretching keeps pitch when you change speed; pitch shifts without changing speed."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Text(String.format(Locale.US, "Speed  %.2f×", speedValue), style = MaterialTheme.typography.labelLarge)
        Slider(
            value = speedValue,
            onValueChange = { speedValue = (it * 20).roundToInt() / 20f },
            onValueChangeFinished = { player.setSpeed(speedValue) },
            valueRange = 0.5f..2f,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { preset ->
                FilterChip(
                    selected = speedValue == preset,
                    onClick = {
                        speedValue = preset
                        player.setSpeed(preset)
                    },
                    label = { Text("${preset}×") },
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        val st = semitones.roundToInt()
        Text(t("Pitch  {0} semitones", if (st > 0) "+$st" else "$st"), style = MaterialTheme.typography.labelLarge)
        Slider(
            value = semitones,
            onValueChange = { semitones = it.roundToInt().toFloat() },
            onValueChangeFinished = { player.setPitch(semitonesToPitch(semitones)) },
            valueRange = -12f..12f,
            steps = 23,
        )
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = {
            speedValue = 1f
            semitones = 0f
            player.setSpeed(1f)
            player.setPitch(1f)
        }) { Text(t("Reset to normal")) }
    }
}

@Composable
fun AudioInfoSheet(songId: Long, info: AudioPathInfo, device: OutputDevice?, onDismiss: () -> Unit) {
    val container = LocalContext.current.appContainer
    var song by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(songId) { song = container.library.songsByIds(listOf(songId)).firstOrNull() }
    val context = LocalContext.current
    // Which app saved the file, as Android recorded it.
    val owner by produceState<String?>(null, songId) {
        val found = com.resono.player.data.scanner.FileOwner.forSong(context, songId) ?: return@produceState
        if (!found.found) return@produceState
        value = found.packageName?.let { com.resono.player.data.scanner.FileOwner.label(context, it) }
            ?: t("Not recorded by Android")
    }

    PlayerSheet(onDismiss) {
        Text(t("Audio information"), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))

        InfoSection(t("File"))
        song?.let { s ->
            InfoLine(t("Format"), s.formatLabel)
            InfoLine(t("Size"), String.format(Locale.US, "%.1f MB", s.sizeBytes / 1_048_576f))
            s.bitrate?.let { InfoLine(t("Bitrate (tagged)"), formatBitrate(it)) }
            InfoLine(t("Location"), s.path)
            owner?.let { InfoLine(t("Saved by"), it) }
        }

        InfoSection(t("Decoded stream"))
        InfoLine(t("Codec"), mimeToCodec(info.sourceMime) ?: "—")
        InfoLine(t("Sample rate"), if (info.sourceSampleRate > 0) formatSampleRate(info.sourceSampleRate) else "—")
        InfoLine(t("Bit depth"), info.sourceBitDepth?.let { "$it-bit" } ?: t("Not reported by the decoder"))
        InfoLine(t("Channels"), when (info.sourceChannels) { 0 -> "—"; 1 -> t("Mono"); 2 -> t("Stereo"); else -> t("{0} channels", info.sourceChannels) })
        info.sourceBitrate?.let { InfoLine(t("Bitrate"), formatBitrate(it)) }

        InfoSection(t("Processing & output"))
        InfoLine("DSP", if (info.dspActive) t("Active (EQ / effects)") else t("Bypassed (no changes to the signal)"))
        info.replayGainDb?.let { InfoLine(t("ReplayGain"), "%+.1f dB".format(java.util.Locale.ROOT, it)) }
        InfoLine(
            t("PCM to Android"),
            if (info.outputSampleRate > 0) "${info.outputEncoding ?: "PCM"}, ${formatSampleRate(info.outputSampleRate)}" else "—",
        )
        InfoLine(
            t("Output device"),
            device?.let { d ->
                d.name + (d.maxSampleRate?.let { t(" (up to {0})", formatSampleRate(it)) } ?: "") + if (d.confirmedRoute) "" else t(" — best guess")
            } ?: t("Unknown"),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            t("Android's audio mixer may resample to the device's native rate. This version does not use bit-perfect or exclusive USB output, so it never labels playback as bit-perfect."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun OutputSheet(device: OutputDevice?, onOpenSwitcher: () -> Unit, onDismiss: () -> Unit) {
    PlayerSheet(onDismiss) {
        Text(t("Audio output"), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        InfoLine(t("Playing on"), device?.name ?: t("Unknown"))
        device?.let {
            InfoLine(t("Type"), t(it.kind))
            it.maxSampleRate?.let { rate -> InfoLine(t("Max sample rate"), formatSampleRate(rate)) }
            if (!it.confirmedRoute) {
                Text(
                    t("Android versions before 13 don't report the active route; this is the most likely device."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = {
            onOpenSwitcher()
            onDismiss()
        }) { Text(t("Choose output device")) }
    }
}

@Composable
private fun InfoSection(title: String) {
    Spacer(Modifier.height(12.dp))
    Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(132.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
