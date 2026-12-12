package com.resono.player.ui.components

import com.resono.player.i18n.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.VisibilityOff
import com.resono.player.appContainer
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.Song
import com.resono.player.util.formatDuration

data class ExtraMenuItem(val label: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingNumber: Int? = null,
    extraMenuItems: List<ExtraMenuItem> = emptyList(),
    startPadding: Dp = 16.dp,
    endPadding: Dp = 4.dp,
) {
    val isCurrent = LocalCurrentSongId.current == song.id
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = startPadding, end = endPadding, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingNumber != null) {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = t("Playing"), tint = scheme.primary, modifier = Modifier.size(18.dp))
                } else {
                    Text(
                        text = leadingNumber.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            ArtworkImage(
                songId = song.id,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(10.dp),
                placeholderIconSize = 20.dp,
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            ScrollingText(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) scheme.primary else scheme.onSurface,
                scroll = isCurrent,
            )
            Text(
                text = "${song.artist} • ${song.album}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatDuration(song.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        SongMenuButton(song = song, extraItems = extraMenuItems)
    }
}

@Composable
fun SongMenuButton(song: Song, extraItems: List<ExtraMenuItem> = emptyList()) {
    val actions = LocalSongActions.current
    val isFavorite = song.id in LocalFavoriteIds.current
    var expanded by remember { mutableStateOf(false) }
    var confirmHideFolder by remember { mutableStateOf(false) }
    val container = androidx.compose.ui.platform.LocalContext.current.appContainer
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = t("More options for {0}", song.title))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MenuItem(t("Play next"), Icons.Rounded.PlaylistPlay) { expanded = false; actions.playNext(listOf(song)) }
            MenuItem(t("Add to queue"), Icons.AutoMirrored.Rounded.QueueMusic) { expanded = false; actions.addToQueue(listOf(song)) }
            MenuItem(t("Add to playlist"), Icons.AutoMirrored.Rounded.PlaylistAdd) { expanded = false; actions.addToPlaylist(listOf(song)) }
            MenuItem(
                if (isFavorite) t("Remove from favorites") else t("Add to favorites"),
                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            ) { expanded = false; actions.toggleFavorite(song) }
            HorizontalDivider()
            MenuItem(t("Go to album"), Icons.Rounded.Album) {
                expanded = false
                actions.openCollection(CollectionType.ALBUM, song.albumId.toString())
            }
            MenuItem(t("Go to artist"), Icons.Rounded.Person) {
                expanded = false
                actions.openCollection(CollectionType.ARTIST, song.artist)
            }
            MenuItem(t("Edit cover"), Icons.Rounded.Crop) {
                expanded = false
                actions.editArtwork(song.id, false)
            }
            MenuItem(t("Find cover online"), Icons.Rounded.ImageSearch) {
                expanded = false
                container.songTools.findCover(song)
            }
            MenuItem(t("Edit tags"), Icons.Rounded.EditNote) {
                expanded = false
                container.songTools.editTags(song)
            }
            if (extraItems.isNotEmpty()) {
                HorizontalDivider()
                extraItems.forEach { item ->
                    MenuItem(item.label, item.icon) { expanded = false; item.onClick() }
                }
            }
            HorizontalDivider()
            MenuItem(t("Hide song"), Icons.Rounded.VisibilityOff) {
                expanded = false
                container.appScope.launch {
                    container.library.hideSong(song)
                    container.events.show(t("“{0}” is hidden. Show it again in Settings › Library › Hidden songs.", song.title))
                }
            }
            MenuItem(t("Hide folder"), Icons.Rounded.FolderOff) {
                expanded = false
                confirmHideFolder = true
            }
            MenuItem(t("Delete from phone"), Icons.Rounded.DeleteForever) {
                expanded = false
                container.songTools.delete(song)
            }
        }
    }
    if (confirmHideFolder) {
        val folderName = song.folder.trimEnd('/').substringAfterLast('/').ifEmpty { song.folder }
        ConfirmDialog(
            title = t("Hide the folder “{0}”?", folderName),
            message = t("Songs in this folder and its subfolders won't show in N Music. The files stay on your phone, and you can show them again in Settings › Library › Hidden songs."),
            confirmLabel = t("Hide"),
            onDismiss = { confirmHideFolder = false },
            onConfirm = {
                confirmHideFolder = false
                container.appScope.launch {
                    container.library.hideFolder(song.folder)
                    container.events.show(t("Folder “{0}” is hidden", folderName))
                }
            },
        )
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}
