package com.resono.player.ui.playlists

import com.resono.player.i18n.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.ui.artwork.PlaylistCoverSourceKind
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.LocalPlaylistCoverVersions
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.PlaylistCoverImage
import kotlinx.coroutines.launch

/** One cover to choose from: a song whose artwork stands for an album. */
private data class ArtworkChoice(val songId: Long, val title: String)

/**
 * The playlist cover options: a picture from the gallery, artwork already in your
 * music, re-crop the current cover, or remove it (back to the default artwork).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistCoverSheet(playlistId: Long, onDismiss: () -> Unit) {
    val container = LocalContext.current.appContainer
    val actions = LocalSongActions.current
    val tracks by remember(playlistId) { container.playlists.tracks(playlistId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val name by remember(playlistId) { container.playlists.playlistName(playlistId) }.collectAsStateWithLifecycle(initialValue = null)
    val albums by container.library.albums.collectAsStateWithLifecycle(initialValue = emptyList())
    val hasCover = (LocalPlaylistCoverVersions.current[playlistId] ?: 0L) > 0L
    var choosing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            if (!choosing) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCoverImage(playlistId, tracks.firstOrNull()?.song?.id, Modifier.size(64.dp), RoundedCornerShape(14.dp), 26.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Playlist cover"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (hasCover) t("Custom cover · {0}", name.orEmpty()) else t("Default artwork · {0}", name.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                SheetOption(Icons.Rounded.PhotoLibrary, t("Choose from gallery"), t("Pick a photo, then crop it")) {
                    onDismiss()
                    actions.editPlaylistCover(playlistId, PlaylistCoverSourceKind.GALLERY, -1L)
                }
                SheetOption(Icons.Rounded.LibraryMusic, t("Choose from your music"), t("Use artwork from an album or song")) { choosing = true }
                if (hasCover) {
                    SheetOption(Icons.Rounded.Crop, t("Crop current cover"), t("Adjust the crop, rotation or perspective")) {
                        onDismiss()
                        actions.editPlaylistCover(playlistId, PlaylistCoverSourceKind.CURRENT, -1L)
                    }
                    SheetOption(Icons.Rounded.Delete, t("Remove cover"), t("Show the default artwork again"), tint = MaterialTheme.colorScheme.error) {
                        confirmRemove = true
                    }
                }
            } else {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { choosing = false }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back")) }
                    Text(t("Choose artwork"), style = MaterialTheme.typography.titleMedium)
                }
                // Artwork from this playlist's own songs first (one per album), then every album.
                val fromPlaylist = tracks.map { it.song }.distinctBy { it.albumId }.map { ArtworkChoice(it.id, it.album.ifBlank { it.title }) }
                val fromLibrary = albums.map { ArtworkChoice(it.artSongId, it.title) }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 100.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    if (fromPlaylist.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { GridHeader(t("In this playlist")) }
                        items(fromPlaylist, key = { "p${it.songId}" }) { choice -> ArtworkTile(choice) { pickSong(choice, playlistId, onDismiss, actions.editPlaylistCover) } }
                    }
                    if (fromLibrary.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { GridHeader(t("Albums")) }
                        items(fromLibrary, key = { "a${it.songId}" }) { choice -> ArtworkTile(choice) { pickSong(choice, playlistId, onDismiss, actions.editPlaylistCover) } }
                    }
                    if (fromPlaylist.isEmpty() && fromLibrary.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                t("No artwork found in your music yet."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = t("Remove playlist cover?"),
            message = t("The playlist shows its default artwork again."),
            confirmLabel = t("Remove"),
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                container.appScope.launch {
                    container.playlistCovers.remove(playlistId)
                    container.events.show(t("Playlist cover removed"))
                }
                onDismiss()
            },
        )
    }
}

private fun pickSong(choice: ArtworkChoice, playlistId: Long, dismiss: () -> Unit, edit: (Long, String, Long) -> Unit) {
    dismiss()
    edit(playlistId, PlaylistCoverSourceKind.SONG, choice.songId)
}

@Composable
private fun GridHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 6.dp),
    )
}

@Composable
private fun ArtworkTile(choice: ArtworkChoice, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(6.dp)
            .clickable(onClick = onClick),
    ) {
        ArtworkImage(choice.songId, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(12.dp), 28.dp)
        Spacer(Modifier.height(4.dp))
        Text(choice.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetOption(icon: ImageVector, title: String, subtitle: String, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) scheme.onSurface else tint)
        Spacer(Modifier.width(18.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (tint == Color.Unspecified) scheme.onSurface else tint)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}
