package com.resono.player.audio

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.resono.player.audio.dsp.CompressorParams
import com.resono.player.audio.dsp.CompressorPreset
import com.resono.player.audio.dsp.CompressorPresets
import com.resono.player.audio.dsp.DspParams
import com.resono.player.audio.dsp.EqDesign
import com.resono.player.audio.dsp.EqMode
import com.resono.player.audio.dsp.ParametricBand
import com.resono.player.audio.dsp.ParametricEq
import com.resono.player.audio.dsp.ParametricPreset
import com.resono.player.audio.dsp.ReverbParams
import com.resono.player.audio.dsp.ReverbPreset
import com.resono.player.audio.dsp.ReverbPresets
import com.resono.player.data.db.EqPresetDao
import com.resono.player.data.db.EqPresetEntity
import com.resono.player.data.repo.safeData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class EqPreset(
    val name: String,
    val gains: List<Float>,
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    /** Database id for user presets, null for built-ins. */
    val id: Long? = null,
)

object EqPresets {
    const val CUSTOM = "Custom"

    val builtIn: List<EqPreset> = listOf(
        EqPreset("Normal", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Acoustic", listOf(4f, 4f, 3f, 1f, 1.5f, 1.5f, 3f, 3.5f, 3f, 2f), preampDb = -3f),
        EqPreset("Bass Boost", listOf(6f, 5f, 4f, 2f, 0.5f, 0f, 0f, 0f, 0f, 0f), preampDb = -4f),
        EqPreset("Deep Bass", listOf(8f, 7f, 5f, 2f, 0f, -1f, -1f, 0f, 0f, 0f), preampDb = -6f),
        EqPreset("Rock", listOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 4.5f), preampDb = -3f),
        EqPreset("Pop", listOf(-1f, 1f, 3f, 4f, 4f, 2f, 0f, -1f, -1f, -1f), preampDb = -3f),
        EqPreset("Classical", listOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f), preampDb = -2f),
        EqPreset("Jazz", listOf(3f, 2f, 1f, 2f, -1.5f, -1.5f, 0f, 1f, 2f, 3f), preampDb = -2f),
        EqPreset("Dance", listOf(6f, 5f, 2f, 0f, 0f, -2f, -2f, 0f, 4f, 4f), preampDb = -4f),
        EqPreset("Electronic", listOf(4f, 3.5f, 1f, 0f, -2f, 2f, 1f, 1.5f, 4f, 5f), preampDb = -3f),
        EqPreset("Hip-Hop", listOf(5f, 4f, 1.5f, 3f, -1f, -1f, 1.5f, -0.5f, 2f, 3f), preampDb = -3f),
        EqPreset("Vocal", listOf(-2f, -3f, -3f, 1f, 4f, 4f, 3f, 1f, 0f, -2f), preampDb = -2f),
        EqPreset("Podcast", listOf(-6f, -4f, -1f, 1f, 3f, 4f, 3f, 1f, -1f, -3f), preampDb = -2f),
        EqPreset("Treble Boost", listOf(0f, 0f, 0f, 0f, 0f, 1f, 3f, 5f, 6f, 7f), preampDb = -4f),
    )

    fun byName(name: String): EqPreset? = builtIn.firstOrNull { it.name == name }
}

data class EqSettings(
    val enabled: Boolean = true,
    val gains: List<Float> = List(EqDesign.BAND_COUNT) { 0f },
    val customGains: List<Float> = List(EqDesign.BAND_COUNT) { 0f },
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val balance: Float = 0f,
    val stereoWidth: Float = 1f,
    val mono: Boolean = false,
    val presetName: String = "Normal",
    val eqMode: EqMode = EqMode.GRAPHIC,
    val parametric: List<ParametricBand> = ParametricEq.DEFAULT_BANDS,
    val parametricPreset: String = "Flat",
    val compressor: CompressorParams = DEFAULT_COMPRESSOR,
    val compressorPreset: String = DEFAULT_COMPRESSOR_PRESET,
    val reverb: ReverbParams = DEFAULT_REVERB,
    val reverbPreset: String = DEFAULT_REVERB_PRESET,
) {
    fun toDspParams() = DspParams(
        enabled = enabled,
        bandGainsDb = gains.toFloatArray(),
        preampDb = preampDb,
        bassDb = bassDb,
        trebleDb = trebleDb,
        balance = balance,
        stereoWidth = stereoWidth,
        mono = mono,
        eqMode = eqMode,
        parametric = parametric,
        compressor = compressor,
        reverb = reverb,
    )

    /** Name shown for the active equalizer's preset. */
    val activePresetName: String get() = if (eqMode == EqMode.PARAMETRIC) parametricPreset else presetName

    companion object {
        /** Off until switched on; when it is, it starts as the gentlest preset. */
        const val DEFAULT_COMPRESSOR_PRESET = "Gentle"
        val DEFAULT_COMPRESSOR: CompressorParams = CompressorPresets.byName(DEFAULT_COMPRESSOR_PRESET)!!.params.copy(enabled = false)
        const val DEFAULT_REVERB_PRESET = "Studio"
        val DEFAULT_REVERB: ReverbParams = ReverbPresets.byName(DEFAULT_REVERB_PRESET)!!.params.copy(enabled = false)
    }
}

