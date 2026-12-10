package com.resono.player.update

import com.resono.player.i18n.t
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
import com.resono.player.MainActivity
import com.resono.player.R

/**
 * The "update available" notification from the background check. It lists the highlights;
 * tapping it opens N Music with the update dialog and the full notes.
 */
object UpdateNotifier {
    const val PREFS = "app_updates"
    private const val CHANNEL_ID = "app_updates"
    private const val NOTIFICATION_ID = 4201
    private const val KEY_NOTIFIED_BUILD = "notified_build"

    /** Opens the APK link; the browser downloads it and Android offers to install it. */
    fun downloadIntent(update: AppUpdate): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Notifies once per release, and not at all about a release the update dialog already showed. */
    fun notifyOnce(context: Context, update: AppUpdate) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_NOTIFIED_BUILD, 0) >= update.build) return
        if (show(context, update)) prefs.edit().putInt(KEY_NOTIFIED_BUILD, update.build).apply()
    }

    /** The update dialog showed [build]: no notification for it, and any open one goes away. */
    fun markShown(context: Context, build: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_NOTIFIED_BUILD, 0) < build) prefs.edit().putInt(KEY_NOTIFIED_BUILD, build).apply()
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    @SuppressLint("MissingPermission") // checked in canNotify()
    private fun show(context: Context, update: AppUpdate): Boolean {
        if (!canNotify(context)) return false
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_SHOW_UPDATE)
                .putExtra(MainActivity.EXTRA_SHOW_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val download = PendingIntent.getActivity(
            context,
            update.build,
            downloadIntent(update),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val highlights = update.notes.flatMap { it.highlights(3) }.distinct().take(3)
        val summary = if (highlights.isEmpty()) t("Tap to see what's new.") else highlights.joinToString(", ")
        val details = buildString {
            if (highlights.isEmpty()) {
                append(t("Improvements and bug fixes."))
            } else {
                append(t("What's new:"))
                highlights.forEach { append("\n• ").append(it) }
            }
            append(t("\n\nTap to see all changes and update. Your playlists, lyrics and settings are kept."))
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.media3_notification_small_icon)
            .setContentTitle(t("N Music {0} is available", update.versionLabel))
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setContentIntent(open)
            .addAction(0, t("Download"), download)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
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
            description = t("Tells you when a new version of N Music is released")
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private const val REQUEST_OPEN = 4202
    private const val ACTION_SHOW_UPDATE = "com.resono.player.SHOW_UPDATE"
}
