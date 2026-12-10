package com.resono.player.ui.lyrics

import com.resono.player.i18n.t
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.data.repo.LyricsSearchResult
import com.resono.player.domain.model.LyricsCandidate
import com.resono.player.domain.model.LyricsSettings
import com.resono.player.domain.model.Song
import com.resono.player.domain.model.SongLyrics
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.LocalArtworkVersions
import com.resono.player.util.formatDuration
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private sealed interface LyricsLoad {
    data object Loading : LyricsLoad
    data class Loaded(val lyrics: SongLyrics?) : LyricsLoad
}

private sealed interface SearchUi {
    data object Idle : SearchUi
    data object Searching : SearchUi
    data object NotFound : SearchUi
    data class Failed(val message: String) : SearchUi
    data class Choices(val candidates: List<LyricsCandidate>) : SearchUi
}

private enum class LyricsSheet { TIMING, SEARCH }

private fun LyricsSearchResult.toUi(): SearchUi = when (this) {
    is LyricsSearchResult.Saved -> SearchUi.Idle
    is LyricsSearchResult.Choices -> SearchUi.Choices(candidates)
    LyricsSearchResult.NotFound -> SearchUi.NotFound
    is LyricsSearchResult.Failed -> SearchUi.Failed(message)
}

/** Page 2 of Now Playing: synced lyrics for the current song, plus ways to add or fix them. */
@Composable
fun LyricsPage(
    songId: Long,
    isPlaying: Boolean,
    onOpenStudio: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    /** Music loudness (0–1) from the real-time analyser, for Neon Pulse. */
    loudness: State<Float>? = null,
    /** Bottom part of this area the floating player interface may cover. */
    bottomInset: Dp = 0.dp,
    /** Shows the source label and lyrics menu; auto-hide turns this off with the rest of the interface. */
    chromeVisible: Boolean = true,
    /** Told while the lyrics menu or one of its sheets is open, so auto-hide waits. */
    onBusyChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val savedSettings by container.settings.lyrics.collectAsStateWithLifecycle(initialValue = null)
    val settings = savedSettings ?: LyricsSettings()
    val load by remember(songId) { container.lyrics.observe(songId).map<SongLyrics?, LyricsLoad> { LyricsLoad.Loaded(it) } }
        .collectAsStateWithLifecycle(initialValue = LyricsLoad.Loading)
    var song by remember(songId) { mutableStateOf<Song?>(null) }
    var search by remember(songId) { mutableStateOf<SearchUi>(SearchUi.Idle) }
    var sheet by remember { mutableStateOf<LyricsSheet?>(null) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val lyrics = (load as? LyricsLoad.Loaded)?.lyrics

    LaunchedEffect(songId) {
        val s = container.library.songsByIds(listOf(songId)).firstOrNull()
        if (s != null) container.lyrics.relinkIfMissing(s)
        song = s
    }

    fun runSearch() {
        val s = song ?: return
        search = SearchUi.Searching
        scope.launch { search = container.lyrics.searchOnline(s).toUi() }
    }

    // When this page is opened for a song without lyrics, look them up once (if enabled).
    val autoSearch = savedSettings?.autoSearch == true // only once the real setting is known
    LaunchedEffect(load, song, autoSearch, active) {
        val s = song
        if (active && load is LyricsLoad.Loaded && lyrics == null && s != null && autoSearch &&
            container.lyrics.get(s.id) == null && // fresh check: never replace lyrics that exist
            container.lyrics.claimAutoSearch(s.id)
        ) {
            runSearch()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val s = song
        if (uri == null || s == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                container.lyrics.importFile(s, uri)
                container.events.show(t("Lyrics imported"))
            } catch (e: Exception) {
                container.events.show(e.message ?: t("Couldn't import the file"))
            }
        }
    }

    // Live position plus this song's timing adjustment.
    // Per-frame updates only while this page is visible; otherwise a cheap 250 ms poll.
    val live = rememberLivePosition(isPlaying && active) { container.player.livePositionMs() }
    val offset by rememberUpdatedState(lyrics?.offsetMs ?: 0L)
    val position = remember { derivedStateOf { live.value + offset } }

    Box(modifier) {
        when {
            load is LyricsLoad.Loading -> Unit
            lyrics != null && !lyrics.parsed.isEmpty -> LyricsDisplay(
                lyrics = lyrics.parsed,
                settings = settings,
                position = position,
                artworkSongId = songId,
                artworkVersion = LocalArtworkVersions.current[songId] ?: 0L,
                loudness = loudness,
                bottomInset = bottomInset,
                onLineClick = { line -> container.player.seekTo((line.startMs - offset).coerceAtLeast(0)) },
                modifier = Modifier.fillMaxSize(),
            )
            else -> NoLyrics(
                bottomInset = bottomInset,
                state = search,
                onSearch = ::runSearch,
                onSearchManually = { sheet = LyricsSheet.SEARCH },
                onWrite = { onOpenEditor(songId) },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onPick = { candidate ->
                    val s = song ?: return@NoLyrics
                    scope.launch {
                        container.lyrics.saveCandidate(s, candidate)
                        search = SearchUi.Idle
                    }
                },
            )
        }

        // Source credit and menu; they fade out (sliding up) when the player interface hides.
        AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier.align(Alignment.TopEnd),
            enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { -it / 2 },
            exit = fadeOut(tween(520)) + slideOutVertically(tween(520)) { -it / 2 },
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (lyrics != null) {
                Text(
                    lyrics.source + if (!lyrics.parsed.synced) t(" · not synced") else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = t("Lyrics options")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(t("Search online")) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        onClick = {
                            menu = false
                            if (lyrics == null) runSearch() else sheet = LyricsSheet.SEARCH
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (lyrics == null) t("Write lyrics") else t("Edit lyrics")) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; onOpenEditor(songId) },
                    )
                    if (lyrics?.parsed?.synced == true) {
                        DropdownMenuItem(
                            text = { Text(t("Adjust timing")) },
                            leadingIcon = { Icon(Icons.Rounded.Timer, null) },
                            onClick = { menu = false; sheet = LyricsSheet.TIMING },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(t("Import .lrc file")) },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                        onClick = { menu = false; importLauncher.launch(arrayOf("*/*")) },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Lyrics style settings")) },
                        leadingIcon = { Icon(Icons.Rounded.Palette, null) },
                        onClick = { menu = false; onOpenStudio() },
                    )
                    if (lyrics != null) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(t("Delete lyrics")) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menu = false; confirmDelete = true },
                        )
                    }
                }
            }
        }
        }
    }

    val busy = menu || sheet != null || confirmDelete
    DisposableEffect(busy) {
        onBusyChange(busy)
        onDispose { onBusyChange(false) }
    }

    when (sheet) {
        LyricsSheet.TIMING -> TimingSheet(
            offsetMs = lyrics?.offsetMs ?: 0L,
            onChange = { value -> scope.launch { container.lyrics.setOffset(songId, value) } },
            onDismiss = { sheet = null },
        )
        LyricsSheet.SEARCH -> song?.let { s ->
            SearchSheet(
                song = s,
                onPick = { candidate ->
                    sheet = null
                    scope.launch {
                        container.lyrics.saveCandidate(s, candidate)
                        container.events.show(t("Lyrics saved"))
                    }
                },
                onDismiss = { sheet = null },
            )
        }
        null -> Unit
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = t("Delete lyrics?"),
            message = t("The saved lyrics for this song are removed. You can add them again any time."),
            confirmLabel = t("Delete"),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                container.lyrics.claimAutoSearch(songId) // don't immediately fetch them again
                search = SearchUi.Idle
                scope.launch { container.lyrics.delete(songId) }
            },
        )
    }
}