/**
 * Single source of truth for the equaliser and effects. Updates are pushed to the
 * playback service immediately (it collects [settings]) and persisted shortly after.
 */
class AudioEffectsRepository(
    private val store: DataStore<Preferences>,
    private val presetDao: EqPresetDao,
    scope: CoroutineScope,
) {
    private val saveScope = scope
    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings.asStateFlow()

    val userPresets: Flow<List<EqPreset>> = presetDao.observeAll().map { rows ->
        rows.map { EqPreset(it.name, parseGains(it.gains), it.preampDb, it.bassDb, it.trebleDb, it.id) }
    }

    private val _parametricUserPresets = MutableStateFlow<List<ParametricPreset>>(emptyList())

    /** Parametric presets the user saved (kept in the same settings store, so backups include them). */
    val parametricUserPresets: StateFlow<List<ParametricPreset>> = _parametricUserPresets.asStateFlow()

    private object Keys {
        val ENABLED = booleanPreferencesKey("eq_enabled")
        val GAINS = stringPreferencesKey("eq_gains")
        val CUSTOM_GAINS = stringPreferencesKey("eq_custom_gains")
        val PREAMP = floatPreferencesKey("eq_preamp")
        val BASS = floatPreferencesKey("eq_bass")
        val TREBLE = floatPreferencesKey("eq_treble")
        val BALANCE = floatPreferencesKey("balance")
        val WIDTH = floatPreferencesKey("stereo_width")
        val MONO = booleanPreferencesKey("mono")
        val PRESET = stringPreferencesKey("eq_preset")
        val EQ_MODE = stringPreferencesKey("eq_mode")
        val PEQ_BANDS = stringPreferencesKey("peq_bands")
        val PEQ_PRESET = stringPreferencesKey("peq_preset")
        val PEQ_USER_PRESETS = stringPreferencesKey("peq_user_presets")
        val COMP_ENABLED = booleanPreferencesKey("comp_enabled")
        val COMP_THRESHOLD = floatPreferencesKey("comp_threshold")
        val COMP_RATIO = floatPreferencesKey("comp_ratio")
        val COMP_ATTACK = floatPreferencesKey("comp_attack")
        val COMP_RELEASE = floatPreferencesKey("comp_release")
        val COMP_KNEE = floatPreferencesKey("comp_knee")
        val COMP_MAKEUP = floatPreferencesKey("comp_makeup")
        val COMP_AUTO_MAKEUP = booleanPreferencesKey("comp_auto_makeup")
        val COMP_PRESET = stringPreferencesKey("comp_preset")
        val REV_ENABLED = booleanPreferencesKey("reverb_enabled")
        val REV_MIX = floatPreferencesKey("reverb_mix")
        val REV_ROOM = floatPreferencesKey("reverb_room")
        val REV_DAMPING = floatPreferencesKey("reverb_damping")
        val REV_PREDELAY = floatPreferencesKey("reverb_predelay")
        val REV_WIDTH = floatPreferencesKey("reverb_width")
        val REV_PRESET = stringPreferencesKey("reverb_preset")
    }

    init {
        scope.launch {
            val stored = store.safeData().first()
            _settings.value = read(stored)
            _parametricUserPresets.value = decodeUserPresets(stored[Keys.PEQ_USER_PRESETS])
            // Persist after the user stops moving a control for a moment.
            _settings.drop(1).collectLatest { s ->
                delay(400)
                save(s)
            }
        }
    }

    private fun read(p: Preferences) = EqSettings(
        enabled = p[Keys.ENABLED] ?: true,
        gains = p[Keys.GAINS]?.let(::parseGains) ?: List(EqDesign.BAND_COUNT) { 0f },
        customGains = p[Keys.CUSTOM_GAINS]?.let(::parseGains) ?: List(EqDesign.BAND_COUNT) { 0f },
        preampDb = p[Keys.PREAMP] ?: 0f,
        bassDb = p[Keys.BASS] ?: 0f,
        trebleDb = p[Keys.TREBLE] ?: 0f,
        balance = p[Keys.BALANCE] ?: 0f,
        stereoWidth = p[Keys.WIDTH] ?: 1f,
        mono = p[Keys.MONO] ?: false,
        presetName = p[Keys.PRESET] ?: "Normal",
        eqMode = EqMode.entries.firstOrNull { it.name == p[Keys.EQ_MODE] } ?: EqMode.GRAPHIC,
        parametric = ParametricEq.decode(p[Keys.PEQ_BANDS]) ?: ParametricEq.DEFAULT_BANDS,
        parametricPreset = p[Keys.PEQ_PRESET] ?: "Flat",
        compressor = EqSettings.DEFAULT_COMPRESSOR.let { d ->
            CompressorParams.clamp(
                CompressorParams(
                    enabled = p[Keys.COMP_ENABLED] ?: d.enabled,
                    thresholdDb = p[Keys.COMP_THRESHOLD] ?: d.thresholdDb,
                    ratio = p[Keys.COMP_RATIO] ?: d.ratio,
                    attackMs = p[Keys.COMP_ATTACK] ?: d.attackMs,
                    releaseMs = p[Keys.COMP_RELEASE] ?: d.releaseMs,
                    kneeDb = p[Keys.COMP_KNEE] ?: d.kneeDb,
                    makeupDb = p[Keys.COMP_MAKEUP] ?: d.makeupDb,
                    autoMakeup = p[Keys.COMP_AUTO_MAKEUP] ?: d.autoMakeup,
                ),
            )
        },
        compressorPreset = p[Keys.COMP_PRESET] ?: EqSettings.DEFAULT_COMPRESSOR_PRESET,
        reverb = EqSettings.DEFAULT_REVERB.let { d ->
            ReverbParams.clamp(
                ReverbParams(
                    enabled = p[Keys.REV_ENABLED] ?: d.enabled,
                    mix = p[Keys.REV_MIX] ?: d.mix,
                    roomSize = p[Keys.REV_ROOM] ?: d.roomSize,
                    damping = p[Keys.REV_DAMPING] ?: d.damping,
                    preDelayMs = p[Keys.REV_PREDELAY] ?: d.preDelayMs,
                    width = p[Keys.REV_WIDTH] ?: d.width,
                ),
            )
        },
        reverbPreset = p[Keys.REV_PRESET] ?: EqSettings.DEFAULT_REVERB_PRESET,
    )

    /** Reads the stored settings again (after a backup was restored into the store). */
    suspend fun reload() {
        val stored = store.safeData().first()
        _settings.value = read(stored)
        _parametricUserPresets.value = decodeUserPresets(stored[Keys.PEQ_USER_PRESETS])
    }

    /** Adds presets from a backup, skipping names that already exist; returns how many were added. */
    suspend fun importPresets(presets: List<EqPresetEntity>): Int = withContext(Dispatchers.IO) {
        val existing = presetDao.getAll().map { it.name.lowercase() }.toMutableSet()
        var added = 0
        for (preset in presets) {
            if (preset.name.isBlank() || !existing.add(preset.name.lowercase())) continue
            presetDao.insert(preset.copy(id = 0))
            added++
        }
        added
    }

    suspend fun exportPresets(): List<EqPresetEntity> = withContext(Dispatchers.IO) { presetDao.getAll() }

    fun setEnabled(enabled: Boolean) = _settings.update { it.copy(enabled = enabled) }

    fun setBandGain(band: Int, gainDb: Float) = _settings.update { s ->
        val gains = s.gains.toMutableList().also { it[band] = gainDb.coerceIn(-EqDesign.MAX_GAIN_DB, EqDesign.MAX_GAIN_DB) }
        s.copy(gains = gains, customGains = gains, presetName = EqPresets.CUSTOM)
    }

    fun applyPreset(preset: EqPreset) = _settings.update {
        it.copy(gains = preset.gains, preampDb = preset.preampDb, bassDb = preset.bassDb, trebleDb = preset.trebleDb, presetName = preset.name)
    }

    fun applyCustom() = _settings.update { it.copy(gains = it.customGains, presetName = EqPresets.CUSTOM) }

    fun setPreamp(db: Float) = _settings.update { it.copy(preampDb = db) }
    fun setBass(db: Float) = _settings.update { it.copy(bassDb = db) }
    fun setTreble(db: Float) = _settings.update { it.copy(trebleDb = db) }
    fun setBalance(value: Float) = _settings.update { it.copy(balance = value.coerceIn(-1f, 1f)) }
    fun setStereoWidth(value: Float) = _settings.update { it.copy(stereoWidth = value.coerceIn(0f, 2f)) }
    fun setMono(enabled: Boolean) = _settings.update { it.copy(mono = enabled) }

    // region Parametric EQ

    fun setEqMode(mode: EqMode) = _settings.update { it.copy(eqMode = mode) }

    fun updateBand(index: Int, band: ParametricBand) = _settings.update { s ->
        if (index !in s.parametric.indices) return@update s
        val bands = s.parametric.toMutableList().also { it[index] = ParametricEq.clamp(band) }
        s.copy(parametric = bands, parametricPreset = ParametricEq.CUSTOM)
    }

    /** Adds a band and returns its index, or -1 when all bands are in use. */
    fun addBand(band: ParametricBand): Int {
        var index = -1
        _settings.update { s ->
            if (s.parametric.size >= ParametricEq.MAX_BANDS) return@update s
            index = s.parametric.size
            s.copy(parametric = s.parametric + ParametricEq.clamp(band), parametricPreset = ParametricEq.CUSTOM)
        }
        return index
    }

    fun removeBand(index: Int) = _settings.update { s ->
        if (index !in s.parametric.indices) return@update s
        s.copy(parametric = s.parametric.filterIndexed { i, _ -> i != index }, parametricPreset = ParametricEq.CUSTOM)
    }

    fun applyParametricPreset(preset: ParametricPreset) = _settings.update {
        it.copy(parametric = preset.bands, preampDb = preset.preampDb, parametricPreset = preset.name)
    }

    /** Saves the current parametric bands (and preamp) under [name], replacing a preset of the same name. */
    fun saveParametricPreset(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val s = _settings.value
        val preset = ParametricPreset(clean, s.parametric, s.preampDb)
        _parametricUserPresets.update { list -> list.filterNot { it.name.equals(clean, ignoreCase = true) } + preset }
        _settings.update { it.copy(parametricPreset = clean) }
        persistUserPresets()
    }

    fun deleteParametricPreset(name: String) {
        _parametricUserPresets.update { list -> list.filterNot { it.name == name } }
        _settings.update { if (it.parametricPreset == name) it.copy(parametricPreset = ParametricEq.CUSTOM) else it }
        persistUserPresets()
    }

    private fun persistUserPresets() {
        val text = encodeUserPresets(_parametricUserPresets.value)
        saveScope.launch { store.edit { it[Keys.PEQ_USER_PRESETS] = text } }
    }

    // endregion

    // region Compressor and reverb

    fun setCompressorEnabled(enabled: Boolean) = _settings.update { it.copy(compressor = it.compressor.copy(enabled = enabled)) }

    /** A control was moved: the sound is now custom unless it matches a preset exactly. */
    fun setCompressor(params: CompressorParams) = _settings.update { s ->
        val clamped = CompressorParams.clamp(params)
        val match = CompressorPresets.all.firstOrNull { it.params.copy(enabled = clamped.enabled) == clamped }
        s.copy(compressor = clamped, compressorPreset = match?.name ?: CompressorPresets.CUSTOM)
    }

    fun applyCompressorPreset(preset: CompressorPreset) = _settings.update {
        it.copy(compressor = preset.params.copy(enabled = true), compressorPreset = preset.name)
    }

    fun setReverbEnabled(enabled: Boolean) = _settings.update { it.copy(reverb = it.reverb.copy(enabled = enabled)) }

    fun setReverb(params: ReverbParams) = _settings.update { s ->
        val clamped = ReverbParams.clamp(params)
        val match = ReverbPresets.all.firstOrNull { it.params.copy(enabled = clamped.enabled) == clamped }
        s.copy(reverb = clamped, reverbPreset = match?.name ?: ReverbPresets.CUSTOM)
    }

    fun applyReverbPreset(preset: ReverbPreset) = _settings.update {
        it.copy(reverb = preset.params.copy(enabled = true), reverbPreset = preset.name)
    }

    // endregion

    // region Reset

    /** Resets everything except the on/off switch and the saved custom fader positions. */
    fun reset() = _settings.update { EqSettings(enabled = it.enabled, customGains = it.customGains, eqMode = it.eqMode) }

    /** Resets the equalizer (graphic and parametric) and tone; keeps the chosen equalizer mode. */
    fun resetEq() = _settings.update {
        val d = EqSettings()
        it.copy(gains = d.gains, presetName = d.presetName, parametric = d.parametric, parametricPreset = d.parametricPreset,
            preampDb = 0f, bassDb = 0f, trebleDb = 0f)
    }

    fun resetCompressor() = _settings.update {
        it.copy(compressor = EqSettings.DEFAULT_COMPRESSOR, compressorPreset = EqSettings.DEFAULT_COMPRESSOR_PRESET)
    }

    /** Resets reverb and the stereo controls. */
    fun resetSpace() = _settings.update {
        it.copy(reverb = EqSettings.DEFAULT_REVERB, reverbPreset = EqSettings.DEFAULT_REVERB_PRESET, balance = 0f, stereoWidth = 1f, mono = false)
    }

    // endregion

    suspend fun saveCurrentAsPreset(name: String) = withContext(Dispatchers.IO) {
        val s = _settings.value
        presetDao.insert(
            EqPresetEntity(
                name = name.trim(),
                gains = s.gains.joinToString(","),
                preampDb = s.preampDb,
                bassDb = s.bassDb,
                trebleDb = s.trebleDb,
            ),
        )
        _settings.update { it.copy(presetName = name.trim()) }
    }

    suspend fun deletePreset(id: Long) = withContext(Dispatchers.IO) { presetDao.delete(id) }

    private suspend fun save(s: EqSettings) {
        store.edit { p ->
            p[Keys.ENABLED] = s.enabled
            p[Keys.GAINS] = s.gains.joinToString(",")
            p[Keys.CUSTOM_GAINS] = s.customGains.joinToString(",")
            p[Keys.PREAMP] = s.preampDb
            p[Keys.BASS] = s.bassDb
            p[Keys.TREBLE] = s.trebleDb
            p[Keys.BALANCE] = s.balance
            p[Keys.WIDTH] = s.stereoWidth
            p[Keys.MONO] = s.mono
            p[Keys.PRESET] = s.presetName
            p[Keys.EQ_MODE] = s.eqMode.name
            p[Keys.PEQ_BANDS] = ParametricEq.encode(s.parametric)
            p[Keys.PEQ_PRESET] = s.parametricPreset
            p[Keys.COMP_ENABLED] = s.compressor.enabled
            p[Keys.COMP_THRESHOLD] = s.compressor.thresholdDb
            p[Keys.COMP_RATIO] = s.compressor.ratio
            p[Keys.COMP_ATTACK] = s.compressor.attackMs
            p[Keys.COMP_RELEASE] = s.compressor.releaseMs
            p[Keys.COMP_KNEE] = s.compressor.kneeDb
            p[Keys.COMP_MAKEUP] = s.compressor.makeupDb
            p[Keys.COMP_AUTO_MAKEUP] = s.compressor.autoMakeup
            p[Keys.COMP_PRESET] = s.compressorPreset
            p[Keys.REV_ENABLED] = s.reverb.enabled
            p[Keys.REV_MIX] = s.reverb.mix
            p[Keys.REV_ROOM] = s.reverb.roomSize
            p[Keys.REV_DAMPING] = s.reverb.damping
            p[Keys.REV_PREDELAY] = s.reverb.preDelayMs
            p[Keys.REV_WIDTH] = s.reverb.width
            p[Keys.REV_PRESET] = s.reverbPreset
        }
    }

    private fun encodeUserPresets(presets: List<ParametricPreset>): String = JSONArray().apply {
        presets.forEach { put(JSONObject().put("name", it.name).put("bands", ParametricEq.encode(it.bands)).put("preamp", it.preampDb.toDouble())) }
    }.toString()

    private fun decodeUserPresets(text: String?): List<ParametricPreset> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name").trim()
                val bands = ParametricEq.decode(o.optString("bands"))
                if (name.isEmpty() || bands == null) null else ParametricPreset(name, bands, o.optDouble("preamp", 0.0).toFloat())
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private fun parseGains(csv: String): List<Float> {
        val values = csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
        return List(EqDesign.BAND_COUNT) { i -> values.getOrElse(i) { 0f } }
    }
}
