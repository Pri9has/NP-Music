package com.resono.player.ui.player

import com.resono.player.ui.components.ScrollingText
import com.resono.player.i18n.t
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.resono.player.appContainer
import com.resono.player.audio.AudioPathInfo
import com.resono.player.audio.OutputDevice
import com.resono.player.audio.OutputDevices
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.CollectionType
import com.resono.player.domain.model.CoverLyricsGeometry
import com.resono.player.domain.model.NowPlayingLayout
import com.resono.player.domain.model.LyricsDisplayStyle
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.DisplayKind
import com.resono.player.domain.model.FrameStyle
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.ui.components.ConfirmDialog
import com.resono.player.ui.components.LocalArtworkVersions
import com.resono.player.ui.components.LocalFavoriteIds
import com.resono.player.ui.components.LocalSongActions
import com.resono.player.ui.components.rememberArtworkColor
import com.resono.player.ui.lyrics.LyricsPage
import com.resono.player.util.formatDuration
import com.resono.player.util.formatSampleRate
import com.resono.player.util.mimeToCodec
import kotlinx.coroutines.launch
import java.util.Locale

private enum class PlayerSheet { SLEEP, SPEED, INFO, OUTPUT }

@Composable
fun NowPlayingScreen(
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyricsStudio: () -> Unit = {},
    onOpenLyricsEditor: (Long) -> Unit = {},
    onOpenArtworkEditor: (Long, Boolean) -> Unit = { _, _ -> },
    onOpenLibrary: () -> Unit = {},
) {
    val context = LocalContext.current
    val container = context.appContainer
    val player = container.player
    val state by player.state.collectAsStateWithLifecycle()
    val position by player.positionMs.collectAsStateWithLifecycle()
    val audioInfo by container.audioInfo.info.collectAsStateWithLifecycle()
    val sleepTimer by container.sleepTimer.state.collectAsStateWithLifecycle()
    val actions = LocalSongActions.current
    val current = state.current
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    var menu by remember { mutableStateOf(false) }
    val outputDevice = rememberOutputDevice(context)
    val volume = rememberVolumeController(context)
    val scope = rememberCoroutineScope()
    val savedSettings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val settings = savedSettings ?: AppSettings()
    val lyricsSettings by container.settings.lyrics.collectAsStateWithLifecycle(initialValue = null)
    val savedBackgrounds by container.settings.backgrounds.collectAsStateWithLifecycle(initialValue = null)
    // Unsaved edits from the background panel, shown at once while it is open.
    val backgroundPreview = remember { mutableStateMapOf<DisplayKind, NowPlayingBackground>() }
    var backgroundSheet by remember { mutableStateOf(false) }
    var coverMenu by remember { mutableStateOf(false) }
    var confirmRestoreCover by remember { mutableStateOf(false) }
    // The selected mode shows at once; it is saved in the background and restored next time.
    var pickedMode by remember { mutableStateOf<NowPlayingMode?>(null) }
    val mode: NowPlayingMode? = pickedMode ?: savedSettings?.nowPlayingMode
    // Page 0: the player; page 1: the Display Mode panel (reached with a horizontal swipe).
    val pager = rememberPagerState(pageCount = { 2 })
    val displayVisible by remember { derivedStateOf { pager.currentPage == 0 || pager.currentPageOffsetFraction != 0f } }
    BackHandler(enabled = pager.currentPage == 1) { scope.launch { pager.animateScrollToPage(0) } }
    // Real-time analysis runs only for a dynamic cover on screen, or for Neon Pulse lyrics.
    val needsLoudness = (mode?.showsLyrics == true && lyricsSettings?.style == LyricsDisplayStyle.NEON) ||
        mode?.round == true || (mode?.framed == true && settings.frameStyle == FrameStyle.NEON)
    val spectrum = if (mode?.dynamic == true || needsLoudness) rememberSpectrumFrame(state.isPlaying, state.speed, active = displayVisible) else null
    val loudness = spectrum?.let { frame -> remember(frame) { derivedStateOf { frame.value.amplitude * (0.4f + 0.6f * frame.value.activity) } } }
    val glowColor = settings.glowColor.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary

    // Smart auto-hide: in the lyrics modes, song info and controls float over the lyrics and
    // fade out together after 2 s without touches. With the setting off (or TalkBack on) they
    // stay below the cover/lyrics as before.
    val touchExploration = rememberTouchExplorationEnabled(context)
    val overlayInterface = mode?.autoHides == true && settings.autoHideControls && !touchExploration
    // Kept visible while a sheet or menu (ours or the lyrics menu) is open.
    var lyricsBusy by remember { mutableStateOf(false) }
    val controls = rememberAutoHideState(
        enabled = overlayInterface && sheet == null && !menu && !lyricsBusy && !backgroundSheet && !coverMenu && !confirmRestoreCover,
    )
    // Heights of the header and of the song info + controls block, so cover and lyrics keep clear of them.
    val density = LocalDensity.current
    var interfaceHeight by remember { mutableStateOf(320.dp) }
    var headerHeight by remember { mutableStateOf(56.dp) }
    // 0 while the interface shows, 1 while hidden; drives the move to the centred composition.
    // Read only inside DisplayArea, so just that part recomposes while it animates.
    val hiddenProgress = animateFloatAsState(
        if (controls.visible) 0f else 1f,
        tween(if (controls.visible) 380 else 700, easing = FastOutSlowInEasing),
        label = "hiddenProgress",
    )

    val scheme = MaterialTheme.colorScheme
    val artColor = rememberArtworkColor(current?.songId, scheme.primary)
    val tint by animateColorAsState(artColor, tween(600), label = "artTint")

    // Background for the current mode: Original (cover colours) unless the user chose one.
    // Drawn only once settings are read, so a custom background never flashes in from Original.
    val backgroundReady = savedBackgrounds != null && mode != null
    // One background per display kind: with or without lyrics look the same.
    val background = mode?.let { m -> backgroundPreview[m.kind] ?: DisplayKind.background(m.kind, savedBackgrounds) } ?: NowPlayingBackground.DEFAULT
    val contrast = rememberBackgroundContrast(background, scheme.primary)
    val paint = rememberBackgroundPaint(background, contrast)
    // Text, icons and controls follow the background for contrast; Original keeps the theme.
    val playerScheme = contrast?.let { c -> remember(scheme, c) { scheme.forBackground(c) } } ?: scheme
    val themeIsLight = scheme.background.luminance() > 0.5f
    SystemBarsForBackground(lightBackground = contrast?.darkContent ?: themeIsLight, themeIsLight = themeIsLight)
    var screenHeight by remember { mutableFloatStateOf(0f) }
    // Drop previews once the saved value has caught up (after the panel closes).
    LaunchedEffect(savedBackgrounds, backgroundSheet) {
        if (backgroundSheet) return@LaunchedEffect
        backgroundPreview.keys.toList().forEach { k ->
            if (savedBackgrounds != null && DisplayKind.background(k, savedBackgrounds) == backgroundPreview[k]) backgroundPreview.remove(k)
        }
    }

    if (current == null) {
        // Queue was cleared while this screen was open.
        Box(Modifier.fillMaxSize().background(scheme.background), contentAlignment = Alignment.Center) {
            Text(t("Nothing is playing"), color = scheme.onSurfaceVariant)
        }
        return
    }
    val isFavorite = current.songId in LocalFavoriteIds.current
    LaunchedEffect(current.songId) {
        // Keeps a custom cover attached if MediaStore re-indexed the file under a new id.
        container.library.songsByIds(listOf(current.songId)).firstOrNull()?.let { container.customArtwork.relinkIfMissing(it) }
    }

    // Header: collapse arrow, "playing from" and the menu.
    val topBar: @Composable () -> Unit = {
        // Colours of the theme in effect here (they follow a custom background).
        val scheme = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = t("Close player"), modifier = Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t("PLAYING FROM"), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                ScrollingText(current.album.ifEmpty { t("Your library") }, style = MaterialTheme.typography.titleSmall)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = t("More options")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(t("Add to playlist")) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                        onClick = {
                            menu = false
                            scope.launch {
                                val song = container.library.songsByIds(listOf(current.songId)).firstOrNull()
                                if (song != null) actions.addToPlaylist(listOf(song))
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Go to album")) },
                        leadingIcon = { Icon(Icons.Rounded.Album, null) },
                        onClick = {
                            menu = false
                            onClose()
                            actions.openCollection(CollectionType.ALBUM, current.albumId.toString())
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Go to artist")) },
                        leadingIcon = { Icon(Icons.Rounded.Person, null) },
                        onClick = {
                            menu = false
                            onClose()
                            actions.openCollection(CollectionType.ARTIST, current.artist)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Edit cover")) },
                        leadingIcon = { Icon(Icons.Rounded.Crop, null) },
                        onClick = {
                            menu = false
                            onOpenArtworkEditor(current.songId, false)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Find cover online")) },
                        leadingIcon = { Icon(Icons.Rounded.ImageSearch, null) },
                        onClick = {
                            menu = false
                            scope.launch {
                                container.library.songsByIds(listOf(current.songId)).firstOrNull()?.let(container.songTools::findCover)
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Edit tags")) },
                        leadingIcon = { Icon(Icons.Rounded.EditNote, null) },
                        onClick = {
                            menu = false
                            scope.launch {
                                container.library.songsByIds(listOf(current.songId)).firstOrNull()?.let(container.songTools::editTags)
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Audio information")) },
                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                        onClick = { menu = false; sheet = PlayerSheet.INFO },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Delete from phone")) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteForever, null) },
                        onClick = {
                            menu = false
                            scope.launch {
                                container.library.songsByIds(listOf(current.songId)).firstOrNull()?.let(container.songTools::delete)
                            }
                        },
                    )
                }
            }
        }
    }

    // Song info and playback controls: one block, so auto-hide treats it as a whole.
    val playerInterface: @Composable ColumnScope.() -> Unit = {
        val scheme = MaterialTheme.colorScheme
        // Title, artist, favourite
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ScrollingText(current.title, style = MaterialTheme.typography.headlineSmall)
                ScrollingText(current.artist, style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant)
            }
            IconButton(onClick = {
                container.appScope.launch { container.library.toggleFavorite(current.songId) }
            }) {
                Icon(
                    if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isFavorite) t("Remove from favorites") else t("Add to favorites"),
                    tint = if (isFavorite) scheme.primary else scheme.onSurface,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        FormatBadge(audioInfo, onClick = { sheet = PlayerSheet.INFO })

        // Seek bar
        SeekBar(
            positionMs = position,
            durationMs = state.durationMs,
            onSeek = player::seekTo,
        )

        // Transport controls
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = player::toggleShuffle) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = if (state.shuffle) t("Shuffle on") else t("Shuffle off"),
                    tint = if (state.shuffle) scheme.primary else scheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = t("Previous"), modifier = Modifier.size(38.dp))
            }
            Surface(
                onClick = player::togglePlayPause,
                shape = CircleShape,
                color = scheme.primary,
                shadowElevation = 8.dp,
                modifier = Modifier.size(76.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) t("Pause") else t("Play"),
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(42.dp),
                    )
                }
            }
            IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = t("Next"), modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = player::cycleRepeat) {
                Icon(
                    if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = when (state.repeatMode) {
                        Player.REPEAT_MODE_ONE -> t("Repeat one")
                        Player.REPEAT_MODE_ALL -> t("Repeat all")
                        else -> t("Repeat off")
                    },
                    tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) scheme.primary else scheme.onSurfaceVariant,
                )
            }
        }

        // Shortcuts
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 12.dp),
        ) {
            // Six equal columns: Device · Sleep · Speed · EQ · Library · Queue.
            val cell = Modifier.weight(1f)
            Shortcut(outputIcon(outputDevice), outputDevice?.name ?: t("Output"), active = false, modifier = cell) { sheet = PlayerSheet.OUTPUT }
            Shortcut(
                Icons.Rounded.Bedtime,
                if (sleepTimer != null) t("Timer on") else t("Sleep"),
                active = sleepTimer != null,
                modifier = cell,
            ) { sheet = PlayerSheet.SLEEP }
            Shortcut(
                Icons.Rounded.Speed,
                if (state.speed != 1f) "${String.format(Locale.US, "%.2f", state.speed).trimEnd('0').trimEnd('.')}×" else t("Speed"),
                active = state.speed != 1f || state.pitch != 1f,
                modifier = cell,
            ) { sheet = PlayerSheet.SPEED }
            Shortcut(Icons.Rounded.Equalizer, "EQ", active = audioInfo.dspActive, modifier = cell, onClick = onOpenEqualizer)
            Shortcut(Icons.Rounded.LibraryMusic, t("Library"), active = false, modifier = cell, onClick = onOpenLibrary)
            Shortcut(Icons.AutoMirrored.Rounded.QueueMusic, t("Queue"), active = false, modifier = cell, onClick = onOpenQueue)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .onSizeChanged { screenHeight = it.height.toFloat() }
            .reportTouches(controls),
    ) {
        if (backgroundReady) {
            NowPlayingBackgroundLayer(paint, tint, scheme.background, Modifier.matchParentSize())
        }
        MaterialTheme(colorScheme = playerScheme) {
        // Plain Cover + Lyrics: the artwork's colours spread softly behind the top of the screen (Original background only).
        AnimatedVisibility(
            visible = (mode == NowPlayingMode.COVER_LYRICS || mode == NowPlayingMode.ROUND_LYRICS) && background.isOriginal && backgroundReady,
            enter = fadeIn(tween(600)),
            exit = fadeOut(tween(400)),
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.62f),
        ) {
            ArtworkBackdrop(current.songId, Modifier.fillMaxSize())
        }

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!overlayInterface) {
                Box(Modifier.onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) { topBar() }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // Swipe horizontally for the Display Mode panel; swipe back (or pick a mode) to return.
                // Vertical lyrics scrolling and the controls below are separate gestures.
                HorizontalPager(
                    state = pager,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    beyondViewportPageCount = 1,
                    key = { it },
                ) { page ->
                    if (mode == null) return@HorizontalPager
                    val inset = if (overlayInterface) interfaceHeight else 0.dp
                    val headerSpace = if (overlayInterface) headerHeight else 0.dp
                    if (page == 0) {
                        DisplayArea(
                            mode = mode,
                            songId = current.songId,
                            trackIndex = state.currentIndex,
                            isPlaying = state.isPlaying,
                            settings = settings,
                            glowColor = glowColor,
                            spectrum = spectrum,
                            loudness = loudness,
                            tint = tint,
                            headerSpace = headerSpace,
                            bottomInset = inset,
                            // Centring applies to the two cover + lyrics modes; Lyrics Only keeps its layout.
                            hiddenProgress = { if (overlayInterface && mode.showsCover && mode.showsLyrics) hiddenProgress.value else 0f },
                            chromeVisible = controls.visible,
                            onLyricsBusy = { lyricsBusy = it },
                            onOpenLyricsStudio = onOpenLyricsStudio,
                            onOpenLyricsEditor = onOpenLyricsEditor,
                            coverMenuOpen = coverMenu,
                            onCoverMenu = { coverMenu = it },
                            hasCustomCover = (LocalArtworkVersions.current[current.songId] ?: 0L) > 0L,
                            onEditCover = { pick -> onOpenArtworkEditor(current.songId, pick) },
                            onRestoreCover = { confirmRestoreCover = true },
                            volume = if (settings.volumeGesture) volume else null,
                            title = current.title,
                            ambient = background.isOriginal,
                            songProgress = {
                                val duration = state.durationMs
                                if (duration > 0) player.livePositionMs().toFloat() / duration else 0f
                            },
                            onSeekBy = { delta ->
                                val duration = state.durationMs
                                val target = (player.livePositionMs() + delta).coerceAtLeast(0L)
                                player.seekTo(if (duration > 0) target.coerceAtMost(duration - 500L).coerceAtLeast(0L) else target)
                            },
                        )
                    } else {
                        ModePanel(
                            selected = mode,
                            topInset = headerSpace,
                            bottomInset = inset,
                            onSelect = { picked ->
                                pickedMode = picked
                                container.appScope.launch { container.settings.setNowPlayingMode(picked) }
                            },
                            onDone = { scope.launch { pager.animateScrollToPage(0) } },
                            background = background,
                            tint = tint,
                            frameStyle = settings.frameStyle,
                            roundStyle = settings.roundStyle,
                            designColors = rememberDesignColors(current.songId, tint, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.primary),
                            onFrameStyle = { style -> container.appScope.launch { container.settings.setFrameStyle(style) } },
                            onRoundStyle = { style -> container.appScope.launch { container.settings.setRoundStyle(style) } },
                            onOpenBackground = {
                                backgroundSheet = true
                                // Back to the player, so the change shows live above the panel.
                                scope.launch { pager.animateScrollToPage(0) }
                            },
                        )
                    }
                }
                if (!overlayInterface) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { interfaceHeight = with(density) { it.height.toDp() } },
                        content = playerInterface,
                    )
                }
            }
        }

        if (overlayInterface) {
            // The header floats at the top and fades out (sliding up) with the rest.
            AutoHideInterface(
                state = controls,
                slideFrom = -1f,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp),
            ) {
                Box(Modifier.onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) { topBar() }
            }
            // Song info and controls float over the lyrics; a soft scrim (the background itself) keeps them readable.
            AutoHideInterface(
                state = controls,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                scrim = { drawInterfaceScrim(paint, scheme.background, screenHeight) },
                contentModifier = Modifier
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 36.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .onSizeChanged { interfaceHeight = with(density) { it.height.toDp() } },
                    content = playerInterface,
                )
            }
        }
        }
    }

    if (backgroundSheet && mode != null) {
        BackgroundSheet(
            initialMode = mode,
            songId = current.songId,
            tint = tint,
            onDismiss = { backgroundSheet = false },
            onPreview = { k, b -> backgroundPreview[k] = b },
        )
    }
    if (confirmRestoreCover) {
        ConfirmDialog(
            title = t("Restore original cover?"),
            message = t("Your custom cover for this song is removed and the song's own artwork is shown again."),
            confirmLabel = t("Restore"),
            onDismiss = { confirmRestoreCover = false },
            onConfirm = {
                confirmRestoreCover = false
                container.appScope.launch {
                    container.customArtwork.restoreOriginal(current.songId)
                    container.events.show(t("Original cover restored"))
                }
            },
        )
    }

    when (sheet) {
        PlayerSheet.SLEEP -> SleepTimerSheet(onDismiss = { sheet = null })
        PlayerSheet.SPEED -> SpeedPitchSheet(speed = state.speed, pitch = state.pitch, onDismiss = { sheet = null })
        PlayerSheet.INFO -> AudioInfoSheet(songId = current.songId, info = audioInfo, device = outputDevice, onDismiss = { sheet = null })
        PlayerSheet.OUTPUT -> OutputSheet(
            device = outputDevice,
            onOpenSwitcher = { openOutputSwitcher(context) },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
}

@Composable
private fun FormatBadge(info: AudioPathInfo, onClick: () -> Unit) {
    val parts = buildList {
        mimeToCodec(info.sourceMime)?.let { add(it) }
        if (info.sourceSampleRate > 0) add(formatSampleRate(info.sourceSampleRate))
        info.sourceBitDepth?.let { add("$it-bit") }
        info.sourceBitrate?.let { add(t("{0} kbps", it / 1000)) }
    }
    if (parts.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        ) {
            Text(
                parts.joinToString("  ·  "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        if (info.dspActive) {
            Spacer(Modifier.size(8.dp))
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)) {
                Text(
                    "DSP",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragValue else (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Slider(
            value = fraction,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                onSeek((dragValue * duration).toLong())
                dragging = false
            },
            enabled = durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                formatDuration(if (dragging) (dragValue * duration).toLong() else positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                formatDuration(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Shortcut(icon: ImageVector, label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(onClick = onClick, color = Color.Transparent, shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = color)
            Spacer(Modifier.height(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun outputIcon(device: OutputDevice?): ImageVector = when {
    device == null -> Icons.Rounded.Speaker
    device.kind.startsWith("Bluetooth") -> Icons.Rounded.Bluetooth
    device.kind.startsWith("USB") -> Icons.Rounded.Usb
    device.kind.startsWith("Wired") -> Icons.Rounded.Headphones
    else -> Icons.Rounded.Speaker
}

/** Tracks the current output route and updates when devices connect/disconnect. */
@Composable
private fun rememberOutputDevice(context: Context): OutputDevice? {
    var device by remember { mutableStateOf(OutputDevices.current(context)) }
    DisposableEffect(context) {
        val am = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                device = OutputDevices.current(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                device = OutputDevices.current(context)
            }
        }
        am?.registerAudioDeviceCallback(callback, null)
        onDispose { am?.unregisterAudioDeviceCallback(callback) }
    }
    return device
}

/** Opens Android's system output picker (Android 14+), otherwise Bluetooth settings. */
private fun openOutputSwitcher(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        if (MediaRouter2.getInstance(context).showSystemOutputSwitcher()) return
    }
    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * The cover and/or lyrics for the current display mode. Switching modes resizes the
 * cover and fades lyrics in or out smoothly.
 *
 * [headerSpace] and [bottomInset] are the parts covered by the floating header and
 * player interface while they show. As [hiddenProgress] goes from 0 to 1 (interface
 * hiding), the cover and lyrics glide into a composition centred in the whole screen,
 * and back again when it returns.
 */
@Composable
private fun DisplayArea(
    mode: NowPlayingMode,
    songId: Long,
    trackIndex: Int,
    isPlaying: Boolean,
    settings: AppSettings,
    glowColor: Color,
    spectrum: State<SpectrumFrame>?,
    loudness: State<Float>?,
    tint: Color,
    headerSpace: Dp,
    bottomInset: Dp,
    hiddenProgress: () -> Float,
    chromeVisible: Boolean,
    onLyricsBusy: (Boolean) -> Unit,
    onOpenLyricsStudio: () -> Unit,
    onOpenLyricsEditor: (Long) -> Unit,
    coverMenuOpen: Boolean,
    onCoverMenu: (Boolean) -> Unit,
    hasCustomCover: Boolean,
    onEditCover: (pick: Boolean) -> Unit,
    onRestoreCover: () -> Unit,
    volume: VolumeController?,
    title: String,
    ambient: Boolean,
    songProgress: () -> Float,
    onSeekBy: (Long) -> Unit,
) {
    var seekFeedback by remember { mutableStateOf<SeekFeedback?>(null) }
    // Double tap: left half skips back, right half forward; repeated taps on one side add up.
    val doubleTap: (Boolean) -> Unit = { forward ->
        val step = settings.seekSeconds
        val now = System.currentTimeMillis()
        val previous = seekFeedback
        val total = if (previous != null && previous.forward == forward && now - previous.at < 1_200) previous.seconds + step else step
        seekFeedback = SeekFeedback(forward, total, now)
        onSeekBy((if (forward) step else -step) * 1_000L)
    }
    // Gestures live on the cover, never on the lyrics (which keep their own taps and scrolling).
    val gesturesOnArea = mode.showsCover && !mode.showsLyrics
    val gesturesOnCover = mode.showsCover && mode.showsLyrics
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullHeight = maxHeight
        val area = (fullHeight - headerSpace).coerceAtLeast(0.dp)
        val bigSide = minOf(maxWidth, area, 420.dp)
        val smallSide = minOf(maxWidth, area * 0.42f, 300.dp)
        val motion = tween<Dp>(420, easing = FastOutSlowInEasing)
        // Positions while the interface shows (animated when the mode changes).
        val visibleSide by animateDpAsState(
            when {
                !mode.showsCover -> 0.dp
                mode.showsLyrics -> smallSide
                else -> bigSide
            },
            motion,
            label = "coverSide",
        )
        val visibleTop by animateDpAsState(
            headerSpace + if (mode.showsLyrics) (if (mode == NowPlayingMode.COVER_LYRICS || mode == NowPlayingMode.ROUND_LYRICS) 12.dp else 0.dp) else (area - bigSide) / 2,
            motion,
            label = "coverTop",
        )
        val shown = CoverLyricsGeometry(visibleTop.value, visibleSide.value, NowPlayingLayout.VISIBLE_GAP, bottomInset.value)
        val progress = hiddenProgress()
        val geometry = if (progress > 0f) {
            shown.lerp(NowPlayingLayout.centered(maxWidth.value, fullHeight.value), progress)
        } else {
            shown
        }
        val side = geometry.coverSide.dp
        val lyricsAlpha by animateFloatAsState(if (mode.showsLyrics) 1f else 0f, tween(360), label = "lyricsAlpha")
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val coverTopPx = with(density) { geometry.coverTop.dp.toPx() }
        val sidePx = with(density) { side.toPx() }
        // How far a design's glow may reach before the player area ends (where it would be cut off).
        val room = DesignRoom(
            x = ((maxWidth - side) / 2).coerceAtLeast(0.dp),
            top = geometry.coverTop.dp.coerceAtLeast(0.dp),
            bottom = if (mode.showsLyrics) geometry.gap.dp.coerceAtLeast(0.dp) else (fullHeight - geometry.coverTop.dp - side).coerceAtLeast(0.dp),
        )
        Column(
            Modifier
                .fillMaxSize()
                .then(
                    if (gesturesOnArea) {
                        // Cover-only modes: the whole area responds; long press only on the cover itself.
                        Modifier.playerGestures(
                            doubleTapSeek = settings.doubleTapSeek,
                            volume = volume,
                            onDoubleTap = doubleTap,
                            onLongPress = { onCoverMenu(true) },
                            longPressHit = { p ->
                                p.x >= (widthPx - sidePx) / 2f && p.x <= (widthPx + sidePx) / 2f && p.y >= coverTopPx && p.y <= coverTopPx + sidePx
                            },
                        )
                    } else {
                        Modifier
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(geometry.coverTop.dp))
            if (side > 1.dp) {
                // Long-press the cover for its edit menu: crop, replace, or restore the original.
                Box(
                    if (gesturesOnCover) {
                        Modifier.playerGestures(
                            doubleTapSeek = settings.doubleTapSeek,
                            volume = volume,
                            onDoubleTap = doubleTap,
                            onLongPress = { onCoverMenu(true) },
                        )
                    } else {
                        Modifier
                    },
                ) {
                    CoverArt(
                        songId = songId,
                        trackIndex = trackIndex,
                        dynamic = mode.dynamic,
                        frame = if (mode.framed) settings.frameStyle else null,
                        round = if (mode.round) settings.roundStyle else null,
                        isPlaying = isPlaying,
                        side = side,
                        settings = settings,
                        glowColor = glowColor,
                        spectrum = spectrum,
                        tint = tint,
                        room = room,
                        ambient = ambient,
                        title = title,
                        level = loudness,
                        progress = songProgress,
                    )
                    DropdownMenu(expanded = coverMenuOpen, onDismissRequest = { onCoverMenu(false) }) {
                        DropdownMenuItem(
                            text = { Text(t("Crop cover")) },
                            leadingIcon = { Icon(Icons.Rounded.Crop, null) },
                            onClick = { onCoverMenu(false); onEditCover(false) },
                        )
                        DropdownMenuItem(
                            text = { Text(t("Replace image")) },
                            leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) },
                            onClick = { onCoverMenu(false); onEditCover(true) },
                        )
                        if (hasCustomCover) {
                            DropdownMenuItem(
                                text = { Text(t("Restore original")) },
                                leadingIcon = { Icon(Icons.Rounded.Restore, null) },
                                onClick = { onCoverMenu(false); onRestoreCover() },
                            )
                        }
                    }
                }
            }
            if (mode.showsLyrics || lyricsAlpha > 0.01f) {
                LyricsPage(
                    songId = songId,
                    isPlaying = isPlaying,
                    onOpenStudio = onOpenLyricsStudio,
                    onOpenEditor = onOpenLyricsEditor,
                    loudness = loudness,
                    bottomInset = geometry.lyricsInset.dp,
                    chromeVisible = chromeVisible,
                    onBusyChange = onLyricsBusy,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = if (side > 1.dp) geometry.gap.dp else 0.dp)
                        .graphicsLayer { alpha = lyricsAlpha },
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
        if (gesturesOnArea || gesturesOnCover) {
            SeekFeedbackOverlay(seekFeedback) { seekFeedback = null }
            volume?.let { VolumeIndicator(it) }
        }
    }
}
