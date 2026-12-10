package com.resono.player.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.resono.player.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Background check for a newer release. Runs every few hours while the phone is online, so
 * people who don't open the app still hear about updates. (Opening the app checks right away:
 * see [UpdateManager].) Does nothing (and sends nothing) when update notifications are turned
 * off in Settings.
 */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!applicationContext.appContainer.settings.current().updateNotifications) return Result.success()
        return try {
            val update = withContext(Dispatchers.IO) { UpdateChecker.findNewer(applicationContext) }
            if (update != null) UpdateNotifier.notifyOnce(applicationContext, update)
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val PERIODIC = "update-check"

        /** Keeps the periodic check scheduled. Safe to call on every launch. */
        fun schedule(context: Context) {
            val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val workManager = WorkManager.getInstance(context)
            workManager.enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }
    }
}
