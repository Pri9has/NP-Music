package com.resono.player.update

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.resono.player.R

/** Shows the "update available" notification. Tapping it downloads the new APK in the browser. */
object UpdateNotifier {
    private const val CHANNEL_ID = "app_updates"
    private const val NOTIFICATION_ID = 4201
    private const val PREFS = "app_updates"
    private const val KEY_NOTIFIED_BUILD = "notified_build"

    /** Opens the APK link; the browser downloads it and Android offers to install it. */
    fun downloadIntent(update: AppUpdate): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Notifies once per release, so background checks don't repeat the same notification. */
    fun notifyOnce(context: Context, update: AppUpdate) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_NOTIFIED_BUILD, 0) >= update.build) return
        if (show(context, update)) prefs.edit().putInt(KEY_NOTIFIED_BUILD, update.build).apply()
    }

    @SuppressLint("MissingPermission") // checked in canNotify()
    private fun show(context: Context, update: AppUpdate): Boolean {
        if (!canNotify(context)) return false
        createChannel(context)
        val download = PendingIntent.getActivity(
            context,
            update.build,
            downloadIntent(update),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.media3_notification_small_icon)
            .setContentTitle("N Music update available")
            .setContentText("Version ${update.label} is ready. Tap to download.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Version ${update.label} is ready. Tap to download, then open the file to install it. " +
                        "Your playlists, lyrics and settings are kept.",
                ),
            )
            .setContentIntent(download)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Tells you when a new version of N Music is released"
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }
}
