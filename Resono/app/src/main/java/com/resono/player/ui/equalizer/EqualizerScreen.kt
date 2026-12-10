package com.resono.player.ui.equalizer

import com.resono.player.i18n.t
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.resono.player.audio.dsp.CompressorParams
import com.resono.player.audio.dsp.CompressorPreset
import com.resono.player.audio.dsp.EqDesign
import com.resono.player.audio.dsp.EqMode
import com.resono.player.audio.dsp.FilterType
import com.resono.player.audio.dsp.ParametricBand
import com.resono.player.audio.dsp.ParametricEq
import com.resono.player.audio.dsp.ParametricPreset
import com.resono.player.audio.dsp.ReverbParams
import com.resono.player.audio.dsp.ReverbPreset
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
    val parametricUserPresets: StateFlow<List<ParametricPreset>> = effects.parametricUserPresets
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

    fun setEqMode(mode: EqMode) = effects.setEqMode(mode)
    fun updateBand(index: Int, band: ParametricBand) = effects.updateBand(index, band)
    fun addBand(band: ParametricBand): Int = effects.addBand(band)
    fun removeBand(index: Int) = effects.removeBand(index)
    fun applyParametricPreset(preset: ParametricPreset) = effects.applyParametricPreset(preset)

    fun setCompressorEnabled(enabled: Boolean) = effects.setCompressorEnabled(enabled)
    fun setCompressor(params: CompressorParams) = effects.setCompressor(params)
    fun applyCompressorPreset(preset: CompressorPreset) = effects.applyCompressorPreset(preset)

    fun setReverbEnabled(enabled: Boolean) = effects.setReverbEnabled(enabled)
    fun setReverb(params: ReverbParams) = effects.setReverb(params)
    fun applyReverbPreset(preset: ReverbPreset) = effects.applyReverbPreset(preset)

    fun reset(tab: Int) {
        when (tab) {
            TAB_EQ -> effects.resetEq()
            TAB_COMPRESSOR -> effects.resetCompressor()
            else -> effects.resetSpace()
        }
        container.events.show(
            when (tab) {
                TAB_EQ -> t("Equalizer reset")
                TAB_COMPRESSOR -> t("Compressor reset")
                else -> t("Reverb and stereo reset")
            },
        )
    }

    fun savePreset(name: String, parametric: Boolean) {
        if (parametric) {
            effects.saveParametricPreset(name)
            container.events.show(t("Saved preset “{0}”", name.trim()))
            return
        }
        viewModelScope.launch {
            effects.saveCurrentAsPreset(name)
            container.events.show(t("Saved preset “{0}”", name))
        }
    }

    fun deletePreset(preset: EqPreset) {
        val id = preset.id ?: return
        viewModelScope.launch {
            effects.deletePreset(id)
            effects.applyCustom()
            container.events.show(t("Deleted preset “{0}”", preset.name))
        }
    }

    fun deleteParametricPreset(preset: ParametricPreset) {
        effects.deleteParametricPreset(preset.name)
        container.events.show(t("Deleted preset “{0}”", preset.name))
    }

    companion object {
        const val TAB_EQ = 0
        const val TAB_COMPRESSOR = 1
        const val TAB_REVERB = 2
    }
}

/** A preset waiting for delete confirmation: graphic (database) or parametric (settings). */
private sealed interface PendingDelete {
    val name: String

    data class Graphic(val preset: EqPreset) : PendingDelete {
        override val name get() = preset.name
    }

    data class Parametric(val preset: ParametricPreset) : PendingDelete {
        override val name get() = preset.name
    }
}

/**
 * The Sound screen: Equalizer (graphic or parametric), Compressor and Reverb, all run
 * by N Music's own DSP engine. Every tab shows its effect working: the EQ curve over the
 * live spectrum, the compressor's curve and gain-reduction meter, the reverb's shape.
 */
