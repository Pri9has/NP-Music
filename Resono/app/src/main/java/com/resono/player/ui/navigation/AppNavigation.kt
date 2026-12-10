package com.resono.player.ui.navigation

import com.resono.player.i18n.t
import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.resono.player.appContainer
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.Song
import com.resono.player.ui.components.AddToPlaylistDialog
import com.resono.player.ui.components.LocalCurrentSongId
import com.resono.player.ui.components.LocalArtworkVersions
import com.resono.player.ui.components.LocalPlaylistCoverVersions
import com.resono.player.ui.components.LocalFavoriteIds
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.MiniPlayer
import com.resono.player.ui.components.SongActions
import com.resono.player.ui.equalizer.EqualizerScreen
import com.resono.player.ui.home.HomeScreen
import com.resono.player.ui.library.CollectionScreen
import com.resono.player.ui.artwork.ArtworkEditorScreen
import com.resono.player.ui.artwork.PlaylistCoverEditorScreen
import com.resono.player.ui.artwork.PlaylistCoverSourceKind
import com.resono.player.ui.playlists.AddSongsScreen
import com.resono.player.ui.library.LibraryScreen
import com.resono.player.ui.lyrics.LyricsEditorScreen
import com.resono.player.ui.lyrics.LyricsStudioScreen
import com.resono.player.ui.player.NowPlayingScreen
import com.resono.player.ui.player.QueueScreen
import com.resono.player.ui.playlists.PlaylistDetailScreen
import com.resono.player.ui.playlists.PlaylistsScreen
import com.resono.player.ui.search.SearchScreen
import com.resono.player.ui.settings.SettingsScreen
import com.resono.player.util.pluralSongs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SEARCH = "search"
    const val PLAYLISTS = "playlists"
    const val SETTINGS = "settings"
    const val NOW_PLAYING = "now_playing"
    const val QUEUE = "queue"
    const val EQUALIZER = "equalizer"
    const val COLLECTION = "collection/{type}/{key}"
    const val PLAYLIST = "playlist/{id}"
    const val LYRICS_STUDIO = "lyrics_studio"
    const val LYRICS_EDITOR = "lyrics_editor/{songId}"
    const val ARTWORK_EDITOR = "artwork_editor/{songId}?pick={pick}"
    const val PLAYLIST_COVER = "playlist_cover/{id}?source={source}&songId={songId}"
    const val PLAYLIST_ADD = "playlist_add/{id}"

    fun collection(type: CollectionType, key: String) = "collection/${type.name}/${Uri.encode(key.ifEmpty { "_" })}"
    fun playlist(id: Long) = "playlist/$id"
    fun lyricsEditor(songId: Long) = "lyrics_editor/$songId"
    fun artworkEditor(songId: Long, pick: Boolean = false) = "artwork_editor/$songId?pick=$pick"
    fun playlistCover(id: Long, source: String, songId: Long = -1L) = "playlist_cover/$id?source=$source&songId=$songId"
    fun playlistAdd(id: Long) = "playlist_add/$id"

    val fullScreen = setOf(NOW_PLAYING, QUEUE, EQUALIZER, LYRICS_STUDIO, LYRICS_EDITOR, ARTWORK_EDITOR, PLAYLIST_COVER, PLAYLIST_ADD)
}

private data class TopLevel(val route: String, val label: String, val icon: ImageVector)

