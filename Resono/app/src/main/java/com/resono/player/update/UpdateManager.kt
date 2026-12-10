package com.resono.player.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.os.SystemClock
import com.resono.player.data.repo.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Looks for a newer N Music release when the app is opened and offers it in a dialog with the
 * release notes. "Update later" snoozes that release for a day; a newer release asks right away.
 * The background check ([UpdateWorker]) notifies only about releases the dialog hasn't shown.
 */
class UpdateManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences(UpdateNotifier.PREFS, Context.MODE_PRIVATE)

    private val _available = MutableStateFlow<AppUpdate?>(null)

    /** The newest release found that is newer than this build, if any. */
    val available: StateFlow<AppUpdate?> = _available.asStateFlow()

    private val _prompt = MutableStateFlow<AppUpdate?>(null)

    /** The release the update dialog is showing; null when it is closed. */
    val prompt: StateFlow<AppUpdate?> = _prompt.asStateFlow()

    private var check: Job? = null
    @Volatile private var lastCheck = 0L

    /**
     * Called whenever the app comes to the front. Checks GitHub (at most every
     * [UpdatePolicy.RECHECK_MS]) and opens the dialog unless the release is snoozed or update
     * messages are turned off in Settings.
     */
    fun onAppOpened() {
        val now = SystemClock.elapsedRealtime()
        if (check?.isActive == true || _prompt.value != null) return
        if (lastCheck != 0L && now - lastCheck < UpdatePolicy.RECHECK_MS) return
        check = scope.launch {
            if (!settings.current().updateNotifications) return@launch
            val update = try {
                withContext(Dispatchers.IO) { UpdateChecker.findNewer(context) }
            } catch (e: IOException) {
                return@launch // offline or GitHub unreachable: try again next time
            }
            lastCheck = SystemClock.elapsedRealtime()
            _available.value = update
            if (update != null && UpdatePolicy.shouldPrompt(update.build, snoozedBuild(), snoozedUntil(), System.currentTimeMillis())) {
                show(update)
            }
        }
    }

    /** Checks now, whatever the settings and snooze say. For "Check for updates" in Settings. */
    suspend fun checkNow(): AppUpdate? {
        val update = withContext(Dispatchers.IO) { UpdateChecker.findNewer(context) }
        lastCheck = SystemClock.elapsedRealtime()
        _available.value = update
        return update
    }

    /** Opened from the update notification: shows the dialog for the newest release, snoozed or not. */
    fun showFromNotification() {
        scope.launch {
            val update = _available.value ?: runCatching { checkNow() }.getOrNull()
            if (update != null) show(update)
        }
    }

    fun show(update: AppUpdate) {
        _prompt.value = update
        // The dialog has told the user, so the background check won't notify about this release.
        UpdateNotifier.markShown(context, update.build)
    }

    /** "Update later": close and don't ask about this release for a day. */
    fun later(update: AppUpdate) {
        prefs.edit()
            .putInt(KEY_SNOOZED_BUILD, update.build)
            .putLong(KEY_SNOOZED_UNTIL, System.currentTimeMillis() + UpdatePolicy.SNOOZE_MS)
            .apply()
        _prompt.value = null
    }

    /** "Update": opens the APK download. False when no app can open the link. */
    fun download(activity: Context, update: AppUpdate): Boolean {
        _prompt.value = null
        return try {
            activity.startActivity(UpdateNotifier.downloadIntent(update))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    private fun snoozedBuild() = prefs.getInt(KEY_SNOOZED_BUILD, 0)
    private fun snoozedUntil() = prefs.getLong(KEY_SNOOZED_UNTIL, 0L)

    private companion object {
        const val KEY_SNOOZED_BUILD = "snoozed_build"
        const val KEY_SNOOZED_UNTIL = "snoozed_until"
    }
}
