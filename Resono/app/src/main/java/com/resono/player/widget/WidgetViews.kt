package com.resono.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.util.TypedValue
import android.view.KeyEvent
import android.widget.RemoteViews
import com.resono.player.MainActivity
import com.resono.player.R
import com.resono.player.domain.model.WidgetPalette
import com.resono.player.playback.PlaybackService
import kotlin.math.min
import kotlin.math.roundToInt

/** The three home-screen widgets. */
internal enum class WidgetKind(
    val provider: Class<out AppWidgetProvider>,
    /** Card corner radius in dp. */
    val cornerDp: Float,
    /** Size used until the launcher reports one, in dp. */
    val defaultWidthDp: Int,
    val defaultHeightDp: Int,
) {
    MINI(MiniPlayerWidget::class.java, 26f, 320, 150),
    COMPACT(CompactWidget::class.java, 22f, 320, 72),
    VINYL(VinylWidget::class.java, 26f, 220, 240),
    ;

    fun component(context: Context) = ComponentName(context, provider)

    /** The layout for this widget; the vinyl uses a spinning label while playing. */
    fun layout(playing: Boolean): Int = when (this) {
        MINI -> R.layout.widget_mini
        COMPACT -> R.layout.widget_compact
        VINYL -> if (playing) R.layout.widget_vinyl_playing else R.layout.widget_vinyl
    }
}

/** Bitmaps and colours for one render, shared by all widgets. */
internal class WidgetFrame(
    val snapshot: WidgetSnapshot,
    val palette: WidgetPalette,
    /** The cover (custom if set), or null when the song has none. */
    val art: Bitmap?,
)

/** Builds the RemoteViews of each widget. */
internal object WidgetViews {

    private val labelIds = intArrayOf(
        R.id.label_0, R.id.label_1, R.id.label_2, R.id.label_3, R.id.label_4, R.id.label_5,
        R.id.label_6, R.id.label_7, R.id.label_8, R.id.label_9, R.id.label_10, R.id.label_11,
        R.id.label_12, R.id.label_13, R.id.label_14, R.id.label_15, R.id.label_16, R.id.label_17,
    )

    init {
        check(labelIds.size == WidgetArt.SPIN_FRAMES)
    }

    // region Clicks

    private const val REQUEST_OPEN_PLAYER = 40
    private const val REQUEST_OPEN_LIBRARY = 41
    private const val REQUEST_PLAY = 42

