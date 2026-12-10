package com.resono.player.ui.settings

import com.resono.player.i18n.t
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.data.scanner.MusicFolder

/**
 * Settings → Library → Music folders: folders whose APE, WavPack, DSD and AIFF files N Music
 * reads itself, because many phones leave those formats out of their media index.
 */
@Composable
internal fun MusicFoldersRow() {
    val container = LocalContext.current.appContainer
    val library = container.library
    val folders by library.musicFolders.folders.collectAsStateWithLifecycle()
    val found by library.folderSongCount.collectAsStateWithLifecycle(initialValue = 0)
    var managing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (library.addMusicFolder(uri)) {
            container.events.show(t("Folder added. Looking for music…"))
        } else {
            container.events.show(t("Couldn't get access to that folder"))
        }
    }

    val subtitle = when {
        folders.isEmpty() -> t("For APE, WavPack, DSD and AIFF files your phone doesn't list")
        else -> t("{0} · {1} found", plural(folders.size, "folder"), plural(found, "song"))
    }
    NavRow(Icons.Rounded.LibraryMusic, t("Music folders"), subtitle) {
        if (folders.isEmpty()) picker.launch(null) else managing = true
    }

    if (managing) {
        AlertDialog(
            onDismissRequest = { managing = false },
            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
            title = { Text(t("Music folders")) },
            text = {
                Column {
                    Text(
                        t("N Music reads APE, WavPack, DSD (DSF/DFF) and AIFF files in these folders and their subfolders. ") +
                            t("Other music is found automatically."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                    folders.forEach { folder -> FolderLine(folder) { library.removeMusicFolder(folder) } }
                }
            },
            confirmButton = {
                TextButton(onClick = { picker.launch(null) }) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Add folder"))
                }
            },
            dismissButton = { TextButton(onClick = { managing = false }) { Text(t("Done")) } },
        )
    }
}

@Composable
private fun FolderLine(folder: MusicFolder, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(folder.name, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onRemove) {
            Icon(Icons.Rounded.Close, contentDescription = t("Remove {0}", folder.name))
        }
    }
}

private fun plural(count: Int, word: String) = when (word) {
    "folder" -> if (count == 1) t("1 folder") else t("{0} folders", count)
    else -> if (count == 1) t("1 song") else t("{0} songs", count)
}
