package com.resono.player.ui.tags

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.resono.player.BuildConfig
import com.resono.player.appContainer
import com.resono.player.data.artwork.OnlineArtworkClient
import com.resono.player.data.artwork.OnlineCover
import com.resono.player.data.scanner.SongFiles
import com.resono.player.data.tags.TagEdit
import com.resono.player.data.tags.TagMath
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.Song
import com.resono.player.i18n.t
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.help.FullScreenPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Which song tool is open: the tag editor or the online cover search. */
sealed interface SongTool {
    val song: Song

    data class EditTags(override val song: Song) : SongTool
    data class FindCover(override val song: Song) : SongTool
    data class Delete(override val song: Song) : SongTool
}

/** Opens the song tools from any song menu; [SongToolsHost] shows them. */
class SongTools {
    private val _open = MutableStateFlow<SongTool?>(null)
    val open: StateFlow<SongTool?> = _open.asStateFlow()

    fun editTags(song: Song) {
        _open.value = SongTool.EditTags(song)
    }

    fun findCover(song: Song) {
        _open.value = SongTool.FindCover(song)
    }

    /** Deletes the song's file from the phone, after the user confirms. */
    fun delete(song: Song) {
        _open.value = SongTool.Delete(song)
    }

    fun close() {
        _open.value = null
    }
}

@Composable
fun SongToolsHost() {
    val tools = LocalContext.current.appContainer.songTools
    when (val tool = tools.open.collectAsStateWithLifecycle().value) {
        is SongTool.EditTags -> TagEditorDialog(tool.song, onDismiss = tools::close)
        is SongTool.FindCover -> CoverSearchPage(tool.song, onClose = tools::close)
        is SongTool.Delete -> DeleteSongFlow(tool.song, onDone = tools::close)
        null -> Unit
    }
}

// region Delete

/**
 * Asks the user, then deletes the file: through Android's own confirmation on Android 10 and
 * later, or after granting the storage permission on older versions. The song then leaves the
 * queue and the library.
 */
@Composable
private fun DeleteSongFlow(song: Song, onDone: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    // 0: asking in N Music; each later value runs the deletion (again).
    var attempt by remember(song.path) { mutableIntStateOf(0) }
    var pending by remember(song.path) { mutableStateOf<SongFiles.Step.Confirm?>(null) }
    suspend fun finish(step: SongFiles.Step) {
        when (step) {
            SongFiles.Step.Deleted -> {
                container.player.removeSongFromQueue(song.id)
                container.library.scan()
                container.events.show(t("Deleted “{0}”", song.title))
            }
            is SongFiles.Step.Failed -> container.events.show(step.message)
            else -> Unit
        }
        onDone()
    }
    val androidConfirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val step = pending
        if (result.resultCode == Activity.RESULT_OK && step != null) {
            container.appScope.launch { finish(SongFiles.afterConfirm(context, song, step)) }
        } else {
            onDone()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            attempt++
        } else {
            container.events.show(t("Deleting needs permission to change files on your phone"))
            onDone()
        }
    }
    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        when (val step = SongFiles.start(context, song)) {
            is SongFiles.Step.Confirm -> {
                pending = step
                androidConfirm.launch(IntentSenderRequest.Builder(step.sender).build())
            }
            SongFiles.Step.NeedsPermission -> permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else -> finish(step)
        }
    }
    if (attempt == 0) {
        ConfirmDialog(
            title = t("Delete “{0}”?", song.title),
            message = t("The file is deleted from your phone for good, not only from N Music:\n{0}", song.path),
            confirmLabel = t("Delete"),
            onDismiss = onDone,
            onConfirm = { attempt = 1 },
        )
    }
}

// endregion

// region Tag editor