@Composable
private fun NoLyrics(
    bottomInset: Dp,
    state: SearchUi,
    onSearch: () -> Unit,
    onSearchManually: () -> Unit,
    onWrite: () -> Unit,
    onImport: () -> Unit,
    onPick: (LyricsCandidate) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // Scrolls when there is little room (e.g. below the cover), centred otherwise.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val roomForList = ((maxHeight - bottomInset) * 0.6f).coerceIn(120.dp, 320.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight)
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp + bottomInset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            SearchUi.Searching -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(t("Looking for lyrics…"), color = scheme.onSurfaceVariant)
            }
            is SearchUi.Choices -> {
                Text(t("Which one matches this song?"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = roomForList)) {
                    items(state.candidates, key = { it.id }) { CandidateRow(it, onClick = { onPick(it) }) }
                }
                TextButton(onClick = onWrite) { Text(t("None of these, write my own")) }
            }
            else -> {
                Text(
                    when (state) {
                        SearchUi.NotFound -> t("No lyrics found online for this song")
                        is SearchUi.Failed -> state.message
                        else -> t("No lyrics yet")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    t("Search online, write them yourself or import an .lrc file."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = if (state == SearchUi.NotFound) onSearchManually else onSearch) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when (state) {
                            SearchUi.NotFound -> t("Search with other words")
                            is SearchUi.Failed -> t("Try again")
                            else -> t("Search online")
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onWrite) { Text(t("Write")) }
                    OutlinedButton(onClick = onImport) { Text(t("Import .lrc")) }
                }
            }
        }
    }
    }
}

