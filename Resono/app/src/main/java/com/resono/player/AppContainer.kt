package com.resono.player

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.resono.player.audio.AudioEffectsRepository
import com.resono.player.audio.AudioInfoRepository
import com.resono.player.audio.dsp.AudioClock
import com.resono.player.audio.dsp.DspMeters
import com.resono.player.audio.dsp.SpectrumAnalyzer
import com.resono.player.data.backup.BackupManager
import com.resono.player.data.artwork.ArtworkFetcher
import com.resono.player.data.artwork.ArtworkKeyer
import com.resono.player.data.artwork.CustomArtworkRepository
import com.resono.player.data.artwork.PlaylistCoverFetcher
import com.resono.player.data.artwork.PlaylistCoverKeyer
import com.resono.player.data.artwork.PlaylistCoverRepository
import com.resono.player.data.db.AppDatabase
import com.resono.player.data.repo.LibraryRepository
import com.resono.player.data.repo.LyricsRepository
import com.resono.player.data.repo.PlaylistRepository
import com.resono.player.data.repo.QueueStore
import com.resono.player.data.repo.SettingsRepository
import com.resono.player.data.repo.audioEffectsStore
import com.resono.player.data.repo.playbackStateStore
import com.resono.player.data.repo.settingsStore
import com.resono.player.playback.AppEvents
import com.resono.player.playback.PlayerConnection
import com.resono.player.playback.SleepTimer
import com.resono.player.update.UpdateManager
import com.resono.player.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container (one per process). Everything here is shared by the
 * UI and the playback service, which run in the same process.
 */
class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: AppDatabase = AppDatabase.build(app)

    val settings = SettingsRepository(app.settingsStore)
    val library = LibraryRepository(app, database, appScope)
    val playlistCovers = PlaylistCoverRepository(app, appScope)
    val playlists = PlaylistRepository(app, database, playlistCovers)
    val effects = AudioEffectsRepository(app.audioEffectsStore, database.eqPresetDao(), appScope)
    val queueStore = QueueStore(app.playbackStateStore)
    val lyrics = LyricsRepository(app, database.lyricsDao())
    val customArtwork = CustomArtworkRepository(app, database.customArtworkDao(), library, appScope)

    val audioInfo = AudioInfoRepository()
    val spectrum = SpectrumAnalyzer()
    val audioClock = AudioClock()
    val dspMeters = DspMeters()
    val sleepTimer = SleepTimer()
    val events = AppEvents()
    val player = PlayerConnection(app, appScope)
    val widgets = WidgetUpdater(app, settings, customArtwork, appScope)
    val updates = UpdateManager(app, settings, appScope)
    val help = com.resono.player.help.HelpManager(app, appScope)
    val songTools = com.resono.player.ui.tags.SongTools()
    val backup = BackupManager(app, database, app.settingsStore, app.audioEffectsStore, effects, playlists, playlistCovers, customArtwork, library)
}

class ResonoApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // The app's language (English, Bangla or Hindi) before any text is shown.
        com.resono.player.i18n.I18n.init(this)
        container = AppContainer(this)
        // Home-screen widgets follow theme and settings changes even while nothing plays.
        container.widgets.start()
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(ArtworkKeyer())
            add(ArtworkFetcher.Factory(this@ResonoApp) { container.customArtwork })
            add(PlaylistCoverKeyer())
            add(PlaylistCoverFetcher.Factory(this@ResonoApp) { container.playlistCovers })
        }
        .crossfade(220)
        .build()
}

val Context.appContainer: AppContainer
    get() = (applicationContext as ResonoApp).container
