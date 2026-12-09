package com.resono.player.audio

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.resono.player.audio.dsp.DspParams
import com.resono.player.audio.dsp.EqDesign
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
    )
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
    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings.asStateFlow()

    val userPresets: Flow<List<EqPreset>> = presetDao.observeAll().map { rows ->
        rows.map { EqPreset(it.name, parseGains(it.gains), it.preampDb, it.bassDb, it.trebleDb, it.id) }
    }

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
    }

    init {
        scope.launch {
            _settings.value = read(store.safeData().first())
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
    )

    /** Reads the stored settings again (after a backup was restored into the store). */
    suspend fun reload() {
        _settings.value = read(store.safeData().first())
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

    /** Resets the EQ, tone and spatial controls (keeps the on/off switch). */
    fun reset() = _settings.update { EqSettings(enabled = it.enabled, customGains = it.customGains) }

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
        }
    }

    private fun parseGains(csv: String): List<Float> {
        val values = csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
        return List(EqDesign.BAND_COUNT) { i -> values.getOrElse(i) { 0f } }
    }
}
