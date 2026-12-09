package com.resono.player.widget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.resono.player.appContainer
import com.resono.player.playback.PlaybackService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pause, next and previous from the widgets. They are sent through a MediaController,
 * the same path the app, the notification and Bluetooth use, so the widgets control
 * real playback. Connecting also starts the playback service when needed; it restores
 * the last queue first, so "next" on a closed app moves to the next song of that queue.
 * (Play goes straight to the service, see WidgetViews.)
 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in ACTIONS) return
        val app = context.applicationContext
        if (action == ACTION_PAUSE) app.appContainer.widgets.expectPaused()

        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()

        fun finish(controller: MediaController?) {
            if (!finished.compareAndSet(false, true)) return
            if (controller != null) controller.release() else MediaController.releaseFuture(future)
            pending.finish()
        }
        main.postDelayed({ finish(null) }, TIMEOUT_MS)

        future.addListener({
            val controller = try {
                future.get()
            } catch (e: Exception) {
                finish(null)
                return@addListener
            }
            whenQueueReady(controller, main) {
                when (action) {
                    ACTION_PAUSE -> controller.pause()
                    ACTION_NEXT -> controller.seekToNext()
                    ACTION_PREVIOUS -> controller.seekToPrevious()
                }
                // Give the command a moment to reach the session before disconnecting.
                main.postDelayed({ finish(controller) }, 400)
            }
        }, ContextCompat.getMainExecutor(app))
    }

    /** Runs [block] once the player has its queue (restored by the service on a cold start). */
    private fun whenQueueReady(controller: MediaController, main: Handler, block: () -> Unit) {
        if (controller.mediaItemCount > 0) {
            block()
            return
        }
        val ran = AtomicBoolean(false)
        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (controller.mediaItemCount > 0 && ran.compareAndSet(false, true)) {
                    controller.removeListener(this)
                    block()
                }
            }
        }
        controller.addListener(listener)
        main.postDelayed({
            if (ran.compareAndSet(false, true)) {
                controller.removeListener(listener)
                block()
            }
        }, QUEUE_WAIT_MS)
    }

    companion object {
        const val ACTION_PAUSE = "com.resono.player.widget.PAUSE"
        const val ACTION_NEXT = "com.resono.player.widget.NEXT"
        const val ACTION_PREVIOUS = "com.resono.player.widget.PREVIOUS"
        private val ACTIONS = setOf(ACTION_PAUSE, ACTION_NEXT, ACTION_PREVIOUS)
        private const val TIMEOUT_MS = 8_000L
        private const val QUEUE_WAIT_MS = 3_000L
    }
}
