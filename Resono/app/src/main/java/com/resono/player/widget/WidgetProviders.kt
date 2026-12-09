package com.resono.player.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.resono.player.appContainer

/**
 * Base for the three widgets. The launcher asks for a redraw when a widget is added,
 * resized or after a restart; everything is drawn by [WidgetUpdater], from the same
 * playback state and theme as the app.
 */
abstract class NMusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        redraw(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        redraw(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        context.appContainer.widgets.forget(appWidgetIds)
    }

    private fun redraw(context: Context) {
        // Keep the process alive until the widgets are drawn.
        val pending = goAsync()
        context.appContainer.widgets.refreshNow { pending.finish() }
    }
}

/** Cover, title, artist, waveform progress and previous / play / next. */
class MiniPlayerWidget : NMusicWidgetProvider()

/** A turntable: the record spins while playing, with a progress bar and play/pause. */
class VinylWidget : NMusicWidgetProvider()

/** One row: small cover, title, artist and a play button ringed by the progress. */
class CompactWidget : NMusicWidgetProvider()
