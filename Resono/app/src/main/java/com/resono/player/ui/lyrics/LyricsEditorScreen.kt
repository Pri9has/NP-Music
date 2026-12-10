package com.resono.player.ui.lyrics

import com.resono.player.i18n.t
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.data.lyrics.LrcParser
import com.resono.player.data.repo.LyricsRepository
import com.resono.player.domain.model.Song
import com.resono.player.ui.components.BackTopBar
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.util.formatDuration
import kotlinx.coroutines.launch

/**
 * Write or edit a song's lyrics as LRC text. "Stamp line" puts the current playback
 * time at the start of the line under the cursor and moves to the next line, so a
 * song can be synced by tapping along while it plays.
 */
@Composable
fun LyricsEditorScreen(songId: Long, onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val player = container.player
    val playerState by player.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var song by remember { mutableStateOf<Song?>(null) }
    var original by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<String?>(null) }
    var value by remember { mutableStateOf(TextFieldValue("")) }
    var loaded by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val live = rememberLivePosition(playerState.isPlaying) { player.livePositionMs() }
    val isThisSongPlaying = playerState.current?.songId == songId

    LaunchedEffect(songId) {
        song = container.library.songsByIds(listOf(songId)).firstOrNull()
        val existing = container.lyrics.get(songId)
        original = existing?.text.orEmpty()
        source = existing?.source
        value = TextFieldValue(original)
        loaded = true
    }

    val dirty = loaded && value.text.trim() != original.trim()
    BackHandler(enabled = dirty) { confirmDiscard = true }

    fun save() {
        val s = song ?: return
        scope.launch {
            if (value.text.isBlank()) {
                container.lyrics.delete(songId)
            } else {
                val newSource = if (source == null || source == LyricsRepository.SOURCE_MANUAL) LyricsRepository.SOURCE_MANUAL else t("Edited")
                container.lyrics.save(s, value.text, newSource)
            }
            container.events.show(t("Lyrics saved"))
            onBack()
        }
    }

    /** Stamps the line under the cursor with the current time and moves the cursor to the next line. */
    fun stampLine() {
        val text = value.text
        val cursor = value.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)).let { if (it < 0 || cursor == 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val retagged = LrcParser.retag(text.substring(lineStart, lineEnd), player.livePositionMs())
        val newText = text.substring(0, lineStart) + retagged + text.substring(lineEnd)
        val nextLineStart = (lineStart + retagged.length + 1).coerceAtMost(newText.length)
        value = TextFieldValue(newText, TextRange(nextLineStart))
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        BackTopBar(
            title = song?.title ?: t("Lyrics"),
            onBack = { if (dirty) confirmDiscard = true else onBack() },
            actions = { TextButton(onClick = ::save, enabled = loaded && song != null) { Text(t("Save")) } },
        )
        Text(
            t("Start a line with [mm:ss.xx] to sync it. While the song plays, put the cursor on a line and tap ") +
                t("Stamp line: it gets the current time and the cursor jumps to the next line."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilledTonalButton(onClick = ::stampLine, enabled = isThisSongPlaying) {
                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("Stamp line"))
            }
            IconButton(onClick = { player.seekTo((player.livePositionMs() - 5_000).coerceAtLeast(0)) }, enabled = isThisSongPlaying) {
                Icon(Icons.Rounded.Replay5, contentDescription = t("Back 5 seconds"))
            }
            IconButton(onClick = player::togglePlayPause, enabled = isThisSongPlaying) {
                Icon(
                    if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playerState.isPlaying) t("Pause") else t("Play"),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (isThisSongPlaying) formatDuration(live.value) else t("Play this song to stamp times"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            placeholder = { Text(t("[00:12.30] First line\n[00:15.80] Second line\n\nor paste plain lyrics")) },
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 22.sp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = t("Discard changes?"),
            message = t("Your edits to these lyrics will be lost."),
            confirmLabel = t("Discard"),
            onDismiss = { confirmDiscard = false },
            onConfirm = {
                confirmDiscard = false
                onBack()
            },
        )
    }
}
