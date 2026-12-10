package com.resono.player.ui.library

import com.resono.player.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.resono.player.AppContainer
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.Song
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.EmptyState
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.SongRow
import com.resono.player.ui.components.WhileUiSubscribed
import com.resono.player.ui.components.appViewModel
import com.resono.player.util.formatTotalDuration
import com.resono.player.util.pluralSongs
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class CollectionViewModel(container: AppContainer, type: CollectionType, key: String) : ViewModel() {
    val songs: StateFlow<List<Song>?> = container.library.collection(type, key)
        .stateIn(viewModelScope, WhileUiSubscribed, null)
}

/** Song list for an album, artist, genre, folder, composer or smart collection. */
@Composable
fun CollectionScreen(type: CollectionType, key: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "${type.name}:$key") { CollectionViewModel(it, type, key) }
    val songs by vm.songs.collectAsStateWithLifecycle()
    val actions = LocalSongActions.current
    val list = songs

    val title = when (type) {
        CollectionType.ALBUM -> list?.firstOrNull()?.album ?: t("Album")
        CollectionType.FOLDER -> key.trimEnd('/').substringAfterLast('/').ifEmpty { key }
        CollectionType.ARTIST, CollectionType.GENRE, CollectionType.COMPOSER -> key
        else -> type.title
    }
    val subtitle = when (type) {
        CollectionType.ALBUM -> list?.firstOrNull()?.let { s -> listOfNotNull(s.artist, s.year.takeIf { it > 0 }?.toString()).joinToString(" • ") }
        CollectionType.FOLDER -> key
        else -> type.title
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            CollectionHeader(
                type = type,
                title = title,
                subtitle = subtitle,
                songs = list.orEmpty(),
                onBack = onBack,
            )
        }
        when {
            list == null -> Unit
            list.isEmpty() -> item {
                Box(Modifier.height(320.dp)) {
                    EmptyState(
                        Icons.Rounded.LibraryMusic,
                        t("Nothing here yet"),
                        when (type) {
                            CollectionType.FAVORITES -> t("Tap the heart on any song to add it to your favorites.")
                            CollectionType.RECENTLY_PLAYED, CollectionType.MOST_PLAYED -> t("Play some music and it will show up here.")
                            else -> t("No songs match.")
                        },
                    )
                }
            }
            else -> itemsIndexed(list, key = { _, s -> s.id }) { index, song ->
                SongRow(
                    song = song,
                    onClick = { actions.play(list, index) },
                    leadingNumber = if (type == CollectionType.ALBUM) song.trackNumber.takeIf { it > 0 } ?: (index + 1) else null,
                )
            }
        }
    }
}

@Composable
private fun CollectionHeader(
    type: CollectionType,
    title: String,
    subtitle: String?,
    songs: List<Song>,
    onBack: () -> Unit,
) {
    val actions = LocalSongActions.current
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.18f), scheme.background)))
            .statusBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back")) }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }, enabled = songs.isNotEmpty()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = t("More"))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(t("Add all to queue")) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                        onClick = { menu = false; actions.addToQueue(songs) },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Add all to playlist")) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                        onClick = { menu = false; actions.addToPlaylist(songs) },
                    )
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtworkImage(
                songId = songs.firstOrNull()?.id,
                modifier = Modifier.size(if (type == CollectionType.ALBUM) 220.dp else 168.dp),
                shape = if (type == CollectionType.ARTIST) CircleShape else RoundedCornerShape(24.dp),
                placeholderIconSize = 56.dp,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (songs.isNotEmpty()) {
                Text(
                    "${pluralSongs(songs.size)} • ${formatTotalDuration(songs.sumOf { it.durationMs })}",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { actions.play(songs, 0) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("Play"))
                    }
                    FilledTonalButton(onClick = { actions.shuffle(songs) }) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("Shuffle"))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
