package com.resono.player.ui.playlists

import com.resono.player.i18n.t
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.domain.model.PlaylistTrack
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.EmptyState
import com.resono.player.ui.components.ExtraMenuItem
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.PlaylistCoverImage
import com.resono.player.ui.components.SongRow
import com.resono.player.ui.components.TextInputDialog
import com.resono.player.util.formatDuration
import com.resono.player.util.formatTotalDuration
import com.resono.player.util.pluralSongs
import kotlinx.coroutines.launch

private val ReorderRowHeight = 64.dp

@Composable
fun PlaylistDetailScreen(playlistId: Long, onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val repo = container.playlists
    val name by remember(playlistId) { repo.playlistName(playlistId) }.collectAsStateWithLifecycle(initialValue = null)
    val tracks by remember(playlistId) { repo.tracks(playlistId) }.collectAsStateWithLifecycle(initialValue = null)
    val actions = LocalSongActions.current
    val scope = container.appScope
    val haptics = LocalHapticFeedback.current
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var coverSheet by remember { mutableStateOf(false) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    val songs = tracks.orEmpty().map { it.song }
    val title = name ?: t("Playlist")

    // Reordering: a local copy of the order follows the drag; the database is updated on release.
    var order by remember { mutableStateOf<List<PlaylistTrack>>(emptyList()) }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(tracks) { if (draggingId == null) tracks?.let { order = it } }
    val rowPx = with(LocalDensity.current) { ReorderRowHeight.toPx() }
    BackHandler(enabled = reordering) { reordering = false }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val count = repo.export(playlistId, uri)
                container.events.show(t("Exported {0}", pluralSongs(count)))
            } catch (e: Exception) {
                container.events.show(t("Export failed: {0}", e.message ?: t("unknown error")))
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "header") {
            val scheme = MaterialTheme.colorScheme
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.18f), scheme.background)))
                    .statusBarsPadding(),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (reordering) reordering = false else onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back"))
                    }
                    Spacer(Modifier.weight(1f))
                    if (reordering) {
                        TextButton(onClick = { reordering = false }) { Text(t("Done")) }
                    } else {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = t("Playlist options")) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(t("Add songs")) },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null) },
                                    onClick = { menu = false; actions.addSongsToPlaylist(playlistId) },
                                )
                                DropdownMenuItem(
                                    text = { Text(t("Change cover")) },
                                    leadingIcon = { Icon(Icons.Rounded.Image, null) },
                                    onClick = { menu = false; coverSheet = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(t("Edit order")) },
                                    leadingIcon = { Icon(Icons.Rounded.SwapVert, null) },
                                    enabled = songs.size > 1,
                                    onClick = { menu = false; reordering = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(t("Rename")) },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                    onClick = { menu = false; renaming = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(t("Export as M3U8")) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                    enabled = songs.isNotEmpty(),
                                    onClick = { menu = false; exportLauncher.launch("$title.m3u8") },
                                )
                                DropdownMenuItem(
                                    text = { Text(t("Add all to queue")) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                                    enabled = songs.isNotEmpty(),
                                    onClick = { menu = false; actions.addToQueue(songs) },
                                )
                                DropdownMenuItem(
                                    text = { Text(t("Delete playlist")) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                    onClick = { menu = false; confirmDelete = true },
                                )
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Tap the cover to change it.
                    Box(Modifier.clickable { coverSheet = true }) {
                        PlaylistCoverImage(playlistId, songs.firstOrNull()?.id, Modifier.size(180.dp), RoundedCornerShape(24.dp), 56.dp)
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(34.dp)
                                .shadow(4.dp, CircleShape)
                                .background(scheme.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = t("Change cover"), tint = scheme.onSurface, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(
                        "${pluralSongs(songs.size)} • ${formatTotalDuration(songs.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    if (reordering) {
                        Text(
                            t("Drag the handles to change the order"),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (songs.isNotEmpty()) {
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
                                FilledTonalIconButton(onClick = { actions.addSongsToPlaylist(playlistId) }) {
                                    Icon(Icons.Rounded.Add, contentDescription = t("Add songs"))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        val list = tracks
        if (list != null && list.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.fillMaxWidth().height(300.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f)) {
                        EmptyState(Icons.AutoMirrored.Rounded.QueueMusic, t("Empty playlist"), t("Add songs from your library to fill it."))
                    }
                    OutlinedButton(onClick = { actions.addSongsToPlaylist(playlistId) }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(t("Add songs"))
                    }
                }
            }
        }
        if (list != null && !reordering) {
            itemsIndexed(list, key = { _, t -> t.entryId }) { index, track ->
                SongRow(
                    song = track.song,
                    onClick = { actions.play(songs, index) },
                    extraMenuItems = buildList {
                        if (index > 0) add(ExtraMenuItem(t("Move up"), Icons.Rounded.ArrowUpward) { scope.launch { repo.move(playlistId, index, index - 1) } })
                        if (index < list.lastIndex) add(ExtraMenuItem(t("Move down"), Icons.Rounded.ArrowDownward) { scope.launch { repo.move(playlistId, index, index + 1) } })
                        add(ExtraMenuItem(t("Remove from playlist"), Icons.Rounded.RemoveCircleOutline) { scope.launch { repo.removeEntry(playlistId, track.entryId) } })
                    },
                )
            }
        }
        if (list != null && reordering) {
            itemsIndexed(order, key = { _, t -> t.entryId }) { _, track ->
                val dragging = draggingId == track.entryId
                ReorderRow(
                    track = track,
                    dragging = dragging,
                    offset = if (dragging) dragOffset else 0f,
                    modifier = Modifier.animateItem(placementSpec = if (dragging) null else spring()),
                    onDragStart = {
                        draggingId = track.entryId
                        dragOffset = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { dy ->
                        dragOffset += dy
                        val idx = order.indexOfFirst { it.entryId == track.entryId }
                        if (idx >= 0) {
                            if (dragOffset > rowPx / 2 && idx < order.lastIndex) {
                                order = order.toMutableList().apply { add(idx + 1, removeAt(idx)) }
                                dragOffset -= rowPx
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (dragOffset < -rowPx / 2 && idx > 0) {
                                order = order.toMutableList().apply { add(idx - 1, removeAt(idx)) }
                                dragOffset += rowPx
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    },
                    onDragEnd = {
                        val from = list.indexOfFirst { it.entryId == track.entryId }
                        val to = order.indexOfFirst { it.entryId == track.entryId }
                        draggingId = null
                        dragOffset = 0f
                        if (from >= 0 && to >= 0 && from != to) scope.launch { repo.move(playlistId, from, to) }
                    },
                    onRemove = { scope.launch { repo.removeEntry(playlistId, track.entryId) } },
                )
            }
        }
    }

    if (coverSheet) {
        PlaylistCoverSheet(playlistId = playlistId, onDismiss = { coverSheet = false })
    }
    if (renaming) {
        TextInputDialog(
            title = t("Rename playlist"),
            initialValue = title,
            onDismiss = { renaming = false },
            onConfirm = { newName ->
                renaming = false
                scope.launch { repo.rename(playlistId, newName) }
            },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = t("Delete “{0}”?", title),
            message = t("The playlist is removed from N Music. Your music files are not touched."),
            confirmLabel = t("Delete"),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                scope.launch { repo.delete(playlistId) }
                onBack()
            },
        )
    }
}

/** A song in "Edit order" mode: drag the handle to move it, or remove it. */
@Composable
private fun ReorderRow(
    track: PlaylistTrack,
    dragging: Boolean,
    offset: Float,
    modifier: Modifier,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onRemove: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val start by rememberUpdatedState(onDragStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    Row(
        modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = offset }
            .fillMaxWidth()
            .height(ReorderRowHeight)
            .then(if (dragging) Modifier.shadow(8.dp, RoundedCornerShape(12.dp)) else Modifier)
            .background(if (dragging) scheme.surfaceContainerHigh else scheme.background)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onRemove) {
            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = t("Remove {0}", track.song.title), tint = scheme.error)
        }
        ArtworkImage(track.song.id, Modifier.size(44.dp), RoundedCornerShape(10.dp), 18.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${track.song.artist} • ${formatDuration(track.song.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .size(48.dp)
                .pointerInput(track.entryId) {
                    detectDragGestures(
                        onDragStart = { start() },
                        onDragEnd = { end() },
                        onDragCancel = { end() },
                        onDrag = { change, amount ->
                            change.consume()
                            drag(amount.y)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.DragHandle, contentDescription = t("Drag to reorder"), tint = scheme.onSurfaceVariant)
        }
    }
}
