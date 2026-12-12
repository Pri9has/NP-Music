package com.resono.player.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.resono.player.appContainer
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.NotificationButton
import com.resono.player.domain.model.ReplayGainMode
import com.resono.player.domain.model.ThemeStyle
import com.resono.player.help.HelpPage
import com.resono.player.i18n.AppLanguage
import com.resono.player.i18n.I18n
import com.resono.player.i18n.t
import com.resono.player.ui.theme.ThemePhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// region General

@Composable
internal fun LanguageRow() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val chosen = remember(open) { I18n.chosen(context) }
    NavRow(
        Icons.Rounded.Language,
        t("Language"),
        if (chosen == AppLanguage.SYSTEM) t("System default") + " · " + I18n.current.nativeName else chosen.nativeName,
    ) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(t("Language")) },
            text = {
                Column {
                    AppLanguage.entries.forEach { language ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(selected = language == chosen, role = Role.RadioButton) {
                                    open = false
                                    if (language != chosen) {
                                        I18n.set(context, language)
                                        // Android 13+ restarts the screen itself after a per-app language change.
                                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) context.findActivity()?.recreate()
                                    }
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = language == chosen, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(if (language == AppLanguage.SYSTEM) t("System default") else language.nativeName)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t("Song titles, artists and lyrics always stay as they are in your files."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(t("Close")) } },
        )
    }
}

@Composable
internal fun NotificationsRow(settings: AppSettings) {
    val context = LocalContext.current
    val container = context.appContainer
    var open by remember { mutableStateOf(false) }
    val chosen = settings.notificationButtons
    val summary = if (chosen.isEmpty()) {
        t("No extra buttons")
    } else {
        NotificationButton.entries.filter { it in chosen }.joinToString(" · ") { t(it.label) }
    }
    NavRow(Icons.Rounded.Notifications, t("Notification"), t("Buttons: {0}", summary)) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(t("Notification")) },
            text = {
                Column {
                    Text(
                        t("Extra buttons beside previous, play and next (up to {0}):", NotificationButton.MAX),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    NotificationButton.entries.forEach { button ->
                        val checked = button in chosen
                        val enabled = checked || chosen.size < NotificationButton.MAX
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox) { on ->
                                    val next = if (on) chosen + button else chosen - button
                                    container.appScope.launch { container.settings.setNotificationButtons(next) }
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                t(button.label),
                                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            open = false
                            context.openNotificationSettings()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(t("System notification settings")) }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t("Turn the playback notification, the lock screen controls or update alerts on or off."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(t("Done")) } },
        )
    }
}

private fun Context.openNotificationSettings() {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))
    }
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// endregion

// region Photo theme