    private fun openApp(context: Context, extra: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(extra, true)
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Tapping a widget opens Now Playing, like the notification does. */
    fun openPlayer(context: Context): PendingIntent = openApp(context, MainActivity.EXTRA_OPEN_PLAYER, REQUEST_OPEN_PLAYER)

    private fun openLibrary(context: Context): PendingIntent = openApp(context, MainActivity.EXTRA_OPEN_LIBRARY, REQUEST_OPEN_LIBRARY)

    /**
     * Play starts the playback service in the foreground with a media "play" button
     * press, the same way Media3's own notification does. Android allows this from a
     * widget tap even when the app is in the background, and Media3 resumes the last
     * queue if the player is empty.
     */
    private fun play(context: Context): PendingIntent {
        val intent = Intent(context, PlaybackService::class.java)
            .setAction(Intent.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        return PendingIntent.getForegroundService(context, REQUEST_PLAY, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Pause, next and previous go through a MediaController (WidgetActionReceiver). */
    private fun command(context: Context, action: String): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun playPause(context: Context, s: WidgetSnapshot): PendingIntent = when {
        !s.hasSong -> openPlayer(context)
        s.isPlaying -> command(context, WidgetActionReceiver.ACTION_PAUSE)
        else -> play(context)
    }

    // endregion

    // region Shared parts

    private fun RemoteViews.setCard(bitmap: Bitmap) {
        setImageViewBitmap(R.id.bg, bitmap)
    }

    /**
     * Only the card, for the in-between steps of a colour fade. [playing] must match the
     * layout the widget shows now (the vinyl has two).
     */
    fun cardOnly(context: Context, kind: WidgetKind, playing: Boolean, card: Bitmap): RemoteViews =
        RemoteViews(context.packageName, kind.layout(playing)).apply { setCard(card) }

    private fun RemoteViews.texts(context: Context, s: WidgetSnapshot, p: WidgetPalette) {
        if (s.hasSong) {
            setTextViewText(R.id.title, s.title.ifBlank { context.getString(R.string.widget_unknown_title) })
            setTextViewText(R.id.artist, s.artist.ifBlank { context.getString(R.string.widget_unknown_artist) })
        } else {
            setTextViewText(R.id.title, context.getString(R.string.app_name))
            setTextViewText(R.id.artist, context.getString(R.string.widget_nothing_playing))
        }
        setTextColor(R.id.title, p.content.toInt())
        setTextColor(R.id.artist, p.contentVariant.toInt())
    }

    private fun RemoteViews.playButton(context: Context, s: WidgetSnapshot, p: WidgetPalette, filled: Boolean) {
        setImageViewResource(R.id.play_icon, if (s.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
        if (filled) {
            setInt(R.id.play_bg, "setColorFilter", p.accent.toInt())
            setInt(R.id.play_icon, "setColorFilter", p.onAccent.toInt())
        } else {
            setInt(R.id.play_icon, "setColorFilter", p.accent.toInt())
        }
        setContentDescription(R.id.play, context.getString(if (s.isPlaying) R.string.widget_pause else R.string.widget_play))
        setOnClickPendingIntent(R.id.play, playPause(context, s))
    }

    private fun RemoteViews.common(context: Context, p: WidgetPalette) {
        setOnClickPendingIntent(R.id.widget_root, openPlayer(context))
        setOnClickPendingIntent(R.id.apps, openLibrary(context))
        setInt(R.id.apps, "setColorFilter", p.contentVariant.toInt())
    }

    private fun withAlpha(color: Long, alpha: Float): Int =
        ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (color.toInt() and 0x00FFFFFF)

    // endregion

    // region Widgets

    fun mini(context: Context, f: WidgetFrame, card: Bitmap, cover: Bitmap): RemoteViews {
        val p = f.palette
        val s = f.snapshot
        return RemoteViews(context.packageName, R.layout.widget_mini).apply {
            setCard(card)
            common(context, p)
            setImageViewBitmap(R.id.art, cover)
            setInt(R.id.divider, "setBackgroundColor", withAlpha(p.content, 0.16f))
            texts(context, s, p)
            playButton(context, s, p, filled = true)
            for (id in intArrayOf(R.id.prev, R.id.next)) setInt(id, "setColorFilter", p.content.toInt())
            setOnClickPendingIntent(R.id.prev, if (s.hasSong) command(context, WidgetActionReceiver.ACTION_PREVIOUS) else openPlayer(context))
            setOnClickPendingIntent(R.id.next, if (s.hasSong) command(context, WidgetActionReceiver.ACTION_NEXT) else openPlayer(context))
            setInt(R.id.wave_track, "setColorFilter", p.content.toInt())
            setInt(R.id.wave_track, "setImageAlpha", 64)
            setInt(R.id.wave_fill, "setColorFilter", p.accent.toInt())
            progress(this, WidgetKind.MINI, s.level())
        }
    }

    fun compact(context: Context, f: WidgetFrame, card: Bitmap, cover: Bitmap): RemoteViews {
        val p = f.palette
        val s = f.snapshot
        return RemoteViews(context.packageName, R.layout.widget_compact).apply {
            setCard(card)
            common(context, p)
            setImageViewBitmap(R.id.art, cover)
            setInt(R.id.divider, "setBackgroundColor", withAlpha(p.content, 0.16f))
            texts(context, s, p)
            playButton(context, s, p, filled = false)
            setInt(R.id.ring_track, "setColorFilter", p.content.toInt())
            setInt(R.id.ring_track, "setImageAlpha", 46)
            setInt(R.id.ring_fill, "setColorFilter", p.accent.toInt())
            progress(this, WidgetKind.COMPACT, s.level())
        }
    }

    /** Sizes of the vinyl parts in dp for a widget of the given size (fixed before Android 12). */
    class VinylGeometry(val discDp: Float) {
        val boxWidthDp = discDp * WidgetArt.VINYL_WIDTH_RATIO
        val labelDp = discDp * WidgetArt.LABEL_RATIO
        val labelMarginDp = (discDp - labelDp) / 2f

        companion object {
            /** Matches the defaults in widget_vinyl.xml. */
            val DEFAULT = VinylGeometry(96f)

            fun forSize(widthDp: Int, heightDp: Int): VinylGeometry {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return DEFAULT
                val padding = 2 * (WidgetArt.GLOW_DP + 12f)
                val below = 44f + 6f + 14f // title row, its gap, progress bar with its gap
                val byHeight = heightDp - padding - below
                val byWidth = (widthDp - padding) / WidgetArt.VINYL_WIDTH_RATIO
                return VinylGeometry(min(byHeight, byWidth).coerceIn(64f, 220f))
            }
        }
    }

    fun vinyl(
        context: Context,
        f: WidgetFrame,
        card: Bitmap,
        geometry: VinylGeometry,
        disc: Bitmap,
        labels: List<Bitmap>,
    ): RemoteViews {
        val p = f.palette
        val s = f.snapshot
        val playing = s.isPlaying
        return RemoteViews(context.packageName, WidgetKind.VINYL.layout(playing)).apply {
            setCard(card)
            common(context, p)
            texts(context, s, p)
            playButton(context, s, p, filled = true)
            setImageViewBitmap(R.id.disc, disc)
            if (playing) {
                labels.forEachIndexed { i, bitmap -> setImageViewBitmap(labelIds[i], bitmap) }
            } else {
                setImageViewBitmap(R.id.label, labels.first())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dip = TypedValue.COMPLEX_UNIT_DIP
                val label = if (playing) R.id.label_flipper else R.id.label
                setViewLayoutWidth(R.id.disc_box, geometry.boxWidthDp, dip)
                setViewLayoutHeight(R.id.disc_box, geometry.discDp, dip)
                setViewLayoutWidth(label, geometry.labelDp, dip)
                setViewLayoutHeight(label, geometry.labelDp, dip)
                setViewLayoutMargin(label, RemoteViews.MARGIN_START, geometry.labelMarginDp, dip)
            }
            setInt(R.id.bar_track, "setColorFilter", p.content.toInt())
            setInt(R.id.bar_track, "setImageAlpha", 46)
            setInt(R.id.bar_fill, "setColorFilter", p.accent.toInt())
            progress(this, WidgetKind.VINYL, s.level())
        }
    }

    /** Sets the progress of a widget; also used alone for the cheap once-a-second updates. */
    fun progress(views: RemoteViews, kind: WidgetKind, level: Int) {
        val id = when (kind) {
            WidgetKind.MINI -> R.id.wave_fill
            WidgetKind.COMPACT -> R.id.ring_fill
            WidgetKind.VINYL -> R.id.bar_fill
        }
        views.setInt(id, "setImageLevel", level)
    }

    // endregion

    /** The widget's size in dp as the launcher reports it (portrait width and height). */
    fun sizeDp(manager: AppWidgetManager, id: Int, kind: WidgetKind): Pair<Int, Int> {
        val options = manager.getAppWidgetOptions(id)
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        return (if (w > 0) w else kind.defaultWidthDp).coerceIn(80, 640) to (if (h > 0) h else kind.defaultHeightDp).coerceIn(40, 640)
    }
}
