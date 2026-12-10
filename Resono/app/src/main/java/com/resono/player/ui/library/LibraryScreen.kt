package com.resono.player.ui.library

import com.resono.player.i18n.t
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.resono.player.AppContainer
import com.resono.player.domain.model.AlphabetIndex
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.MusicGroup
import com.resono.player.domain.model.Song
import com.resono.player.domain.model.SongSort
import com.resono.player.ui.components.AlbumCard
import com.resono.player.ui.components.EmptyState
import com.resono.player.ui.components.GroupRow
import com.resono.player.ui.components.IndexedSongList
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.SongRow
import com.resono.player.ui.components.WhileUiSubscribed
import com.resono.player.ui.components.appViewModel
import com.resono.player.util.pluralSongs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private val library = container.library

    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, WhileUiSubscribed, null)

    val songs: StateFlow<List<Song>?> = container.settings.settings
        .flatMapLatest { library.sortedSongs(it.songSort, it.songSortDescending) }
        .stateIn(viewModelScope, WhileUiSubscribed, null)

    val albums = library.albums.stateIn(viewModelScope, WhileUiSubscribed, null)
    val artists = library.artists.stateIn(viewModelScope, WhileUiSubscribed, null)
    val genres = library.genres.stateIn(viewModelScope, WhileUiSubscribed, null)
    val folders = library.folders.stateIn(viewModelScope, WhileUiSubscribed, null)
    val composers = library.composers.stateIn(viewModelScope, WhileUiSubscribed, null)

    fun setSort(sort: SongSort, descending: Boolean) {
        viewModelScope.launch { container.settings.setSongSort(sort, descending) }
    }
}

private val tabs = listOf("Songs", "Albums", "Artists", "Genres", "Folders", "Composers")

@Composable
fun LibraryScreen() {
    val vm = appViewModel { LibraryViewModel(it) }
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Text(
            t("Library"),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 20.dp, top = 16.dp, bottom = 8.dp),
        )
        ScrollableTabRow(
            selectedTabIndex = pager.currentPage,
            edgePadding = 12.dp,
            containerColor = MaterialTheme.colorScheme.background,
            divider = {},
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = pager.currentPage == index,
                    onClick = { scope.launch { pager.animateScrollToPage(index) } },
                    text = { Text(t(title)) },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            when (page) {
                0 -> SongsTab(vm)
                1 -> AlbumsTab(vm.albums.collectAsStateWithLifecycle().value)
                2 -> GroupListTab(vm.artists.collectAsStateWithLifecycle().value)
                3 -> GroupListTab(vm.genres.collectAsStateWithLifecycle().value)
                4 -> GroupListTab(vm.folders.collectAsStateWithLifecycle().value)
                else -> GroupListTab(vm.composers.collectAsStateWithLifecycle().value)
            }
        }
    }
}

@Composable
private fun SongsTab(vm: LibraryViewModel) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val actions = LocalSongActions.current
    val list = songs ?: return
    if (list.isEmpty()) {
        EmptyState(Icons.Rounded.LibraryMusic, t("No songs yet"), t("Music on this device appears here automatically."))
        return
    }
    val sort = settings?.songSort ?: SongSort.TITLE
    // The A–Z rail follows the name the list is sorted by; date and duration orders have no letters to index.
    val alphabet = remember(list, sort) {
        val key: ((Song) -> String)? = when (sort) {
            SongSort.TITLE -> Song::title
            SongSort.ARTIST -> Song::artist
            SongSort.ALBUM -> Song::album
            SongSort.DATE_ADDED, SongSort.DURATION -> null
        }
        key?.let { k -> AlphabetIndex.build(list.map(k)) }
    }
    val listState = rememberLazyListState()
    IndexedSongList(
        state = listState,
        alphabet = alphabet,
        headerCount = 1,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item(key = "header") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (alphabet != null) 6.dp else 16.dp, end = 0.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(onClick = { actions.shuffle(list) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Shuffle"))
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { actions.play(list, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Play"))
                }
                Spacer(Modifier.weight(1f))
                Text(pluralSongs(list.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                settings?.let { s -> SortMenu(s.songSort, s.songSortDescending, onChange = vm::setSort) }
            }
        }
        itemsIndexed(list, key = { _, song -> song.id }, contentType = { _, _ -> "song" }) { index, song ->
            SongRow(
                song = song,
                onClick = { actions.play(list, index) },
                startPadding = if (alphabet != null) 6.dp else 16.dp,
                endPadding = 0.dp,
            )
        }
    }
}

@Composable
private fun SortMenu(sort: SongSort, descending: Boolean, onChange: (SongSort, Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = t("Sort songs")) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SongSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(t(option.label)) },
                    trailingIcon = { if (option == sort) Icon(Icons.Rounded.Check, contentDescription = t("Selected")) },
                    onClick = {
                        expanded = false
                        onChange(option, descending)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(t("Reverse order")) },
                leadingIcon = { Icon(Icons.Rounded.SwapVert, contentDescription = null) },
                trailingIcon = { if (descending) Icon(Icons.Rounded.Check, contentDescription = t("On")) },
                onClick = {
                    expanded = false
                    onChange(sort, !descending)
                },
            )
        }
    }
}

@Composable
private fun AlbumsTab(albums: List<MusicGroup>?) {
    val actions = LocalSongActions.current
    val list = albums ?: return
    if (list.isEmpty()) {
        EmptyState(Icons.Rounded.LibraryMusic, t("No albums"), t("Albums are built from your files' tags."))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(10.dp),
    ) {
        items(list, key = { it.key }) { album ->
            AlbumCard(album, onClick = { actions.openCollection(CollectionType.ALBUM, album.key) })
        }
    }
}

@Composable
private fun GroupListTab(groups: List<MusicGroup>?) {
    val actions = LocalSongActions.current
    val list = groups ?: return
    if (list.isEmpty()) {
        EmptyState(Icons.Rounded.LibraryMusic, t("Nothing here yet"), t("This view fills in from your files' tags."))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(list, key = { "${it.type}:${it.key}" }) { group ->
            GroupRow(group, onClick = { actions.openCollection(group.type, group.key) })
        }
    }
}
