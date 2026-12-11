package com.resono.player.ui.player

import com.resono.player.ui.components.ScrollingText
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.resono.player.playback.QueueEntry
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.BackTopBar
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.EmptyState
import com.resono.player.util.pluralSongs

@Composable
fun QueueScreen(onBack: () -> Unit) {
    val player = LocalContext.current.appContainer.player
    val queue by player.queue.collectAsStateWithLifecycle()
    val state by player.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var confirmClear by remember { mutableStateOf(false) }
    val currentPosition = queue.indexOfFirst { it.index == state.currentIndex }

    LaunchedEffect(Unit) {
        if (currentPosition > 0) listState.scrollToItem((currentPosition - 1).coerceAtLeast(0))
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        BackTopBar(
            title = t("Queue"),
            onBack = onBack,
            actions = {
                if (queue.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.ClearAll, contentDescription = t("Clear queue")) }
                }
            },
        )
        if (queue.isEmpty()) {
            EmptyState(Icons.AutoMirrored.Rounded.QueueMusic, t("Queue is empty"), t("Play something from your library to fill it."))
            return@Column
        }
        Text(
            "${pluralSongs(queue.size)}${if (state.shuffle) " • shuffled order" else ""}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
        )
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(queue, key = { _, e -> "${e.index}:${e.songId}" }) { position, entry ->
                QueueRow(
                    entry = entry,
                    isCurrent = entry.index == state.currentIndex,
                    canMove = !state.shuffle,
                    canMoveUp = position > 0,
                    canMoveDown = position < queue.lastIndex,
                    onClick = { player.skipToQueueIndex(entry.index) },
                    onRemove = { player.removeFromQueue(entry.index) },
                    onMoveUp = { player.moveInQueue(entry.index, entry.index - 1) },
                    onMoveDown = { player.moveInQueue(entry.index, entry.index + 1) },
                )
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = t("Clear the queue?"),
            message = t("Playback stops and the queue is emptied."),
            confirmLabel = t("Clear"),
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                player.clearQueue()
                onBack()
            },
        )
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    isCurrent: Boolean,
    canMove: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isCurrent) scheme.primary.copy(alpha = 0.10f) else scheme.background)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(entry.songId, Modifier.size(44.dp), RoundedCornerShape(10.dp), 18.dp)
            if (isCurrent) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(scheme.background.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.GraphicEq, contentDescription = t("Now playing"), tint = scheme.primary) }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ScrollingText(
                entry.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) scheme.primary else scheme.onSurface,
                scroll = isCurrent,
            )
            Text(entry.artist, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = t("Queue options")) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (canMove && canMoveUp) {
                    DropdownMenuItem(
                        text = { Text(t("Move up")) },
                        leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null) },
                        onClick = { menu = false; onMoveUp() },
                    )
                }
                if (canMove && canMoveDown) {
                    DropdownMenuItem(
                        text = { Text(t("Move down")) },
                        leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null) },
                        onClick = { menu = false; onMoveDown() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(t("Remove from queue")) },
                    leadingIcon = { Icon(Icons.Rounded.Close, null) },
                    onClick = { menu = false; onRemove() },
                )
            }
        }
    }
}