/** The first theme card: the user's own photo (or an invitation to pick one). */
@Composable
internal fun PhotoThemeSwatch(settings: AppSettings) {
    val context = LocalContext.current
    val container = context.appContainer
    val selected = settings.theme == ThemeStyle.PHOTO
    val accent = MaterialTheme.colorScheme.primary
    var thumb by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(settings.photoVersion) {
        thumb = withContext(Dispatchers.IO) { ThemePhoto.thumbnail(context) }
    }
    val pick = rememberPhotoPicker()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 84.dp, height = 112.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outline),
                    RoundedCornerShape(16.dp),
                )
                .clickable {
                    if (thumb != null && !selected) {
                        container.appScope.launch { container.settings.setTheme(ThemeStyle.PHOTO) }
                    } else {
                        pick()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = thumb
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
            } else {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(22.dp)
                        .background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, contentDescription = t("Selected"), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(t("Your photo"), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Opens the system photo picker; the chosen picture becomes the theme. */
@Composable
private fun rememberPhotoPicker(): () -> Unit {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val accent = withContext(Dispatchers.IO) { runCatching { ThemePhoto.save(context, uri) }.getOrNull() }
            if (accent == null) {
                container.events.show(t("Couldn't open that picture"))
            } else {
                container.settings.setPhotoTheme(accent, System.currentTimeMillis())
            }
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** Change photo, dim and blur, shown while the photo theme is on. */
@Composable
internal fun PhotoThemeControls(settings: AppSettings) {
    val container = LocalContext.current.appContainer
    val pick = rememberPhotoPicker()
    var dim by remember(settings.photoDim) { mutableFloatStateOf(settings.photoDim) }
    var blur by remember(settings.photoBlur) { mutableFloatStateOf(settings.photoBlur) }
    val save = { container.appScope.launch { container.settings.setPhotoLook(dim, blur) }; Unit }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(18.dp))
            Text(t("Photo theme"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = pick) { Text(t("Change photo")) }
        }
        LabeledSlider(t("Darken"), "${(dim * 100).roundToInt()}%", dim, 0f..0.85f, onChange = { dim = it }, onDone = save)
        LabeledSlider(t("Blur"), "${(blur * 100).roundToInt()}%", blur, 0f..1f, onChange = { blur = it }, onDone = save)
        Text(
            t("The photo stays on this phone. Darken it if text is hard to read."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: String,
    current: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    steps: Int = 0,
) {
    Column(Modifier.padding(top = 8.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = current, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range, steps = steps)
    }
}

// endregion

// region ReplayGain

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReplayGainRows(settings: AppSettings) {
    val container = LocalContext.current.appContainer
    val scope = container.appScope
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(t("ReplayGain"), style = MaterialTheme.typography.bodyLarge)
                Text(
                    t("Evens out loudness using the ReplayGain tags in your files"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = 58.dp, end = 16.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReplayGainMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.replayGain == mode,
                    onClick = { scope.launch { container.settings.setReplayGain(mode) } },
                    label = { Text(t(mode.label)) },
                )
            }
        }
        Text(
            t(settings.replayGain.description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 58.dp, end = 20.dp, top = 2.dp),
        )
        if (settings.replayGain != ReplayGainMode.OFF) {
            var preamp by remember(settings.replayGainPreampDb) { mutableFloatStateOf(settings.replayGainPreampDb) }
            Column(Modifier.padding(start = 58.dp, end = 20.dp)) {
                LabeledSlider(
                    t("Pre-amp"),
                    "%+.1f dB".format(java.util.Locale.ROOT, preamp),
                    preamp,
                    -6f..6f,
                    steps = 23,
                    onChange = { preamp = (it * 2).roundToInt() / 2f },
                    onDone = { scope.launch { container.settings.setReplayGainPreamp(preamp) } },
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = settings.replayGainNoClip, role = Role.Switch) { on ->
                        scope.launch { container.settings.setReplayGainNoClip(on) }
                    }
                    .padding(start = 58.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t("Prevent clipping"), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        t("Never turn a song up past its loudest peak"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = settings.replayGainNoClip, onCheckedChange = null)
            }
            Text(
                t("Songs without ReplayGain tags play at their own volume. Tools like foobar2000 or MusicBrainz Picard can add the tags."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 58.dp, end = 20.dp, bottom = 8.dp),
            )
        }
    }
}

// endregion

// region Crossfade

@Composable
internal fun CrossfadeRows(settings: AppSettings) {
    val container = LocalContext.current.appContainer
    val scope = container.appScope
    var seconds by remember(settings.crossfadeSeconds) { mutableFloatStateOf(settings.crossfadeSeconds.toFloat()) }
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(t("Crossfade"), style = MaterialTheme.typography.bodyLarge)
                Text(
                    t("The end of a song fades into the start of the next one"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.padding(start = 58.dp, end = 20.dp)) {
            val value = seconds.roundToInt()
            LabeledSlider(
                t("Overlap"),
                if (value == 0) t("Off") else t("{0} s", value),
                seconds,
                0f..12f,
                steps = 11,
                onChange = { seconds = it.roundToInt().toFloat() },
                onDone = { scope.launch { container.settings.setCrossfadeSeconds(seconds.roundToInt()) } },
            )
        }
        if (settings.crossfadeSeconds > 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = settings.crossfadeKeepAlbums, role = Role.Switch) { on ->
                        scope.launch { container.settings.setCrossfadeKeepAlbums(on) }
                    }
                    .padding(start = 58.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t("Keep albums gapless"), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        t("No crossfade between tracks of an album playing in order, so live albums and DJ mixes flow as recorded"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = settings.crossfadeKeepAlbums, onCheckedChange = null)
            }
            Text(
                t("Crossfade happens when a song ends by itself. Skipping to the next song changes right away."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 58.dp, end = 20.dp, bottom = 8.dp),
            )
        }
    }
}

// endregion

// region Help and About

@Composable
internal fun HelpRows() {
    val help = LocalContext.current.appContainer.help
    val ratedStars by help.ratedStars.collectAsStateWithLifecycle()
    val feedbackSent by help.feedbackSent.collectAsStateWithLifecycle()
    NavRow(Icons.AutoMirrored.Rounded.HelpOutline, t("FAQ"), t("Answers to common questions")) { help.open(HelpPage.FAQ) }
    NavRow(
        Icons.Rounded.Feedback,
        t("Feedback"),
        if (feedbackSent) t("Sent for this version. Thank you!") else t("Report a problem or suggest an idea"),
    ) { help.open(HelpPage.FEEDBACK) }
    NavRow(
        Icons.Rounded.StarRate,
        t("Rate N Music"),
        when (ratedStars) {
            0 -> t("Tell us how many stars it deserves")
            1 -> t("You gave 1 star to this version")
            else -> t("You gave {0} stars to this version", ratedStars)
        },
    ) { help.openRating() }
}

@Composable
internal fun LegalRows() {
    val help = LocalContext.current.appContainer.help
    NavRow(Icons.Rounded.PrivacyTip, t("Privacy Policy"), t("What N Music keeps on your phone and what it sends")) { help.open(HelpPage.PRIVACY) }
    NavRow(Icons.Rounded.Description, t("Terms of use"), t("The rules for using N Music")) { help.open(HelpPage.TERMS) }
}

// endregion

// region Hidden songs

/** Settings › Library: songs and folders hidden from the library, each can be shown again. */
@Composable
internal fun HiddenItemsRow() {
    val container = LocalContext.current.appContainer
    val songs by container.library.hidden.songs.collectAsStateWithLifecycle()
    val folders by container.library.hidden.folders.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val total = songs.size + folders.size
    NavRow(
        Icons.Rounded.VisibilityOff,
        t("Hidden songs"),
        if (total == 0) t("Hide a song or folder from its ⋮ menu") else t("{0} hidden · tap to show them again", total),
    ) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(t("Hidden songs")) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (total == 0) {
                        Text(t("Nothing is hidden. To hide another app's recordings or backups that show up as music, use Hide song or Hide folder in a song's ⋮ menu."))
                    }
                    folders.sorted().forEach { folder ->
                        HiddenLine(Icons.Rounded.FolderOff, folder.substringAfterLast('/').ifEmpty { folder }, folder) {
                            container.appScope.launch { container.library.showFolder(folder) }
                        }
                    }
                    songs.sorted().forEach { path ->
                        HiddenLine(Icons.Rounded.MusicOff, path.substringAfterLast('/'), path.substringBeforeLast('/', ""), ownerOf = path) {
                            container.appScope.launch { container.library.showSong(path) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(t("Done")) } },
        )
    }
}

@Composable
private fun HiddenLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    ownerOf: String? = null,
    onShow: () -> Unit,
) {
    val context = LocalContext.current
    // Which app saved the file, as Android recorded it.
    val owner by androidx.compose.runtime.produceState<String?>(null, ownerOf) {
        if (ownerOf == null) return@produceState
        val found = com.resono.player.data.scanner.FileOwner.forPath(context, ownerOf) ?: return@produceState
        if (!found.found) return@produceState
        value = found.packageName?.let { t("Saved by {0}", com.resono.player.data.scanner.FileOwner.label(context, it)) }
            ?: t("Android didn't record which app saved it")
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            owner?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        TextButton(onClick = onShow) { Text(t("Show")) }
    }
}

// endregion
