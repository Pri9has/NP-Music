package com.resono.player

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.ui.navigation.AppScaffold
import com.resono.player.ui.navigation.Routes
import com.resono.player.ui.permission.PermissionScreen
import com.resono.player.ui.permission.Permissions
import com.resono.player.ui.theme.ResonoTheme
import com.resono.player.ui.update.UpdateDialog
import com.resono.player.ui.theme.PhotoBackdrop
import com.resono.player.ui.help.AppDialogsHost
import com.resono.player.domain.model.AppSettings
import com.resono.player.update.UpdateWorker
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {

    /** Screens to open from outside the app: Now Playing (notification, widgets) or Library (widgets). */
    private val openRequests = Channel<String>(Channel.CONFLATED)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The language may have been changed in Android's own app settings (Android 13+),
        // which restarts this screen but not the app: reload the text for it.
        com.resono.player.i18n.I18n.init(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        // Background check for new releases, for when the app isn't open (only when enabled in Settings).
        if (savedInstanceState == null) UpdateWorker.schedule(this)
        val requests = openRequests.receiveAsFlow()
        setContent {
            val settings by appContainer.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            // Wait one frame for stored settings so the wrong theme never flashes.
            settings?.let { s ->
                ResonoTheme(s) { ResonoRoot(requests, s) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appContainer.player.connect()
        // Opening the app shows the update dialog when a newer release is out.
        appContainer.updates.onAppOpened()
        // Now and then (after a week and 20 songs), ask for a rating, unless the update message is up.
        appContainer.help.onAppOpened()
    }

    override fun onStop() {
        appContainer.player.disconnect()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_SHOW_UPDATE, false)) {
            appContainer.updates.showFromNotification()
            intent.removeExtra(EXTRA_SHOW_UPDATE)
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) {
            openRequests.trySend(Routes.NOW_PLAYING)
            intent.removeExtra(EXTRA_OPEN_PLAYER)
        } else if (intent.getBooleanExtra(EXTRA_OPEN_LIBRARY, false)) {
            openRequests.trySend(Routes.LIBRARY)
            intent.removeExtra(EXTRA_OPEN_LIBRARY)
        }
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "com.resono.player.OPEN_PLAYER"
        const val EXTRA_OPEN_LIBRARY = "com.resono.player.OPEN_LIBRARY"
        const val EXTRA_SHOW_UPDATE = "com.resono.player.SHOW_UPDATE"
    }
}

@Composable
private fun ResonoRoot(openRequests: Flow<String>, settings: AppSettings) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(Permissions.hasAudio(context)) }
    LifecycleResumeEffect(Unit) {
        hasPermission = Permissions.hasAudio(context)
        onPauseOrDispose { }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PhotoBackdrop(settings)
        if (hasPermission) {
            LaunchedEffect(Unit) { context.appContainer.library.startWatching() }
            AppScaffold(openRequests)
        } else {
            PermissionScreen(onGranted = { hasPermission = true })
        }
        // Help pages are drawn over the app here, inside its window.
        AppDialogsHost()
        com.resono.player.ui.tags.SongToolsHost()
    }
    UpdatePrompt()
}

/** The update dialog, over whatever screen is open, when a newer release is waiting. */
@Composable
private fun UpdatePrompt() {
    val context = LocalContext.current
    val updates = context.appContainer.updates
    val update by updates.prompt.collectAsStateWithLifecycle()
    update?.let { shown ->
        UpdateDialog(
            update = shown,
            onUpdate = {
                if (!updates.download(context, shown)) context.appContainer.events.show("No browser found to download the update")
            },
            onLater = { updates.later(shown) },
        )
    }
}
