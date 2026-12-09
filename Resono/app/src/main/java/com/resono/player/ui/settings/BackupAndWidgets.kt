package com.resono.player.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.resono.player.R
import com.resono.player.appContainer
import com.resono.player.data.backup.BackupException
import com.resono.player.data.backup.BackupInfo
import com.resono.player.data.backup.BackupPart
import com.resono.player.data.backup.RestoreReport
import com.resono.player.widget.CompactWidget
import com.resono.player.widget.MiniPlayerWidget
import com.resono.player.widget.VinylWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

// region Widgets

private class WidgetOption(val provider: Class<*>, val title: String, val description: String, @DrawableRes val preview: Int)

private val widgetOptions = listOf(
    WidgetOption(MiniPlayerWidget::class.java, "Mini Player", "Cover, waveform progress, previous, play and next", R.drawable.widget_preview_mini),
    WidgetOption(VinylWidget::class.java, "Vinyl Spin", "A record that spins while your music plays", R.drawable.widget_preview_vinyl),
    WidgetOption(CompactWidget::class.java, "Compact", "One row: cover, song and a play button", R.drawable.widget_preview_compact),
)

/** Settings row that shows the three widgets and adds one to the home screen. */
@Composable
internal fun WidgetsRow() {
    var open by remember { mutableStateOf(false) }
    NavRow(
        icon = Icons.Rounded.Widgets,
        title = "Add a widget",
        subtitle = "Mini Player, Vinyl Spin or Compact. They follow your Now Playing background.",
    ) { open = true }
    if (open) WidgetPickerDialog(onDismiss = { open = false })
}

@Composable
private fun WidgetPickerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val manager = remember { AppWidgetManager.getInstance(context) }
    val canPin = remember { manager.isRequestPinAppWidgetSupported }
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Home screen widgets") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (canPin) {
                        "Tap one to put it on your home screen."
                    } else {
                        "Long-press an empty spot on your home screen, tap Widgets and find N Music."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                widgetOptions.forEach { option ->
                    Surface(
                        onClick = {
                            val added = canPin && manager.requestPinAppWidget(ComponentName(context, option.provider), null, null)
                            if (added) onDismiss() else container.events.show("Add it from your home screen's Widgets list")
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Image(
                                painter = painterResource(option.preview),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 120.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(option.title, style = MaterialTheme.typography.titleSmall)
                            Text(option.description, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// endregion

// region Backup and restore

/** "Create backup" and "Restore from backup", with their file pickers and dialogs. */
@Composable
internal fun BackupRows() {
    val context = LocalContext.current
    val container = context.appContainer
    var busy by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf<Pair<Uri, BackupInfo>?>(null) }
    var report by remember { mutableStateOf<RestoreReport?>(null) }

    // Work runs in the app scope, so leaving Settings never cuts a backup short.
    fun launchTask(message: String, block: suspend () -> Unit) {
        busy = message
        container.appScope.launch {
            try {
                block()
            } catch (e: BackupException) {
                container.events.show(e.message ?: "Something went wrong")
            } catch (e: Exception) {
                container.events.show("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                withContext(Dispatchers.Main) { busy = null }
            }
        }
    }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            launchTask("Creating backup…") {
                val info = container.backup.create(uri)
                container.events.show("Backup saved · ${info.summary()}")
            }
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            launchTask("Reading backup…") {
                val info = container.backup.inspect(uri)
                withContext(Dispatchers.Main) { choosing = uri to info }
            }
        }
    }

    Column {
        NavRow(
            icon = Icons.Rounded.Backup,
            title = "Create backup",
            subtitle = "Save playlists, favourites, lyrics, covers and settings to a file",
        ) { createLauncher.launch(container.backup.suggestedFileName()) }
        NavRow(
            icon = Icons.Rounded.Restore,
            title = "Restore from backup",
            subtitle = "Bring them back on this phone or a new one",
        ) { openLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
    }

    busy?.let { BusyDialog(it) }
    choosing?.let { (uri, info) ->
        RestoreChoiceDialog(
            info = info,
            onDismiss = { choosing = null },
            onRestore = { parts ->
                choosing = null
                launchTask("Restoring…") {
                    val result = container.backup.restore(uri, parts)
                    withContext(Dispatchers.Main) { report = result }
                }
            },
        )
    }
    report?.let { RestoreReportDialog(it, onDismiss = { report = null }) }
}

private fun BackupInfo.summary(): String = buildList {
    counts[BackupPart.PLAYLISTS]?.takeIf { it > 0 }?.let { add(plural(it, "playlist", "playlists")) }
    counts[BackupPart.FAVORITES]?.takeIf { it > 0 }?.let { add(plural(it, "favourite", "favourites")) }
    counts[BackupPart.LYRICS]?.takeIf { it > 0 }?.let { add(plural(it, "lyric", "lyrics")) }
    counts[BackupPart.COVERS]?.takeIf { it > 0 }?.let { add(plural(it, "cover", "covers")) }
}.ifEmpty { listOf("settings") }.joinToString(", ")

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

private fun countLabel(part: BackupPart, n: Int): String? = when (part) {
    BackupPart.SETTINGS -> null
    BackupPart.PLAYLISTS -> plural(n, "playlist", "playlists")
    BackupPart.FAVORITES -> plural(n, "favourite", "favourites")
    BackupPart.LYRICS -> plural(n, "song", "songs")
    BackupPart.COVERS -> plural(n, "cover", "covers")
}

@Composable
private fun BusyDialog(message: String) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(18.dp))
                Text(message, style = MaterialTheme.typography.bodyLarge)
            }
        },
    )
}

@Composable
private fun RestoreChoiceDialog(info: BackupInfo, onDismiss: () -> Unit, onRestore: (Set<BackupPart>) -> Unit) {
    val available = BackupPart.entries.filter { (info.counts[it] ?: 0) > 0 }
    var selected by remember { mutableStateOf(available.toSet()) }
    val scheme = MaterialTheme.colorScheme
    val date = remember(info.createdAt) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(info.createdAt)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore backup") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Made $date with N Music ${info.appVersion}. Choose what to bring back:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                available.forEach { part ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = part in selected,
                            onCheckedChange = { on -> selected = if (on) selected + part else selected - part },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(part.label, style = MaterialTheme.typography.bodyLarge)
                            countLabel(part, info.counts[part] ?: 0)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    "Settings replace your current ones. A playlist with the same name is replaced; " +
                        "favourites, history, lyrics and covers are added. Your music files are never changed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onRestore(selected) }, enabled = selected.isNotEmpty()) { Text("Restore") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RestoreReportDialog(report: RestoreReport, onDismiss: () -> Unit) {
    val lines = buildList {
        report.restored.forEach { (part, n) ->
            add(
                when (part) {
                    BackupPart.SETTINGS -> "Settings and equalizer"
                    else -> countLabel(part, n)!!.replaceFirstChar { it.uppercase() }
                },
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore complete") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (lines.isEmpty()) Text("Nothing needed restoring.")
                lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyLarge) }
                if (report.missingSongs > 0) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "${plural(report.missingSongs, "song", "songs")} from the backup aren't on this phone, so they were skipped. " +
                            "Copy them to this phone and restore again to include them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

// endregion