@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val vm = appViewModel { EqualizerViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val userPresets by vm.userPresets.collectAsStateWithLifecycle()
    val parametricPresets by vm.parametricUserPresets.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(EqualizerViewModel.TAB_EQ) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<PendingDelete?>(null) }
    var tempoSheet by remember { mutableStateOf(false) }
    val scrolls = listOf(rememberScrollState(), rememberScrollState(), rememberScrollState())

    val eqShaping = !s.toDspParams().eqIsFlat || abs(s.bassDb) >= 0.05f || abs(s.trebleDb) >= 0.05f
    val spectrum = rememberLiveSpectrum(active = tab == EqualizerViewModel.TAB_EQ && player.isPlaying)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        BackTopBar(
            title = t("Sound"),
            onBack = onBack,
            actions = {
                IconButton(onClick = { vm.reset(tab) }) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = t("Reset this tab"))
                }
                Switch(checked = s.enabled, onCheckedChange = vm::setEnabled, modifier = Modifier.padding(end = 12.dp))
            },
        )

        PillTabs(
            options = listOf(t("Equalizer"), t("Compressor"), t("Reverb")),
            selected = tab,
            onSelect = { tab = it },
            dots = listOf(s.enabled && eqShaping, s.enabled && s.compressor.enabled, s.enabled && s.reverb.enabled),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )

        if (!s.enabled) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t("Sound effects are off. Your music plays untouched."),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.setEnabled(true) }) { Text(t("Turn on")) }
                }
            }
        }

        AnimatedContent(
            targetState = tab,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "soundTab",
        ) { current ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrolls[current])
                    .padding(top = 4.dp, bottom = 24.dp),
            ) {
                when (current) {
                    EqualizerViewModel.TAB_EQ -> EqualizerTab(
                        s = s,
                        vm = vm,
                        userPresets = userPresets,
                        parametricPresets = parametricPresets,
                        spectrum = spectrum,
                        player = player,
                        onSave = { saving = true },
                        onDelete = { confirmDelete = it },
                        onTempo = { tempoSheet = true },
                    )
                    EqualizerViewModel.TAB_COMPRESSOR -> CompressorTab(
                        params = s.compressor,
                        presetName = s.compressorPreset,
                        masterEnabled = s.enabled,
                        onEnabled = vm::setCompressorEnabled,
                        onChange = vm::setCompressor,
                        onPreset = vm::applyCompressorPreset,
                    )
                    else -> {
                        ReverbTab(
                            params = s.reverb,
                            presetName = s.reverbPreset,
                            masterEnabled = s.enabled,
                            onEnabled = vm::setReverbEnabled,
                            onChange = vm::setReverb,
                            onPreset = vm::applyReverbPreset,
                        )
                        StereoPanel(s, vm)
                    }
                }
                Text(
                    t("All processing runs in N Music's own DSP engine (equalizer → compressor → reverb → stereo → limiter), ") +
                        t("so it sounds the same on every device and with speakers, wired, USB and Bluetooth outputs."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (saving) {
        val parametric = s.eqMode == EqMode.PARAMETRIC
        val current = s.activePresetName
        val builtIn = if (parametric) ParametricEq.preset(current) != null else EqPresets.byName(current) != null
        TextInputDialog(
            title = if (parametric) t("Save parametric preset") else t("Save preset"),
            initialValue = if (current == EqPresets.CUSTOM || current == ParametricEq.CUSTOM || builtIn) "" else current,
            placeholder = t("Preset name"),
            onDismiss = { saving = false },
            onConfirm = { name ->
                saving = false
                vm.savePreset(name, parametric)
            },
        )
    }
    confirmDelete?.let { pending ->
        ConfirmDialog(
            title = t("Delete “{0}”?", pending.name),
            message = t("This removes the saved preset. Your current sound stays as it is."),
            confirmLabel = t("Delete"),
            onDismiss = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                when (pending) {
                    is PendingDelete.Graphic -> vm.deletePreset(pending.preset)
                    is PendingDelete.Parametric -> vm.deleteParametricPreset(pending.preset)
                }
            },
        )
    }
    if (tempoSheet) {
        SpeedPitchSheet(speed = player.speed, pitch = player.pitch, onDismiss = { tempoSheet = false })
    }
}

@Composable
private fun EqualizerTab(
    s: EqSettings,
    vm: EqualizerViewModel,
    userPresets: List<EqPreset>,
    parametricPresets: List<ParametricPreset>,
    spectrum: LiveSpectrum,
    player: PlayerState,
    onSave: () -> Unit,
    onDelete: (PendingDelete) -> Unit,
    onTempo: () -> Unit,
) {
    val parametric = s.eqMode == EqMode.PARAMETRIC
    val controlsAlpha = if (s.enabled) 1f else 0.45f
    var selectedBand by rememberSaveable { mutableIntStateOf(0) }
    val bands = s.parametric
    val selected = if (bands.isEmpty()) -1 else selectedBand.coerceIn(0, bands.lastIndex)

    PillTabs(
        options = listOf(t("Graphic · 10 bands"), t("Parametric")),
        selected = if (parametric) 1 else 0,
        onSelect = { vm.setEqMode(if (it == 1) EqMode.PARAMETRIC else EqMode.GRAPHIC) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 6.dp),
    )

    // Curve
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (s.enabled) t(s.activePresetName) else t("Bypassed"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                t("Preamp {0}", formatDb(s.preampDb)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (parametric) {
            ParametricCurve(
                bands = bands,
                selected = selected,
                bassDb = s.bassDb,
                trebleDb = s.trebleDb,
                enabled = s.enabled,
                spectrum = spectrum,
                onSelect = { selectedBand = it },
                onChange = vm::updateBand,
                onAdd = { f, g ->
                    val index = vm.addBand(ParametricBand(FilterType.BELL, f, g, 1f))
                    if (index >= 0) selectedBand = index
                },
            )
            Caption(t("Drag a point to shape the sound · tap empty space to add a band · double-tap a point to flatten it"))
        } else {
            ResponseCurve(s.toDspParams(), spectrum = spectrum)
        }
    }

    // Presets for the active equalizer
    val selectedGraphicUser = userPresets.firstOrNull { it.name == s.presetName }
    val selectedParametricUser = parametricPresets.firstOrNull { it.name == s.parametricPreset }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(t("Presets"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        val deletable = if (parametric) selectedParametricUser?.let { PendingDelete.Parametric(it) } else selectedGraphicUser?.let { PendingDelete.Graphic(it) }
        if (deletable != null) {
            TextButton(onClick = { onDelete(deletable) }) {
                Icon(Icons.Rounded.Delete, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(t("Delete"))
            }
        }
        TextButton(onClick = onSave) {
            Icon(Icons.Rounded.Save, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(t("Save"))
        }
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (parametric) {
            items(ParametricEq.presets, key = { "p:${it.name}" }) { preset ->
                PresetChip(preset.name, selected = s.parametricPreset == preset.name) {
                    vm.applyParametricPreset(preset)
                    selectedBand = 0
                }
            }
            item(key = "p:custom") { PresetChip(ParametricEq.CUSTOM, selected = s.parametricPreset == ParametricEq.CUSTOM) {} }
            items(parametricPresets, key = { "pu:${it.name}" }) { preset ->
                PresetChip("★ ${preset.name}", selected = s.parametricPreset == preset.name) {
                    vm.applyParametricPreset(preset)
                    selectedBand = 0
                }
            }
        } else {
            items(EqPresets.builtIn, key = { "b:${it.name}" }) { preset ->
                PresetChip(preset.name, selected = s.presetName == preset.name) { vm.applyPreset(preset) }
            }
            item(key = "custom") { PresetChip(EqPresets.CUSTOM, selected = s.presetName == EqPresets.CUSTOM) { vm.applyCustom() } }
            items(userPresets, key = { "u:${it.id}" }) { preset ->
                PresetChip("★ ${preset.name}", selected = s.presetName == preset.name) { vm.applyPreset(preset) }
            }
        }
    }

    if (parametric) {
        Spacer(Modifier.height(8.dp))
        BandChips(
            bands = bands,
            selected = selected,
            enabled = s.enabled,
            onSelect = { selectedBand = it },
            onAdd = {
                val index = vm.addBand(ParametricBand(FilterType.BELL, freeFrequency(bands), 0f, 1f))
                if (index >= 0) selectedBand = index
            },
        )
        Panel(Modifier.alpha(controlsAlpha)) {
            if (selected < 0) {
                Text(t("No bands yet"), style = MaterialTheme.typography.titleMedium)
                Caption(t("Tap the graph where you want to change the sound, or use Add band."))
            } else {
                BandEditor(
                    index = selected,
                    band = bands[selected],
                    enabled = s.enabled,
                    onChange = { vm.updateBand(selected, it) },
                    onRemove = {
                        vm.removeBand(selected)
                        selectedBand = (selected - 1).coerceAtLeast(0)
                    },
                )
            }
        }
    } else {
        GraphicFaders(s, vm, Modifier.alpha(controlsAlpha))
    }

    // Tone
    Panel(Modifier.alpha(controlsAlpha)) {
        Text(t("Tone"), style = MaterialTheme.typography.titleMedium)
        LabeledSlider(t("Preamp"), formatDb(s.preampDb), s.preampDb, -12f..12f, vm::setPreamp)
        LabeledSlider(t("Bass boost (shelf 120 Hz)"), formatDb(s.bassDb), s.bassDb, -12f..12f, vm::setBass)
        LabeledSlider(t("Treble boost (shelf 6 kHz)"), formatDb(s.trebleDb), s.trebleDb, -12f..12f, vm::setTreble)
        Caption(t("Lower the preamp when boosting to keep headroom; a soft limiter prevents harsh clipping."))
    }

    // Tempo & pitch
    Panel(Modifier.clickable(onClick = onTempo)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t("Tempo & pitch"), style = MaterialTheme.typography.titleMedium)
                Text(
                    String.format(Locale.US, "Speed %.2f× • Pitch %+.0f st", player.speed, 12 * kotlin.math.ln(player.pitch.toDouble()) / kotlin.math.ln(2.0)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GraphicFaders(s: EqSettings, vm: EqualizerViewModel, modifier: Modifier = Modifier) {
    Panel(modifier) {
        Text(t("10-band graphic EQ"), style = MaterialTheme.typography.titleMedium)
        Text(
            t("Drag a fader • tap to set • double-tap for 0 dB"),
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
                        label = t("{0} Hz", EqDesign.BAND_LABELS[band]),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                    )
                    Text(
                        EqDesign.BAND_LABELS[band],
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun StereoPanel(s: EqSettings, vm: EqualizerViewModel) {
    Panel(Modifier.alpha(if (s.enabled) 1f else 0.45f)) {
        Text(t("Stereo"), style = MaterialTheme.typography.titleMedium)
        val balanceLabel = when {
            abs(s.balance) < 0.01f -> t("Centre")
            s.balance < 0 -> "L ${(-s.balance * 100).roundToInt()}%"
            else -> "R ${(s.balance * 100).roundToInt()}%"
        }
        LabeledSlider(t("Balance"), balanceLabel, s.balance, -1f..1f, vm::setBalance)
        val widthLabel = when {
            s.mono -> t("Mono")
            abs(s.stereoWidth - 1f) < 0.01f -> t("Normal")
            else -> "${(s.stereoWidth * 100).roundToInt()}%"
        }
        LabeledSlider(t("Stereo width"), widthLabel, s.stereoWidth, 0f..2f, vm::setWidth, enabled = !s.mono)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(t("Mono mix"), style = MaterialTheme.typography.bodyLarge)
                Text(
                    t("Sum left and right — useful with one earbud"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = s.mono, onCheckedChange = vm::setMono)
        }
    }
}