private val topLevel = listOf(
    TopLevel(Routes.HOME, "Home", Icons.Rounded.Home),
    TopLevel(Routes.LIBRARY, "Library", Icons.Rounded.LibraryMusic),
    TopLevel(Routes.SEARCH, "Search", Icons.Rounded.Search),
    TopLevel(Routes.PLAYLISTS, "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    TopLevel(Routes.SETTINGS, "Settings", Icons.Rounded.Settings),
)

@Composable
fun AppScaffold(openRequests: Flow<String>) {
    val container = LocalContext.current.appContainer
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val playerState by container.player.state.collectAsStateWithLifecycle()
    val position by container.player.positionMs.collectAsStateWithLifecycle()
    val favoriteIds by container.library.favoriteIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val artworkVersions by container.customArtwork.versions.collectAsStateWithLifecycle()
    val playlistCoverVersions by container.playlistCovers.versions.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var playlistTarget by remember { mutableStateOf<List<Song>?>(null) }

    LaunchedEffect(Unit) {
        container.events.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(Unit) {
        openRequests.collect { route ->
            when (route) {
                Routes.NOW_PLAYING ->
                    if (navController.currentDestination?.route != Routes.NOW_PLAYING) navController.navigate(Routes.NOW_PLAYING)
                Routes.LIBRARY -> {
                    navController.popBackStack(Routes.NOW_PLAYING, inclusive = true)
                    navController.navigate(Routes.LIBRARY) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }
    }

    val actions = remember(navController) {
        SongActions(
            play = { songs, index -> container.player.playSongs(songs, index) },
            shuffle = { songs -> container.player.playSongs(songs, shuffle = true) },
            playNext = { songs ->
                container.player.playNext(songs)
                container.events.show(if (songs.size == 1) t("“{0}” plays next", songs.first().title) else t("{0} play next", pluralSongs(songs.size)))
            },
            addToQueue = { songs ->
                container.player.addToQueue(songs)
                container.events.show(t("Added {0} to queue", if (songs.size == 1) "“${songs.first().title}”" else pluralSongs(songs.size)))
            },
            addToPlaylist = { songs -> playlistTarget = songs },
            toggleFavorite = { song ->
                container.appScope.launch {
                    val added = container.library.toggleFavorite(song.id)
                    container.events.show(if (added) t("Added to favorites") else t("Removed from favorites"))
                }
            },
            openCollection = { type, key -> navController.navigate(Routes.collection(type, key)) },
            openPlaylist = { id -> navController.navigate(Routes.playlist(id)) },
            openNowPlaying = { navController.navigate(Routes.NOW_PLAYING) },
            openEqualizer = { navController.navigate(Routes.EQUALIZER) },
            editArtwork = { songId, pick -> navController.navigate(Routes.artworkEditor(songId, pick)) },
            addSongsToPlaylist = { id -> navController.navigate(Routes.playlistAdd(id)) },
            editPlaylistCover = { id, source, songId -> navController.navigate(Routes.playlistCover(id, source, songId)) },
        )
    }

    CompositionLocalProvider(
        LocalSongActions provides actions,
        LocalCurrentSongId provides playerState.current?.songId,
        LocalFavoriteIds provides favoriteIds,
        LocalArtworkVersions provides artworkVersions,
        LocalPlaylistCoverVersions provides playlistCoverVersions,
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (route !in Routes.fullScreen) {
                    Column {
                        if (playerState.current != null) {
                            MiniPlayer(
                                state = playerState,
                                positionMs = position,
                                onOpen = { navController.navigate(Routes.NOW_PLAYING) },
                                onPlayPause = container.player::togglePlayPause,
                                onNext = container.player::next,
                                onPrevious = container.player::previous,
                            )
                        }
                        BottomBar(navController)
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    // Lets screens use imePadding() without double-counting the bottom bar.
                    .consumeWindowInsets(padding),
            ) {
                composable(Routes.HOME) { HomeScreen() }
                composable(Routes.LIBRARY) { LibraryScreen() }
                composable(Routes.SEARCH) { SearchScreen() }
                composable(Routes.PLAYLISTS) { PlaylistsScreen() }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) },
                        onOpenLyrics = { navController.navigate(Routes.LYRICS_STUDIO) },
                    )
                }
                composable(
                    Routes.COLLECTION,
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("key") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val type = CollectionType.valueOf(entry.arguments?.getString("type") ?: CollectionType.FAVORITES.name)
                    val key = entry.arguments?.getString("key").orEmpty().let { if (it == "_") "" else it }
                    CollectionScreen(type = type, key = key, onBack = { navController.popBackStack() })
                }
                composable(
                    Routes.PLAYLIST,
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) { entry ->
                    PlaylistDetailScreen(
                        playlistId = entry.arguments?.getLong("id") ?: -1L,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    Routes.NOW_PLAYING,
                    enterTransition = { slideInVertically(tween(320)) { it } + fadeIn(tween(200)) },
                    exitTransition = { fadeOut(tween(200)) },
                    popEnterTransition = { fadeIn(tween(200)) },
                    popExitTransition = { slideOutVertically(tween(300)) { it } + fadeOut(tween(250)) },
                ) {
                    NowPlayingScreen(
                        onClose = { navController.popBackStack() },
                        onOpenQueue = { navController.navigate(Routes.QUEUE) },
                        onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) },
                        onOpenLyricsStudio = { navController.navigate(Routes.LYRICS_STUDIO) },
                        onOpenLyricsEditor = { songId -> navController.navigate(Routes.lyricsEditor(songId)) },
                        onOpenArtworkEditor = { songId, pick -> navController.navigate(Routes.artworkEditor(songId, pick)) },
                        onOpenLibrary = {
                            // Leave the player (playback continues) and show the Library tab.
                            navController.popBackStack(Routes.NOW_PLAYING, inclusive = true)
                            navController.navigate(Routes.LIBRARY) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
                composable(
                    Routes.QUEUE,
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(280)) },
                ) {
                    QueueScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    Routes.EQUALIZER,
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) },
                ) {
                    EqualizerScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    Routes.LYRICS_STUDIO,
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) },
                ) {
                    LyricsStudioScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    Routes.LYRICS_EDITOR,
                    arguments = listOf(navArgument("songId") { type = NavType.LongType }),
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) },
                ) { entry ->
                    LyricsEditorScreen(
                        songId = entry.arguments?.getLong("songId") ?: -1L,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    Routes.ARTWORK_EDITOR,
                    arguments = listOf(
                        navArgument("songId") { type = NavType.LongType },
                        navArgument("pick") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) },
                ) { entry ->
                    ArtworkEditorScreen(
                        songId = entry.arguments?.getLong("songId") ?: -1L,
                        pickOnOpen = entry.arguments?.getBoolean("pick") ?: false,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    Routes.PLAYLIST_COVER,
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType },
                        navArgument("source") {
                            type = NavType.StringType
                            defaultValue = PlaylistCoverSourceKind.CURRENT
                        },
                        navArgument("songId") {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                    ),
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) },
                ) { entry ->
                    PlaylistCoverEditorScreen(
                        playlistId = entry.arguments?.getLong("id") ?: -1L,
                        sourceKind = entry.arguments?.getString("source") ?: PlaylistCoverSourceKind.CURRENT,
                        songId = entry.arguments?.getLong("songId") ?: -1L,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    Routes.PLAYLIST_ADD,
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(300)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(280)) },
                ) { entry ->
                    AddSongsScreen(
                        playlistId = entry.arguments?.getLong("id") ?: -1L,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }

    playlistTarget?.let { songs ->
        AddToPlaylistDialog(songs = songs, onDismiss = { playlistTarget = null })
    }
}

@Composable
private fun BottomBar(navController: NavHostController) {
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
        topLevel.forEach { item ->
            val selected = destination?.hierarchy?.any { it.route == item.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(item.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(t(item.label)) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}
