package com.resono.player.ui.search

import com.resono.player.i18n.t
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.resono.player.AppContainer
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.SearchResults
import com.resono.player.ui.components.AlbumCard
import com.resono.player.ui.components.EmptyState
import com.resono.player.ui.components.GroupRow
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.SectionHeader
import com.resono.player.ui.components.SongRow
import com.resono.player.ui.components.WhileUiSubscribed
import com.resono.player.ui.components.appViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(container: AppContainer) : ViewModel() {

    /**
     * The text field's state, held as snapshot state so the field reads and writes
     * it synchronously.
     *
     * Root cause of the old bug: the query lived in a StateFlow that the screen
     * collected with collectAsState. Every keystroke made a round trip through a
     * coroutine and came back to the field at least a frame later. Once results
     * appeared, the results list made frames heavy enough that the field kept
     * receiving stale text: keystrokes were overwritten, the cursor jumped and the
     * keyboard's composition was reset, so the field seemed frozen until it was
     * cleared or the screen was recreated. Compose text fields need synchronous
     * state; the debounced search now reads it through snapshotFlow.
     */
    var query by mutableStateOf(TextFieldValue(""))
        private set

    val results: StateFlow<SearchResults> = snapshotFlow { query.text.trim() }
        .distinctUntilChanged()
        .debounce(200)
        .flatMapLatest { container.library.search(it) }
        .stateIn(viewModelScope, WhileUiSubscribed, SearchResults())

    fun onQueryChange(value: TextFieldValue) {
        query = value
    }

    fun clear() {
        query = TextFieldValue("")
    }
}

@Composable
fun SearchScreen() {
    val vm = appViewModel { SearchViewModel(it) }
    val query = vm.query
    val results by vm.results.collectAsStateWithLifecycle()
    val actions = LocalSongActions.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    // Hiding the keyboard alone leaves the field focused, so the next tap may not
    // bring the keyboard back on some devices. Clear focus as well.
    fun dismissKeyboard() {
        keyboard?.hide()
        focusManager.clearFocus()
    }

    // Each new search starts at the top of the results.
    LaunchedEffect(results.query) {
        if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0)
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            t("Search"),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 20.dp, top = 16.dp, bottom = 12.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .focusRequester(focusRequester),
            placeholder = { Text(t("Songs, albums or artists")) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.text.isNotEmpty()) {
                    IconButton(onClick = {
                        vm.clear()
                        focusRequester.requestFocus()
                        keyboard?.show()
                    }) { Icon(Icons.Rounded.Close, contentDescription = t("Clear search")) }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { dismissKeyboard() }),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        )

        when {
            query.text.isBlank() -> EmptyState(
                Icons.Rounded.Search,
                t("Find anything"),
                t("Search your library by title, artist or album."),
            )
            results.query.isNotEmpty() && results.isEmpty -> EmptyState(
                Icons.Rounded.SearchOff,
                t("No results"),
                t("Nothing matches “{0}”.", query.text.trim()),
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (results.artists.isNotEmpty()) {
                    item(key = "h_artists") { SectionHeader(t("Artists")) }
                    items(results.artists.take(5), key = { "artist:${it.key}" }) { artist ->
                        GroupRow(artist, onClick = {
                            dismissKeyboard()
                            actions.openCollection(CollectionType.ARTIST, artist.key)
                        })
                    }
                }
                if (results.albums.isNotEmpty()) {
                    item(key = "h_albums") { SectionHeader(t("Albums")) }
                    item(key = "albums") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp)) {
                            items(results.albums, key = { it.key }) { album ->
                                AlbumCard(album, onClick = {
                                    dismissKeyboard()
                                    actions.openCollection(CollectionType.ALBUM, album.key)
                                }, width = 148.dp)
                            }
                        }
                    }
                }
                if (results.songs.isNotEmpty()) {
                    item(key = "h_songs") { SectionHeader(t("Songs")) }
                    itemsIndexed(results.songs, key = { _, s -> "song:${s.id}" }) { index, song ->
                        SongRow(song, onClick = {
                            dismissKeyboard()
                            actions.play(results.songs, index)
                        })
                    }
                }
            }
        }
    }
}