@Composable
private fun CandidateRow(candidate: LyricsCandidate, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(candidate.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(candidate.artist, candidate.album, formatDuration((candidate.durationSec * 1000).roundToLong())).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(shape = RoundedCornerShape(6.dp), color = if (candidate.isSynced) scheme.primary.copy(alpha = 0.18f) else scheme.surfaceVariant) {
            Text(
                if (candidate.isSynced) t("Synced") else t("Plain"),
                style = MaterialTheme.typography.labelSmall,
                color = if (candidate.isSynced) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimingSheet(offsetMs: Long, onChange: (Long) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(offsetMs) }
    fun update(newValue: Long) {
        value = newValue.coerceIn(-30_000, 30_000)
        onChange(value)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Text(t("Lyrics timing"), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                t("Lyrics late? Tap +. Early? Tap −. Saved for this song only."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                when {
                    value == 0L -> t("No adjustment")
                    value > 0 -> String.format(Locale.US, "Shown %.1f s earlier", value / 1000f)
                    else -> String.format(Locale.US, "Shown %.1f s later", abs(value) / 1000f)
                },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-500L to "−0.5 s", -100L to "−0.1 s", 100L to "+0.1 s", 500L to "+0.5 s").forEach { (delta, label) ->
                    FilledTonalButton(onClick = { update(value + delta) }, modifier = Modifier.weight(1f)) { Text(label, maxLines = 1) }
                }
            }
            TextButton(onClick = { update(0L) }) { Text(t("Reset")) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(song: Song, onPick: (LyricsCandidate) -> Unit, onDismiss: () -> Unit) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var state by remember { mutableStateOf<SearchUi>(SearchUi.Idle) }
    fun go() {
        state = SearchUi.Searching
        scope.launch { state = container.lyrics.searchCandidates(title.trim(), artist.trim()).toUi() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Text(t("Search lyrics"), style = MaterialTheme.typography.titleLarge)
            Text(
                t("Your file: {0}. Pick a result with a similar length.", formatDuration(song.durationMs)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(t("Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text(t("Artist")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Button(onClick = ::go, enabled = title.isNotBlank() && state != SearchUi.Searching) { Text(t("Search")) }
            Spacer(Modifier.height(8.dp))
            when (val s = state) {
                SearchUi.Searching -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                SearchUi.NotFound -> Text(t("No results."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                is SearchUi.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
                is SearchUi.Choices -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(s.candidates, key = { it.id }) { CandidateRow(it, onClick = { onPick(it) }) }
                }
                SearchUi.Idle -> Unit
            }
        }
    }
}
