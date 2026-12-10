package com.resono.player.ui.playlists

import com.resono.player.i18n.t
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.PlaylistSummary
import com.resono.player.ui.components.PlaylistCoverImage
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.SectionHeader
import com.resono.player.ui.components.TextInputDialog
import com.resono.player.util.pluralSongs
import kotlinx.coroutines.launch

@Composable
fun PlaylistsScreen() {
    val container = LocalContext.current.appContainer
    val playlists by container.playlists.playlists.collectAsStateWithLifecycle(initialValue = emptyList())
    val actions = LocalSongActions.current
    var creating by remember { mutableStateOf(false) }
    var coverFor by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        container.appScope.launch {
            try {
                val report = container.playlists.import(uri)
                val missing = if (report.missing > 0) t(" ({0} not found on this device)", report.missing) else ""
                container.events.show(t("Imported “{0}”: {1}{2}", report.name, pluralSongs(report.matched), missing))
            } catch (e: Exception) {
                container.events.show(t("Couldn't import playlist: {0}", e.message ?: t("unknown error")))
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text(
                t("Playlists"),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 20.dp, top = 16.dp, bottom = 12.dp),
            )
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp)) {
                FilledTonalButton(onClick = { creating = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("New playlist"))
                }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = {
                    importLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "audio/x-scpls", "application/vnd.ms-wpl", "text/plain", "*/*"))
                }) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Import"))
                }
            }
        }
        item { SectionHeader(t("Smart playlists")) }
        item { SmartRow(t("Favorites"), Icons.Rounded.Favorite) { actions.openCollection(CollectionType.FAVORITES, "") } }
        item { SmartRow(t("Recently played"), Icons.Rounded.History) { actions.openCollection(CollectionType.RECENTLY_PLAYED, "") } }
        item { SmartRow(t("Most played"), Icons.Rounded.BarChart) { actions.openCollection(CollectionType.MOST_PLAYED, "") } }
        item { SmartRow(t("Recently added"), Icons.Rounded.NewReleases) { actions.openCollection(CollectionType.RECENTLY_ADDED, "") } }

        item { SectionHeader(t("Your playlists")) }
        if (playlists.isEmpty()) {
            item {
                Text(
                    t("Create a playlist, or import M3U, M3U8, PLS and WPL files."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            PlaylistRow(
                playlist,
                onClick = { actions.openPlaylist(playlist.id) },
                onAddSongs = { actions.addSongsToPlaylist(playlist.id) },
                onChangeCover = { coverFor = playlist.id },
            )
        }
    }

    coverFor?.let { id -> PlaylistCoverSheet(playlistId = id, onDismiss = { coverFor = null }) }
    if (creating) {
        TextInputDialog(
            title = t("New playlist"),
            confirmLabel = t("Create"),
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                scope.launch {
                    val id = container.playlists.create(name)
                    actions.openPlaylist(id)
                }
            },
        )
    }
}

@Composable
private fun SmartRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PlaylistRow(playlist: PlaylistSummary, onClick: () -> Unit, onAddSongs: () -> Unit, onChangeCover: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCoverImage(playlist.id, playlist.artSongId, Modifier.size(52.dp), RoundedCornerShape(12.dp), 22.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pluralSongs(playlist.songCount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = t("Options for {0}", playlist.name)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(t("Add songs")) },
                    leadingIcon = { Icon(Icons.Rounded.Add, null) },
                    onClick = { menu = false; onAddSongs() },
                )
                DropdownMenuItem(
                    text = { Text(t("Change cover")) },
                    leadingIcon = { Icon(Icons.Rounded.Image, null) },
                    onClick = { menu = false; onChangeCover() },
                )
            }
        }
    }
}
