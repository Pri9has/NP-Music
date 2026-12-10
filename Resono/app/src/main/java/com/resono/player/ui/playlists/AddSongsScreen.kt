package com.resono.player.ui.playlists

import com.resono.player.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.domain.model.AlphabetIndex
import com.resono.player.domain.model.Song
import com.resono.player.domain.model.SongSort
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.EmptyState
import com.resono.player.ui.components.IndexedSongList
import com.resono.player.util.formatDuration
import com.resono.player.util.pluralSongs
import kotlinx.coroutines.launch

/**
 * Picks songs from the library to add to a playlist: search, tap to select as many as
 * you like (or select all), then add them in one go. Songs already in the playlist are
 * marked and can't be selected again, so no duplicates are added by mistake.
 */
@Composable
fun AddSongsScreen(playlistId: Long, onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val songs by remember { container.library.sortedSongs(SongSort.TITLE, false) }.collectAsStateWithLifecycle(initialValue = null)
    val inPlaylist by remember(playlistId) { container.playlists.songIds(playlistId) }.collectAsStateWithLifecycle(initialValue = emptySet())
    val name by remember(playlistId) { container.playlists.playlistName(playlistId) }.collectAsStateWithLifecycle(initialValue = null)
    var query by rememberSaveable { mutableStateOf("") }
    val selected = remember { mutableStateMapOf<Long, Unit>() }
    val listState = rememberLazyListState()

    val all = songs.orEmpty()
    val filtered = remember(all, query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { s ->
            s.title.contains(q, ignoreCase = true) || s.artist.contains(q, ignoreCase = true) || s.album.contains(q, ignoreCase = true)
        }
    }
    val alphabet = remember(filtered, query) { if (query.isBlank()) AlphabetIndex.build(filtered.map { it.title }) else null }
    val selectable = filtered.filter { it.id !in inPlaylist }
    val allSelected = selectable.isNotEmpty() && selectable.all { selected.containsKey(it.id) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back")) }
            Column(Modifier.weight(1f)) {
                Text(t("Add songs"), style = MaterialTheme.typography.titleLarge)
                name?.let {
                    Text(t("to {0}", it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TextButton(
                onClick = {
                    if (allSelected) selectable.forEach { selected.remove(it.id) } else selectable.forEach { selected[it.id] = Unit }
                },
                enabled = selectable.isNotEmpty(),
            ) { Text(if (allSelected) t("Clear") else t("Select all")) }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text(t("Search songs, artists, albums")) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = t("Clear search")) }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        Spacer(Modifier.height(4.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                songs == null -> Unit
                all.isEmpty() -> EmptyState(Icons.Rounded.LibraryMusic, t("No songs yet"), t("Music on this device appears here automatically."))
                filtered.isEmpty() -> EmptyState(Icons.Rounded.Search, t("No matches"), t("Try another word."))
                else -> IndexedSongList(
                    state = listState,
                    alphabet = alphabet,
                    headerCount = 0,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(filtered, key = { it.id }, contentType = { "pick" }) { song ->
                        val added = song.id in inPlaylist
                        PickRow(
                            song = song,
                            added = added,
                            checked = selected.containsKey(song.id),
                            onToggle = { if (selected.containsKey(song.id)) selected.remove(song.id) else selected[song.id] = Unit },
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        val count = selected.size
        Button(
            onClick = {
                // Library order, skipping anything that meanwhile got into the playlist.
                val ids = all.filter { selected.containsKey(it.id) }.map { it.id }
                val playlistName = name ?: t("the playlist")
                container.appScope.launch {
                    val result = container.playlists.addSongs(playlistId, ids)
                    container.events.show(addedMessage(result.added, result.skipped, playlistName))
                }
                onBack()
            },
            enabled = count > 0,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .height(50.dp),
        ) { Text(if (count == 0) t("Select songs to add") else t("Add {0}", pluralSongs(count))) }
    }
}

/** "Added 3 songs to Road trip", noting any that were already there. */
fun addedMessage(added: Int, skipped: Int, playlistName: String): String = when {
    added == 0 && skipped > 0 -> if (skipped == 1) t("Already in {0}", playlistName) else t("All {0} are already in {1}", pluralSongs(skipped), playlistName)
    skipped == 0 -> t("Added {0} to {1}", pluralSongs(added), playlistName)
    else -> t("Added {0} to {1} ({2} already there)", pluralSongs(added), playlistName, pluralSongs(skipped))
}

@Composable
private fun PickRow(song: Song, added: Boolean, checked: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !added, onClick = onToggle)
            .padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .alpha(if (added) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(song.id, Modifier.size(46.dp), RoundedCornerShape(10.dp), 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (added) t("In this playlist") else "${song.artist} • ${formatDuration(song.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (added) scheme.primary else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (added) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = t("Already in playlist"), tint = scheme.primary)
            }
        } else {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}