@Composable
private fun TagEditorDialog(song: Song, onDismiss: () -> Unit) {
    val container = LocalContext.current.appContainer
    val edited = remember(song.path) { container.library.tagEdits.get(song.path) != null }
    var title by rememberSaveable { mutableStateOf(song.title) }
    var artist by rememberSaveable { mutableStateOf(song.artist) }
    var album by rememberSaveable { mutableStateOf(song.album) }
    var genre by rememberSaveable { mutableStateOf(song.genre.orEmpty()) }
    var composer by rememberSaveable { mutableStateOf(song.composer.orEmpty()) }
    var year by rememberSaveable { mutableStateOf(if (song.year > 0) song.year.toString() else "") }
    var track by rememberSaveable { mutableStateOf(if (song.trackNumber > 0) song.trackNumber.toString() else "") }
    val edit = TagEdit(title, artist, album, genre, composer, TagMath.number(year), TagMath.number(track))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Edit tags")) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TagField(t("Title"), title) { title = it }
                TagField(t("Artist"), artist) { artist = it }
                TagField(t("Album"), album) { album = it }
                TagField(t("Genre"), genre) { genre = it }
                TagField(t("Composer"), composer) { composer = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagField(t("Year"), year, Modifier.weight(1f), numeric = true) { year = it.filter(Char::isDigit).take(4) }
                    TagField(t("Track"), track, Modifier.weight(1f), numeric = true) { track = it.filter(Char::isDigit).take(3) }
                }
                Text(
                    t("Changes show everywhere in N Music and are kept in backups. Your music file isn't changed."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (edited) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            container.appScope.launch {
                                container.library.editTags(song, null)
                                container.events.show(t("Back to the file's own tags"))
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) { Text(t("Use the file's own tags")) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = edit.isValid,
                onClick = {
                    onDismiss()
                    container.appScope.launch {
                        container.library.editTags(song, edit)
                        container.events.show(t("Tags saved"))
                    }
                },
            ) { Text(t("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun TagField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), numeric: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

// endregion

// region Online cover search

private sealed interface SearchState {
    data object Idle : SearchState
    data object Searching : SearchState
    data class Results(val covers: List<OnlineCover>) : SearchState
    data object Failed : SearchState
}

@Composable
private fun CoverSearchPage(song: Song, onClose: () -> Unit) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    val client = remember { OnlineArtworkClient("NMusic/${BuildConfig.VERSION_NAME} (Android music player)") }
    val unknown = setOf(t("Unknown artist"), "Unknown artist", "<unknown>")
    val initial = listOf(song.artist.takeUnless { it in unknown }, song.album.takeUnless { it.isBlank() } ?: song.title)
        .filterNotNull().joinToString(" ")
    var query by rememberSaveable { mutableStateOf(initial) }
    var state by remember { mutableStateOf<SearchState>(SearchState.Idle) }
    var chosen by remember { mutableStateOf<OnlineCover?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun search() {
        val words = query.trim()
        if (words.isEmpty()) return
        state = SearchState.Searching
        scope.launch {
            state = try {
                SearchState.Results(withContext(Dispatchers.IO) { client.search(words) })
            } catch (e: Exception) {
                SearchState.Failed
            }
        }
    }
    LaunchedEffect(Unit) { search() }

    FullScreenPage(t("Find cover online"), onClose) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text(t("Album and artist")) },
            trailingIcon = { IconButton(onClick = ::search) { Icon(Icons.Rounded.Search, contentDescription = t("Search")) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Text(
            t("Covers come from the iTunes and Deezer catalogues. Only these search words are sent."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp),
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (val s = state) {
                SearchState.Idle, SearchState.Searching -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                SearchState.Failed -> Message(t("Couldn't search. Check your internet connection and try again."))
                is SearchState.Results -> if (s.covers.isEmpty()) {
                    Message(t("No covers found. Try other words, like only the album name."))
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(s.covers, key = { it.imageUrl }) { cover ->
                            Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { chosen = cover }) {
                                AsyncImage(
                                    model = cover.thumbnailUrl,
                                    contentDescription = cover.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)),
                                )
                                Text(cover.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                Text(cover.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (saving) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f)) {
                    Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
        }
    }

    chosen?.let { cover ->
        UseCoverDialog(
            song = song,
            cover = cover,
            onDismiss = { chosen = null },
            onUse = { wholeAlbum ->
                chosen = null
                saving = true
                container.appScope.launch {
                    try {
                        val songs = if (wholeAlbum) {
                            container.library.collection(CollectionType.ALBUM, song.albumId.toString()).first().ifEmpty { listOf(song) }
                        } else {
                            listOf(song)
                        }
                        val bytes = withContext(Dispatchers.IO) { client.download(cover.imageUrl) }
                        container.customArtwork.saveDownloaded(songs, bytes)
                        container.events.show(if (songs.size == 1) t("Cover saved") else t("Cover saved for {0} songs", songs.size))
                        withContext(Dispatchers.Main) { onClose() }
                    } catch (e: IOException) {
                        container.events.show(t("Couldn't download that cover. Try again or pick another."))
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
}

@Composable
private fun UseCoverDialog(song: Song, cover: OnlineCover, onDismiss: () -> Unit, onUse: (wholeAlbum: Boolean) -> Unit) {
    var wholeAlbum by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Use this cover?")) },
        text = {
            Column {
                AsyncImage(
                    model = cover.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(160.dp).clip(RoundedCornerShape(16.dp)).align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(12.dp))
                Text("${cover.title} · ${cover.artist}", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(t("Every song of “{0}”", song.album), wholeAlbum) { wholeAlbum = true }
                ChoiceRow(t("Only “{0}”", song.title), !wholeAlbum) { wholeAlbum = false }
                Text(
                    t("It replaces the cover in N Music only. You can restore the original from Edit cover."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onUse(wholeAlbum) }) { Text(t("Use cover")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

// endregion
