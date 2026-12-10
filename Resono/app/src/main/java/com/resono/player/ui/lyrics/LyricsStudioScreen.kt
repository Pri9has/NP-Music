package com.resono.player.ui.lyrics

import com.resono.player.i18n.t
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.domain.model.LyricLine
import com.resono.player.domain.model.LyricWord
import com.resono.player.domain.model.LyricsAlign
import com.resono.player.domain.model.LyricsBackground
import com.resono.player.domain.model.LyricsDisplayStyle
import com.resono.player.domain.model.LyricsFont
import com.resono.player.domain.model.LyricsHighlight
import com.resono.player.domain.model.LyricsSettings
import com.resono.player.domain.model.LyricsWeight
import com.resono.player.domain.model.ParsedLyrics
import com.resono.player.ui.components.BackTopBar
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.LocalArtworkVersions
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private val TEXT_COLORS = listOf<Long>(
    LyricsSettings.COLOR_AUTO, LyricsSettings.COLOR_ACCENT, 0xFFFFFFFF, 0xFFFFE9A8, 0xFFF5B544,
    0xFFFF6F61, 0xFF4FD1A5, 0xFF5AB8FF, 0xFFA88BFF, 0xFFFF7AB6, 0xFF111111,
)
private val INACTIVE_COLORS = listOf<Long>(
    LyricsSettings.COLOR_AUTO_DIM, 0x73FFFFFF, 0x40FFFFFF, 0x66A0A0B0, 0x66F5B544, 0x735AB8FF, 0x73000000,
)

/** Original sample text for the preview (not real song lyrics). */
private val DEMO_TEXT = listOf(
    "Every word lights up in time",
    "Your colours, your font, your pace",
    "Lines glide as the music plays",
    "Pick a look and tap Apply",
    "Then swipe left on the cover",
)
private const val DEMO_LINE_MS = 3_000L
private val DEMO_LYRICS: ParsedLyrics = ParsedLyrics(
    lines = DEMO_TEXT.mapIndexed { i, english -> val text = t(english)
        val start = i * DEMO_LINE_MS
        val words = text.split(' ')
        val step = (DEMO_LINE_MS * 0.8 / words.size).toLong()
        LyricLine(start, text, words.mapIndexed { w, word -> LyricWord(start + w * step, "$word ") })
    },
    synced = true,
)

