package com.resono.player.ui.home

import com.resono.player.ui.components.ScrollingText
import com.resono.player.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.resono.player.AppContainer
import com.resono.player.audio.EqSettings
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.MusicGroup
import com.resono.player.domain.model.ScanState
import com.resono.player.domain.model.Song
import com.resono.player.playback.PlayerState
import com.resono.player.ui.components.AlbumCard
import com.resono.player.ui.components.ArtistCard
import com.resono.player.ui.components.ArtworkImage
import com.resono.player.ui.components.EmptyState
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.SectionHeader
import com.resono.player.ui.components.SongCard
import com.resono.player.ui.components.WhileUiSubscribed
import com.resono.player.ui.components.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class HomeData(
    val loaded: Boolean = false,
    val songCount: Int = 0,
    val recentlyPlayed: List<Song> = emptyList(),
    val recentlyAdded: List<Song> = emptyList(),
    val mostPlayed: List<Song> = emptyList(),
    val favorites: List<Song> = emptyList(),
    val albums: List<MusicGroup> = emptyList(),
    val artists: List<MusicGroup> = emptyList(),
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val library = container.library

    private val songLists = combine(
        library.collection(CollectionType.RECENTLY_PLAYED, "", limit = 20),
        library.collection(CollectionType.RECENTLY_ADDED, "", limit = 20),
        library.collection(CollectionType.MOST_PLAYED, "", limit = 20),
        library.collection(CollectionType.FAVORITES, ""),
    ) { played, added, most, favs -> listOf(played, added, most, favs.take(20)) }

    val data: StateFlow<HomeData> = combine(
        library.songCount,
        songLists,
        library.albums.map { it.shuffled().take(16) },
        library.artists.map { list -> list.sortedByDescending { it.songCount }.take(16) },
    ) { count, lists, albums, artists ->
        HomeData(true, count, lists[0], lists[1], lists[2], lists[3], albums, artists)
    }.stateIn(viewModelScope, WhileUiSubscribed, HomeData())

    val scanState: StateFlow<ScanState> = library.scanState
    val player: StateFlow<PlayerState> = container.player.state
    val eq: StateFlow<EqSettings> = container.effects.settings
    val allSongs: StateFlow<List<Song>> = library.songs.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun rescan() = viewModelScope.launch { library.scan() }
    fun togglePlayPause() = container.player.togglePlayPause()
    fun setEqEnabled(enabled: Boolean) = container.effects.setEnabled(enabled)
}

@Composable
fun HomeScreen() {
    val vm = appViewModel { HomeViewModel(it) }
    val data by vm.data.collectAsStateWithLifecycle()
    val scan by vm.scanState.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val eq by vm.eq.collectAsStateWithLifecycle()
    val allSongs by vm.allSongs.collectAsStateWithLifecycle()
    val actions = LocalSongActions.current

    if (data.loaded && data.songCount == 0) {
        Box(Modifier.statusBarsPadding()) {
            if (scan.isScanning) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                EmptyState(
                    icon = Icons.Rounded.LibraryMusic,
                    title = t("No music found"),
                    message = scan.error ?: t("Copy audio files to your device (for example the Music folder), then rescan."),
                    actionLabel = t("Rescan library"),
                    onAction = { vm.rescan() },
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item { Greeting(songCount = data.songCount, onShuffleAll = { actions.shuffle(allSongs) }) }
        item { com.resono.player.ui.help.RatingHomeCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        item {
            ContinueListening(
                player = player,
                onOpen = actions.openNowPlaying,
                onPlayPause = vm::togglePlayPause,
            )
        }
        item {
            EqualizerQuickCard(eq = eq, onOpen = actions.openEqualizer, onToggle = { vm.setEqEnabled(it) })
        }
        songCarousel(t("Recently played"), data.recentlyPlayed) { actions.openCollection(CollectionType.RECENTLY_PLAYED, "") }
        songCarousel(t("Recently added"), data.recentlyAdded) { actions.openCollection(CollectionType.RECENTLY_ADDED, "") }
        songCarousel(t("Most played"), data.mostPlayed) { actions.openCollection(CollectionType.MOST_PLAYED, "") }
        songCarousel(t("Favorites"), data.favorites) { actions.openCollection(CollectionType.FAVORITES, "") }
        if (data.albums.isNotEmpty()) {
            item { SectionHeader(t("Albums")) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp)) {
                    items(data.albums, key = { it.key }) { album ->
                        AlbumCard(album, onClick = { actions.openCollection(CollectionType.ALBUM, album.key) }, width = 148.dp)
                    }
                }
            }
        }
        if (data.artists.isNotEmpty()) {
            item { SectionHeader(t("Artists")) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp)) {
                    items(data.artists, key = { it.key }) { artist ->
                        ArtistCard(artist, onClick = { actions.openCollection(CollectionType.ARTIST, artist.key) })
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.songCarousel(
    title: String,
    songs: List<Song>,
    onSeeAll: () -> Unit,
) {
    if (songs.isEmpty()) return
    item(key = "header_$title") { SectionHeader(title, onSeeAll = onSeeAll) }
    item(key = "row_$title") {
        val actions = LocalSongActions.current
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp)) {
            items(songs.size, key = { songs[it].id }) { index ->
                SongCard(songs[index], onClick = { actions.play(songs, index) })
            }
        }
    }
}

@Composable
private fun Greeting(songCount: Int, onShuffleAll: () -> Unit) {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 5..11 -> t("Good morning")
        in 12..16 -> t("Good afternoon")
        in 17..21 -> t("Good evening")
        else -> t("Late-night listening")
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.14f), scheme.background)))
            .statusBarsPadding()
            .padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(greeting, style = MaterialTheme.typography.headlineMedium)
                Text(
                    t("{0} tracks in your library", songCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            FilledIconButton(
                onClick = onShuffleAll,
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = scheme.primary),
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = t("Shuffle all songs"), tint = scheme.onPrimary)
            }
        }
    }
}

@Composable
private fun ContinueListening(player: PlayerState, onOpen: () -> Unit, onPlayPause: () -> Unit) {
    val current = player.current ?: return
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onOpen),
        color = scheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(current.songId, Modifier.size(64.dp), RoundedCornerShape(14.dp), 28.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t("CONTINUE LISTENING"), style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                Spacer(Modifier.height(2.dp))
                ScrollingText(current.title, style = MaterialTheme.typography.titleMedium)
                Text(current.artist, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(48.dp), shape = CircleShape) {
                Icon(
                    if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (player.isPlaying) t("Pause") else t("Play"),
                )
            }
        }
    }
}

@Composable
private fun EqualizerQuickCard(eq: EqSettings, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onOpen),
        color = scheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(scheme.primary.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = scheme.primary) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(t("Equalizer"), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (eq.enabled) t("Preset: {0}", t(eq.presetName)) else t("Off"),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = eq.enabled, onCheckedChange = onToggle)
        }
    }
}
