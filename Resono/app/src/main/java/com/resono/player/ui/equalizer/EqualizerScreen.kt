package com.resono.player.ui.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.resono.player.AppContainer
import com.resono.player.audio.EqPreset
import com.resono.player.audio.EqPresets
import com.resono.player.audio.EqSettings
import com.resono.player.audio.dsp.EqDesign
import com.resono.player.playback.PlayerState
import com.resono.player.ui.components.BackTopBar
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.TextInputDialog
import com.resono.player.ui.components.WhileUiSubscribed
import com.resono.player.ui.components.appViewModel
import com.resono.player.ui.player.SpeedPitchSheet
import com.resono.player.util.formatDb
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class EqualizerViewModel(private val container: AppContainer) : ViewModel() {
    private val effects = container.effects
    val settings: StateFlow<EqSettings> = effects.settings
    val userPresets: StateFlow<List<EqPreset>> = effects.userPresets.stateIn(viewModelScope, WhileUiSubscribed, emptyList())
    val player: StateFlow<PlayerState> = container.player.state

    fun setEnabled(enabled: Boolean) = effects.setEnabled(enabled)
    fun setBand(band: Int, db: Float) = effects.setBandGain(band, db)
    fun applyPreset(preset: EqPreset) = effects.applyPreset(preset)
    fun applyCustom() = effects.applyCustom()
    fun setPreamp(db: Float) = effects.setPreamp(db)
    fun setBass(db: Float) = effects.setBass(db)
    fun setTreble(db: Float) = effects.setTreble(db)
    fun setBalance(value: Float) = effects.setBalance(value)
    fun setWidth(value: Float) = effects.setStereoWidth(value)
    fun setMono(enabled: Boolean) = effects.setMono(enabled)
    fun reset() = effects.reset()

    fun savePreset(name: String) {
        viewModelScope.launch {
            effects.saveCurrentAsPreset(name)
            container.events.show("Saved preset “$name”")
        }
    }

    fun deletePreset(preset: EqPreset) {
        val id = preset.id ?: return
        viewModelScope.launch {
            effects.deletePreset(id)
            effects.applyCustom()
            container.events.show("Deleted preset “${preset.name}”")
        }
    }
}