/** Lyrics Style Settings: customise how lyrics look in every lyrics mode, with a live preview, then apply. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsStudioScreen(onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val saved by container.settings.lyrics.collectAsStateWithLifecycle(initialValue = null)
    val playerState by container.player.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val current = saved ?: return
    var draft by remember(current) { mutableStateOf(current) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val dirty = draft != current
    BackHandler(enabled = dirty) { confirmDiscard = true }

    // Looping demo clock for the preview.
    val previewPosition = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) {
            withFrameNanos { now ->
                if (start < 0) start = now
                previewPosition.longValue = ((now - start) / 1_000_000) % (DEMO_TEXT.size * DEMO_LINE_MS)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        BackTopBar(
            title = t("Lyrics Style Settings"),
            onBack = { if (dirty) confirmDiscard = true else onBack() },
            actions = { TextButton(onClick = { draft = LyricsSettings() }) { Text(t("Defaults")) } },
        )

        // Live preview
        val scheme = MaterialTheme.colorScheme
        Box(
            Modifier
                .fillMaxWidth()
                .height(250.dp)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.22f), scheme.background)))
                .border(BorderStroke(1.dp, scheme.outline.copy(alpha = 0.4f)), RoundedCornerShape(24.dp)),
        ) {
            LyricsDisplay(
                lyrics = DEMO_LYRICS,
                settings = draft,
                position = previewPosition,
                artworkSongId = playerState.current?.songId,
                artworkVersion = playerState.current?.songId?.let { LocalArtworkVersions.current[it] } ?: 0L,
                modifier = Modifier.fillMaxSize(),
            )
            Text(
                "PREVIEW",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        ) {
            item { Section(t("Display style")) }
            item {
                Options(LyricsDisplayStyle.entries, draft.style, { it.label }) { draft = draft.copy(style = it) }
                Text(t(draft.style.description), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            item { Section(t("Font")) }
            item { Options(LyricsFont.entries, draft.font, { it.label }) { draft = draft.copy(font = it) } }
            item {
                SliderRow(t("Size"), t("{0} sp", draft.sizeSp.roundToInt()), draft.sizeSp, 16f..40f) { draft = draft.copy(sizeSp = it.roundToInt().toFloat()) }
            }
            item { Section(t("Weight")) }
            item { Options(LyricsWeight.entries, draft.weight, { it.label }) { draft = draft.copy(weight = it) } }
            item { Section(t("Colours")) }
            item { ColorRow(t("Active line"), TEXT_COLORS, draft.activeColor) { draft = draft.copy(activeColor = it) } }
            item { ColorRow(t("Inactive lines"), INACTIVE_COLORS, draft.inactiveColor) { draft = draft.copy(inactiveColor = it) } }
            item { ColorRow(t("Font colour (lyrics without timing)"), TEXT_COLORS, draft.textColor) { draft = draft.copy(textColor = it) } }
            item { Section(t("Layout")) }
            item { Options(LyricsAlign.entries, draft.align, { it.label }) { draft = draft.copy(align = it) } }
            item {
                SliderRow(t("Line spacing"), String.format(Locale.US, "%.2f×", draft.lineSpacing), draft.lineSpacing, 1f..2.2f) {
                    draft = draft.copy(lineSpacing = (it * 20).roundToInt() / 20f)
                }
            }
            item { Section(t("Background")) }
            item { Options(LyricsBackground.entries, draft.background, { it.label }) { draft = draft.copy(background = it) } }
            if (draft.style == LyricsDisplayStyle.ZOOM) {
                item { Section(t("Zoom Motion")) }
                item {
                    SliderRow(t("Transition duration"), t("{0} ms", draft.zoomTransitionMs), draft.zoomTransitionMs.toFloat(), 200f..1500f) {
                        draft = draft.copy(zoomTransitionMs = ((it / 50).roundToInt() * 50))
                    }
                }
                item {
                    SliderRow(t("Zoom in speed"), String.format(Locale.US, "%.1f×", draft.zoomInSpeed), draft.zoomInSpeed, 0.5f..2f) {
                        draft = draft.copy(zoomInSpeed = (it * 10).roundToInt() / 10f)
                    }
                }
                item {
                    SliderRow(t("Zoom out speed"), String.format(Locale.US, "%.1f×", draft.zoomOutSpeed), draft.zoomOutSpeed, 0.5f..2f) {
                        draft = draft.copy(zoomOutSpeed = (it * 10).roundToInt() / 10f)
                    }
                    Text(
                        t("Text colour is the Active line colour; glow follows Glow intensity."),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            item { Section(t("Animation")) }
            item {
                SliderRow(t("Speed"), String.format(Locale.US, "%.1f×", draft.animationSpeed), draft.animationSpeed, 0.5f..2f) {
                    draft = draft.copy(animationSpeed = (it * 10).roundToInt() / 10f)
                }
            }
            item { Text(t("Highlight effect"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)) }
            item { Options(LyricsHighlight.entries, draft.highlight, { it.label }) { draft = draft.copy(highlight = it) } }
            item {
                SliderRow(t("Glow intensity"), "${(draft.glowIntensity * 100).roundToInt()} %", draft.glowIntensity, 0f..1f) {
                    draft = draft.copy(glowIntensity = (it * 20).roundToInt() / 20f)
                }
                Text(
                    t("Used by the Glow highlight, Neon Pulse and Zoom Motion."),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            item { Section(t("More")) }
            item {
                ToggleRow(t("Lock screen lyrics"), t("Shows the current synced line in place of the artist on the lock screen and media notification. Car displays and scrobbler apps see it too."), draft.lockScreen) {
                    draft = draft.copy(lockScreen = it)
                }
            }
            item {
                ToggleRow(t("Find lyrics automatically"), t("Search LRCLIB when you open lyrics for a song without any"), draft.autoSearch) {
                    draft = draft.copy(autoSearch = it)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { draft = current }, enabled = dirty, modifier = Modifier.weight(1f)) { Text(t("Undo changes")) }
            Button(
                onClick = {
                    val toSave = draft
                    scope.launch {
                        container.settings.saveLyrics(toSave)
                        container.events.show(t("Lyrics style applied"))
                    }
                },
                enabled = dirty,
                modifier = Modifier.weight(1f),
            ) { Text(t("Apply")) }
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = t("Discard changes?"),
            message = t("Your style changes haven't been applied."),
            confirmLabel = t("Discard"),
            onDismiss = { confirmDiscard = false },
            onConfirm = {
                confirmDiscard = false
                onBack()
            },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Options(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(t(label(option))) })
        }
    }
}

@Composable
private fun SliderRow(label: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(top = 4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorRow(label: String, options: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                val color = when (option) {
                    LyricsSettings.COLOR_ACCENT -> scheme.primary
                    LyricsSettings.COLOR_AUTO -> scheme.onBackground
                    LyricsSettings.COLOR_AUTO_DIM -> scheme.onBackground.copy(alpha = 0.4f)
                    else -> Color(option)
                }
                val isSelected = option == selected
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(BorderStroke(if (isSelected) 3.dp else 1.dp, if (isSelected) scheme.primary else scheme.outline), CircleShape)
                        .clickable { onSelect(option) },
                    contentAlignment = Alignment.Center,
                ) {
                    val tag = when (option) {
                        LyricsSettings.COLOR_AUTO, LyricsSettings.COLOR_AUTO_DIM -> "A"
                        LyricsSettings.COLOR_ACCENT -> "★"
                        else -> null
                    }
                    when {
                        isSelected -> Icon(Icons.Rounded.Check, contentDescription = t("Selected"), tint = scheme.background, modifier = Modifier.size(16.dp))
                        tag != null -> Text(tag, color = scheme.background, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
