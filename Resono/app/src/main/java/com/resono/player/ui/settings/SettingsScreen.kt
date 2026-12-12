package com.resono.player.ui.settings

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.material3.FilterChip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.resono.player.domain.model.CoverStyle
import com.resono.player.domain.model.DisplayKind
import com.resono.player.domain.model.GlowColor
import com.resono.player.domain.model.NowPlayingMode
import android.text.format.DateUtils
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.BuildConfig
import com.resono.player.appContainer
import com.resono.player.domain.model.AccentColor
import com.resono.player.domain.model.ThemeStyle
import com.resono.player.i18n.t
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.SectionHeader
import com.resono.player.ui.components.rememberArtworkColor
import com.resono.player.ui.player.BackgroundSheet
import com.resono.player.ui.theme.toColor
import kotlinx.coroutines.launch
import java.io.IOException

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onOpenEqualizer: () -> Unit, onOpenLyrics: () -> Unit = {}) {
    val context = LocalContext.current
    val container = context.appContainer
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val scan by container.library.scanState.collectAsStateWithLifecycle()
    val songCount by container.library.songCount.collectAsStateWithLifecycle(initialValue = 0)
    val scope = container.appScope
    var confirmClearHistory by remember { mutableStateOf(false) }
    var backgroundSheet by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    val availableUpdate by container.updates.available.collectAsStateWithLifecycle()
    val uiScope = rememberCoroutineScope()
    val backgrounds by container.settings.backgrounds.collectAsStateWithLifecycle(initialValue = null)
    val playerState by container.player.state.collectAsStateWithLifecycle()
    val currentSongId = playerState.current?.songId
    val artTint = rememberArtworkColor(currentSongId, MaterialTheme.colorScheme.primary)
    val s = settings ?: return

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Text(
                t("Settings"),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
            )
        }

        item { SectionHeader(t("General")) }
        item { LanguageRow() }
        item { NotificationsRow(s) }
        item { WidgetsRow() }

        item { SectionHeader(t("Appearance")) }
        item {
            Text(
                t("Theme"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
            )
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { PhotoThemeSwatch(s) }
                items(ThemeStyle.entries.filter { it != ThemeStyle.PHOTO }) { theme ->
                    ThemeSwatch(theme, selected = s.theme == theme) { scope.launch { container.settings.setTheme(theme) } }
                }
            }
        }
        if (s.theme == ThemeStyle.PHOTO) {
            item { PhotoThemeControls(s) }
        }
        item {
            Text(
                t("Accent colour"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp),
            )
        }
        item {
            val accentLocked = s.theme == ThemeStyle.MINIMAL_BLACK || s.theme == ThemeStyle.PHOTO || s.dynamicColor
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(AccentColor.entries) { accent ->
                    AccentDot(accent, selected = s.accent == accent, enabled = !accentLocked) {
                        scope.launch { container.settings.setAccent(accent) }
                    }
                }
            }
            if (accentLocked) {
                Text(
                    when {
                        s.dynamicColor -> t("Accent follows your wallpaper while dynamic colour is on.")
                        s.theme == ThemeStyle.PHOTO -> t("The accent comes from your photo.")
                        else -> t("Minimal Black uses a monochrome accent.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 6.dp),
                )
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            item {
                SwitchRow(
                    icon = Icons.Rounded.Palette,
                    title = t("Dynamic colour"),
                    subtitle = t("Use colours from your wallpaper (Android 12+)"),
                    checked = s.dynamicColor,
                ) { scope.launch { container.settings.setDynamicColor(it) } }
            }
        }

        item { SectionHeader(t("Now Playing")) }
        item {
            Text(
                t("Display mode"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 8.dp),
            )
        }
        item {
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val withLyrics = s.nowPlayingMode.showsLyrics && s.nowPlayingMode.kind.canAddLyrics
                DisplayKind.entries.forEach { kind ->
                    FilterChip(
                        selected = s.nowPlayingMode.kind == kind,
                        onClick = { scope.launch { container.settings.setNowPlayingMode(kind.mode(withLyrics)) } },
                        label = { Text(t(kind.label)) },
                    )
                }
            }
        }
        if (s.nowPlayingMode.kind.canAddLyrics) {
            item {
                SwitchRow(
                    icon = Icons.Rounded.Subtitles,
                    title = t("Show lyrics"),
                    subtitle = t("Synced lyrics below the artwork"),
                    checked = s.nowPlayingMode.showsLyrics,
                ) { on -> scope.launch { container.settings.setNowPlayingMode(s.nowPlayingMode.kind.mode(on)) } }
            }
        }
        if (s.nowPlayingMode.framed || s.nowPlayingMode.round) {
            item {
                val scheme = MaterialTheme.colorScheme
                val colors = remember(scheme) {
                    com.resono.player.ui.player.DesignColors(scheme.primary, scheme.tertiary, scheme.secondary, ink = Color.White, accent = scheme.primary)
                }
                Column(Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp)) {
                    Text(
                        if (s.nowPlayingMode.round) t("Round design") else t("Frame design"),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    if (s.nowPlayingMode.round) {
                        com.resono.player.ui.player.RoundDesignPicker(s.roundStyle, colors, { style -> scope.launch { container.settings.setRoundStyle(style) } })
                    } else {
                        com.resono.player.ui.player.FrameDesignPicker(s.frameStyle, colors, { style -> scope.launch { container.settings.setFrameStyle(style) } })
                    }
                }
            }
        }
        item {
            SwitchRow(
                icon = Icons.Rounded.VisibilityOff,
                title = t("Auto Hide Player Interface"),
                subtitle = t("In the lyrics modes, song info and playback controls fade out after 2 seconds without touches and return when you touch the screen"),
                checked = s.autoHideControls,
            ) { scope.launch { container.settings.setAutoHideControls(it) } }
        }
        item {
            val customised = backgrounds?.let { saved -> DisplayKind.entries.count { !DisplayKind.background(it, saved).isOriginal } } ?: 0
            NavRow(
                Icons.Rounded.Palette,
                t("Now Playing background"),
                when (customised) {
                    0 -> t("Original for every display mode · Dark, White, Solid or Gradient per mode")
                    1 -> t("Custom background on 1 display mode")
                    else -> t("Custom backgrounds on {0} display modes", customised)
                },
            ) { backgroundSheet = true }
        }
        if (s.nowPlayingMode.dynamic) {
            item {
                Text(
                    t("Visualization style"),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 8.dp),
                )
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CoverStyle.entries.forEach { style ->
                        CoverStyleCard(
                            style = style,
                            selected = s.coverStyle == style,
                            glow = s.glowColor.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        ) { scope.launch { container.settings.setCoverStyle(style) } }
                    }
                }
            }
            item {
                Text(
                    t(s.coverStyle.description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 8.dp),
                )
            }
            if (s.coverStyle == CoverStyle.GLOW) {
                item {
                    Text(
                        t("Glow colour"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                item {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlowColor.entries.forEach { option ->
                            FilterChip(
                                selected = s.glowColor == option,
                                onClick = { scope.launch { container.settings.setGlowColor(option) } },
                                label = { Text(t(option.label)) },
                                leadingIcon = {
                                    Box(
                                        Modifier
                                            .size(14.dp)
                                            .background(option.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary, CircleShape),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        item {
            NavRow(Icons.Rounded.MusicNote, t("Lyrics Style Settings"), t("Style, fonts, colours, glow, animation and lock screen lyrics"), onOpenLyrics)
        }
        item { CrossfadeRows(s) }
        item { ReplayGainRows(s) }

        item { SectionHeader(t("Playback")) }
        item {
            NavRow(Icons.Rounded.Equalizer, t("Equalizer & effects"), t("10-band EQ, tone, stereo, tempo and pitch"), onOpenEqualizer)
        }
        item {
            SwitchRow(
                icon = Icons.Rounded.Headphones,
                title = t("Pause when headphones disconnect"),
                subtitle = t("Stops playback through the speaker when a wired or Bluetooth device disconnects"),
                checked = s.pauseOnDisconnect,
            ) { scope.launch { container.settings.setPauseOnDisconnect(it) } }
        }
        item {
            InfoRow(
                Icons.Rounded.Info,
                t("Gapless playback"),
                t("Always on. Encoder delay and padding are trimmed using gapless metadata (LAME/iTunes tags in MP3 and AAC); lossless formats are gapless by nature."),
            )
        }

        item { SectionHeader(t("Playback Gesture Settings")) }
        item {
            SwitchRow(
                icon = Icons.Rounded.TouchApp,
                title = t("Double Tap to Seek"),
                subtitle = t("On the player, double-tap the right side of the cover to skip forward, the left side to skip back"),
                checked = s.doubleTapSeek,
            ) { scope.launch { container.settings.setDoubleTapSeek(it) } }
        }
        item {
            SwitchRow(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = t("Volume Gesture"),
                subtitle = t("Swipe up or down on the cover to change the volume"),
                checked = s.volumeGesture,
            ) { scope.launch { container.settings.setVolumeGesture(it) } }
        }
        item {
            Text(
                t("Seek Duration"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (s.doubleTapSeek) 1f else 0.5f),
                modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 8.dp),
            )
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10).forEach { seconds ->
                    FilterChip(
                        selected = s.seekSeconds == seconds,
                        enabled = s.doubleTapSeek,
                        onClick = { scope.launch { container.settings.setSeekSeconds(seconds) } },
                        label = { Text(t("{0} seconds", seconds)) },
                    )
                }
            }
        }
        item {
            Text(
                t("Gestures work on the cover, so lyrics keep their own taps and scrolling (Lyrics Only mode has no gestures). Both can be on together."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
            )
        }

        item { SectionHeader(t("Library")) }
        item {
            val detail = when {
                scan.isScanning -> t("Scanning…")
                scan.error != null -> scan.error!!
                scan.lastScanAt > 0 -> t("{0} songs • last scan {1}", songCount, DateUtils.getRelativeTimeSpanString(scan.lastScanAt))
                else -> t("{0} songs", songCount)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !scan.isScanning) { scope.launch { container.library.scan() } }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("Rescan library"), style = MaterialTheme.typography.bodyLarge)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (scan.isScanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }
        item { MusicFoldersRow() }
        item { HiddenItemsRow() }
        item {
            NavRow(Icons.Rounded.DeleteSweep, t("Clear listening history"), t("Resets Recently played and Most played")) {
                confirmClearHistory = true
            }
        }

        item { SectionHeader(t("Backup & restore")) }
        item { BackupRows() }

        item { SectionHeader(t("Help")) }
        item { HelpRows() }

        item { SectionHeader(t("About")) }
        item {
            InfoRow(
                Icons.Rounded.Info,
                t("N Music {0}", BuildConfig.VERSION_NAME),
                t("Local hi-fi music player. Your library never leaves this device."),
            )
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !checkingUpdate) {
                        checkingUpdate = true
                        uiScope.launch {
                            try {
                                val update = container.updates.checkNow()
                                if (update != null) container.updates.show(update) else container.events.show(t("You have the latest version"))
                            } catch (e: IOException) {
                                container.events.show(t("Couldn't check for updates. Check your internet connection."))
                            } finally {
                                checkingUpdate = false
                            }
                        }
                    }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    val waiting = availableUpdate
                    Text(if (waiting != null) t("Update available") else t("Check for updates"), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when {
                            checkingUpdate -> t("Checking…")
                            waiting != null -> t("Version {0} is ready · tap to see what's new", waiting.versionLabel)
                            else -> t("Installed: {0} (build {1})", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (waiting != null && !checkingUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (checkingUpdate) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else if (availableUpdate != null) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        item {
            SwitchRow(
                icon = Icons.Rounded.NotificationsActive,
                title = t("Update notifications"),
                subtitle = t("When a new version is out, show what's new when you open the app, and notify you"),
                checked = s.updateNotifications,
            ) { scope.launch { container.settings.setUpdateNotifications(it) } }
        }
        item { LegalRows() }
        item { LicencesRow() }
    }

    if (backgroundSheet) {
        BackgroundSheet(
            initialMode = s.nowPlayingMode,
            songId = currentSongId,
            tint = artTint,
            onDismiss = { backgroundSheet = false },
        )
    }
    if (confirmClearHistory) {
        ConfirmDialog(
            title = t("Clear listening history?"),
            message = t("Recently played and Most played will start fresh. Favorites and playlists are kept."),
            confirmLabel = t("Clear"),
            onDismiss = { confirmClearHistory = false },
            onConfirm = {
                confirmClearHistory = false
                scope.launch {
                    container.library.clearHistory()
                    container.events.show(t("Listening history cleared"))
                }
            },
        )
    }
}

private data class SwatchColors(val background: Color, val surface: Color, val text: Color)

private fun ThemeStyle.preview(): SwatchColors = when (this) {
    ThemeStyle.PREMIUM_DARK -> SwatchColors(Color(0xFF0E0E12), Color(0xFF22222B), Color(0xFFF2F2F5))
    ThemeStyle.MINIMAL_BLACK -> SwatchColors(Color.Black, Color(0xFF151515), Color.White)
    ThemeStyle.AMOLED_BLACK -> SwatchColors(Color.Black, Color(0xFF17171B), Color(0xFFF2F2F5))
    ThemeStyle.MIDNIGHT_PURPLE -> SwatchColors(Color(0xFF0E0A18), Color(0xFF241A38), Color(0xFFF1ECFA))
    ThemeStyle.OCEAN_BLUE -> SwatchColors(Color(0xFF06111B), Color(0xFF13293B), Color(0xFFE9F3FA))
    ThemeStyle.SUNSET -> SwatchColors(Color(0xFF170C0D), Color(0xFF321D1C), Color(0xFFFBEDE8))
    ThemeStyle.SOFT_LIGHT -> SwatchColors(Color(0xFFF6F5F2), Color(0xFFECEAE5), Color(0xFF1B1B1F))
    ThemeStyle.PASTEL -> SwatchColors(Color(0xFFFBF6FF), Color(0xFFF0E7FA), Color(0xFF231C2B))
    ThemeStyle.FOREST -> SwatchColors(Color(0xFF08120D), Color(0xFF182B21), Color(0xFFEAF5EE))
    ThemeStyle.CRIMSON -> SwatchColors(Color(0xFF14080A), Color(0xFF2E161B), Color(0xFFFBECEE))
    ThemeStyle.GRAPHITE -> SwatchColors(Color(0xFF121417), Color(0xFF25292E), Color(0xFFEEF1F4))
    ThemeStyle.MOCHA -> SwatchColors(Color(0xFF14100D), Color(0xFF2B231C), Color(0xFFF6EEE7))
    ThemeStyle.SAND -> SwatchColors(Color(0xFFF7F1E8), Color(0xFFEEE5D8), Color(0xFF221C14))
    ThemeStyle.PHOTO -> SwatchColors(Color(0xFF0E0E12), Color(0xFF22222B), Color(0xFFF2F2F5))
}

@Composable
private fun ThemeSwatch(theme: ThemeStyle, selected: Boolean, onClick: () -> Unit) {
    val colors = theme.preview()
    val accent = MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 84.dp, height = 112.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.background)
                .border(
                    BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outline),
                    RoundedCornerShape(16.dp),
                )
                .clickable(onClick = onClick)
                .padding(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(colors.surface))
                Box(Modifier.width(48.dp).height(6.dp).clip(CircleShape).background(colors.text.copy(alpha = 0.8f)))
                Box(Modifier.width(32.dp).height(6.dp).clip(CircleShape).background(colors.text.copy(alpha = 0.4f)))
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, contentDescription = t("Selected"), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(t(theme.label), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AccentDot(accent: AccentColor, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val color = accent.toColor()
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (enabled) color else color.copy(alpha = 0.3f))
            .border(BorderStroke(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onBackground), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Rounded.Check, contentDescription = t(accent.label), tint = Color(0xFF16120A), modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun SwitchRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, subtitle: String) {
    Surface(color = Color.Transparent) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Selectable style card with a small static preview of the panels. */
@Composable
private fun CoverStyleCard(
    style: CoverStyle,
    selected: Boolean,
    glow: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerHigh,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outline.copy(alpha = 0.5f)),
    ) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(Color(0xFF0B0B10), RoundedCornerShape(10.dp)),
            ) {
                val heights = floatArrayOf(0.5f, 0.68f, 0.86f, 0.68f, 0.5f)
                val gap = size.width * 0.04f
                val w = (size.width * 0.8f - gap * 4) / 5
                val startX = size.width * 0.1f
                val art = Brush.verticalGradient(listOf(Color(0xFF6E86D6), Color(0xFF1C2546)))
                heights.forEachIndexed { i, hf ->
                    val h = size.height * hf
                    val left = startX + i * (w + gap)
                    val top = (size.height - h) / 2f
                    val r = CornerRadius(w * if (style == CoverStyle.CLASSIC) 0.16f else 0.3f)
                    if (style == CoverStyle.GLOW) {
                        drawRoundRect(glow.copy(alpha = 0.25f), Offset(left - 2.dp.toPx(), top - 2.dp.toPx()), Size(w + 4.dp.toPx(), h + 4.dp.toPx()), r)
                    }
                    drawRoundRect(art, Offset(left, top), Size(w, h), r)
                    val edge = when (style) {
                        CoverStyle.CLASSIC -> Color.White.copy(alpha = 0.9f)
                        CoverStyle.ARTWORK -> Color.White.copy(alpha = 0.35f)
                        CoverStyle.GLOW -> lerp(glow, Color.White, 0.5f)
                    }
                    drawRoundRect(edge, Offset(left, top), Size(w, h), r, style = Stroke(width = 1.dp.toPx()))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                t(style.label) + if (style == CoverStyle.ARTWORK) " ★" else "",
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) scheme.primary else scheme.onSurface,
            )
        }
    }
}