@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val vm = appViewModel { EqualizerViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val userPresets by vm.userPresets.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<EqPreset?>(null) }
    var tempoSheet by remember { mutableStateOf(false) }
    val selectedUserPreset = userPresets.firstOrNull { it.name == s.presetName }
    val controlsAlpha = if (s.enabled) 1f else 0.45f

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        BackTopBar(
            title = "Equalizer",
            onBack = onBack,
            actions = {
                IconButton(onClick = vm::reset) { Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset equalizer and effects") }
                Switch(
                    checked = s.enabled,
                    onCheckedChange = vm::setEnabled,
                    modifier = Modifier.padding(end = 12.dp),
                )
            },
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            // Response curve
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (s.enabled) s.presetName else "Bypassed",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Preamp ${formatDb(s.preampDb)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                ResponseCurve(s.toDspParams())
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    listOf("20", "100", "1k", "10k", "20k").forEachIndexed { i, label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            textAlign = when (i) {
                                0 -> TextAlign.Start
                                4 -> TextAlign.End
                                else -> TextAlign.Center
                            },
                        )
                    }
                }
            }

            // Presets
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Presets", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (selectedUserPreset != null) {
                    TextButton(onClick = { confirmDelete = selectedUserPreset }) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
                TextButton(onClick = { saving = true }) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(EqPresets.builtIn, key = { "b:${it.name}" }) { preset ->
                    PresetChip(preset.name, selected = s.presetName == preset.name) { vm.applyPreset(preset) }
                }
                item(key = "custom") {
                    PresetChip(EqPresets.CUSTOM, selected = s.presetName == EqPresets.CUSTOM) { vm.applyCustom() }
                }
                items(userPresets, key = { "u:${it.id}" }) { preset ->
                    PresetChip("★ ${preset.name}", selected = s.presetName == preset.name) { vm.applyPreset(preset) }
                }
            }

            // Graphic EQ faders
            Panel(Modifier.alpha(controlsAlpha)) {
                Text("10-band graphic EQ", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Drag a fader • tap to set • double-tap for 0 dB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    s.gains.forEachIndexed { band, gain ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (abs(gain) < 0.05f) "0" else String.format(Locale.US, "%+.1f", gain),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (abs(gain) < 0.05f) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                            VerticalFader(
                                value = gain,
                                onValueChange = { vm.setBand(band, it) },
                                enabled = s.enabled,
                                label = "${EqDesign.BAND_LABELS[band]} Hz",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                            )
                            Text(
                                EqDesign.BAND_LABELS[band],
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Tone
            Panel(Modifier.alpha(controlsAlpha)) {
                Text("Tone", style = MaterialTheme.typography.titleMedium)
                LabeledSlider("Preamp", formatDb(s.preampDb), s.preampDb, -12f..12f, vm::setPreamp)
                LabeledSlider("Bass boost (shelf 120 Hz)", formatDb(s.bassDb), s.bassDb, -12f..12f, vm::setBass)
                LabeledSlider("Treble boost (shelf 6 kHz)", formatDb(s.trebleDb), s.trebleDb, -12f..12f, vm::setTreble)
                Text(
                    "Lower the preamp when boosting to keep headroom; a soft limiter prevents harsh clipping.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Spatial
            Panel(Modifier.alpha(controlsAlpha)) {
                Text("Stereo", style = MaterialTheme.typography.titleMedium)
                val balanceLabel = when {
                    abs(s.balance) < 0.01f -> "Centre"
                    s.balance < 0 -> "L ${(-s.balance * 100).roundToInt()}%"
                    else -> "R ${(s.balance * 100).roundToInt()}%"
                }
                LabeledSlider("Balance", balanceLabel, s.balance, -1f..1f, vm::setBalance)
                val widthLabel = when {
                    s.mono -> "Mono"
                    abs(s.stereoWidth - 1f) < 0.01f -> "Normal"
                    else -> "${(s.stereoWidth * 100).roundToInt()}%"
                }
                LabeledSlider("Stereo width", widthLabel, s.stereoWidth, 0f..2f, vm::setWidth, enabled = !s.mono)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Mono mix", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Sum left and right — useful with one earbud",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = s.mono, onCheckedChange = vm::setMono)
                }
            }

            // Tempo & pitch
            Panel(Modifier.clickable { tempoSheet = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Tempo & pitch", style = MaterialTheme.typography.titleMedium)
                        Text(
                            String.format(Locale.US, "Speed %.2f× • Pitch %+.0f st", player.speed, 12 * kotlin.math.ln(player.pitch.toDouble()) / kotlin.math.ln(2.0)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Text(
                "All processing runs in N Music's own DSP engine, so it sounds the same on every device and works with " +
                    "speakers, wired, USB and Bluetooth outputs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }

    if (saving) {
        TextInputDialog(
            title = "Save preset",
            initialValue = if (s.presetName == EqPresets.CUSTOM || EqPresets.byName(s.presetName) != null) "" else s.presetName,
            placeholder = "Preset name",
            onDismiss = { saving = false },
            onConfirm = { name ->
                saving = false
                vm.savePreset(name)
            },
        )
    }
    confirmDelete?.let { preset ->
        ConfirmDialog(
            title = "Delete “${preset.name}”?",
            message = "This removes the saved preset. Your current sound stays as it is.",
            confirmLabel = "Delete",
            onDismiss = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                vm.deletePreset(preset)
            },
        )
    }
    if (tempoSheet) {
        SpeedPitchSheet(speed = player.speed, pitch = player.pitch, onDismiss = { tempoSheet = false })
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .then(modifier),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    enabled: Boolean = true,
) {
    Column(Modifier.padding(top = 8.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = { onChange((it * 10).roundToInt() / 10f) },
            valueRange = range,
            enabled = enabled,
        )
    }
}
