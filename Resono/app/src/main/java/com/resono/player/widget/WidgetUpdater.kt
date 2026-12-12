package com.resono.player.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.resono.player.data.artwork.Artwork
import com.resono.player.data.artwork.ArtworkColors
import com.resono.player.data.artwork.CustomArtworkRepository
import com.resono.player.data.repo.SettingsRepository
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.NowPlayingBackground
import com.resono.player.domain.model.NowPlayingMode
import com.resono.player.domain.model.ThemeColors
import com.resono.player.domain.model.WidgetPalette
import com.resono.player.ui.theme.appColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps the three home-screen widgets in step with the app. The playback service
 * publishes every song and play/pause change; the theme comes from the same settings
 * and colour maths the Now Playing screen uses (current display mode's background,
 * cover tint, accent and contrast), so widgets and app always match. A full redraw
 * happens only when something visible changes; while playing with the screen on, the
 * progress moves with a tiny update once a second.
 */
class WidgetUpdater(
    private val context: Context,
    private val settings: SettingsRepository,
    private val customArtwork: CustomArtworkRepository,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("widget_state", Context.MODE_PRIVATE)
    private val snapshot = MutableStateFlow(WidgetSnapshot.load(prefs))
    private val screenOn = MutableStateFlow(true)
    private val renderLock = Mutex()
    private var started = false

    /** Which layout each widget id got last (the vinyl's differs while playing), for progress updates. */
    private val playingLayout = ConcurrentHashMap<Int, Boolean>()

    /** The card each widget shows now (and what it was drawn from), so colour changes can fade. */
    private val lastCards = ConcurrentHashMap<Int, Pair<Any, Bitmap>>()

    /** Last progress level sent to each widget; unchanged levels aren't sent again. */
    private val lastLevels = ConcurrentHashMap<Int, Int>()

    private var artCache: Pair<Artwork, ArtBundle?>? = null
    private val bitmapCache = HashMap<Any, Any>()

    private class ArtBundle(val bitmap: Bitmap, val tint: Long?)

    /** Starts watching settings and playback (once per process). */
    fun start() {
        if (started) return
        started = true
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        screenOn.value = power.isInteractive
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    screenOn.value = intent.action == Intent.ACTION_SCREEN_ON
                }
            },
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        scope.launch {
            combine(
                snapshot.map { it.visualKey() }.distinctUntilChanged(),
                settings.settings.distinctUntilChanged(),
                settings.backgrounds.distinctUntilChanged(),
                customArtwork.versions,
            ) { _, s, backgrounds, versions -> RenderInput(s, backgrounds, versions) }
                .collectLatest { input ->
                    // Let bursts of player events settle into one redraw.
                    delay(60)
                    renderAll(input)
                }
        }
        scope.launch {
            combine(snapshot.map { it.isPlaying }.distinctUntilChanged(), screenOn) { playing, on -> playing && on }
                .collectLatest { ticking ->
                    if (!ticking) return@collectLatest
                    while (isActive) {
                        delay(PROGRESS_INTERVAL_MS)
                        pushProgress()
                    }
                }
        }
    }

    /** Called by the playback service whenever the song, position or play state changes. */
    fun publish(next: WidgetSnapshot) {
        val previous = snapshot.value
        snapshot.value = next
        if (previous.visualKey() == next.visualKey()) {
            // Only the position moved (a seek): move the progress right away.
            scope.launch { pushProgress() }
        } else {
            next.save(prefs)
        }
    }

    /** Shows the expected state at once after a widget button press; the service confirms it moments later. */
    fun expectPaused() {
        val s = snapshot.value
        val now = SystemClock.elapsedRealtime()
        if (s.isPlaying) publish(s.copy(isPlaying = false, positionMs = s.positionAt(now), atElapsed = now))
    }

    /** Redraws every widget now (a widget was added or resized); [done] runs when finished. */
    fun refreshNow(done: () -> Unit = {}) {
        start()
        scope.launch {
            try {
                withTimeoutOrNull(9_000) {
                    renderAll(RenderInput(settings.settings.first(), settings.backgrounds.first(), customArtwork.versions.value))
                }
            } finally {
                done()
            }
        }
    }

    fun forget(ids: IntArray) {
        ids.forEach {
            lastCards.remove(it)
            lastLevels.remove(it)
            playingLayout.remove(it)
        }
    }

    private class RenderInput(
        val settings: AppSettings,
        val backgrounds: Map<NowPlayingMode, NowPlayingBackground>,
        val versions: Map<Long, Long>,
    )

    private fun widgetIds(manager: AppWidgetManager): Map<WidgetKind, IntArray> =
        WidgetKind.entries.associateWith { manager.getAppWidgetIds(it.component(context)) ?: IntArray(0) }

    private suspend fun renderAll(input: RenderInput) = renderLock.withLock {
        try {
            val manager = AppWidgetManager.getInstance(context) ?: return@withLock
            val ids = widgetIds(manager)
            if (ids.values.all { it.isEmpty() }) return@withLock
            val s = snapshot.value
            val art = loadArt(s.songId, input.versions)
            val palette = palette(input, art?.tint)
            val frame = WidgetFrame(s, palette, art?.bitmap)
            val scale = WidgetArt.scale(context)
            usedKeys.clear()
            val updates = ArrayList<Pair<Int, RemoteViews>>()
            val fades = ArrayList<Fade>()
            for ((kind, kindIds) in ids) {
                for (id in kindIds) {
                    val built = build(kind, id, manager, frame, scale)
                    updates += id to built.views
                    val previous = lastCards[id]
                    if (previous != null && previous.first != built.cardKey &&
                        previous.second.width == built.card.width && previous.second.height == built.card.height
                    ) {
                        fades += Fade(id, kind, previous.second, built.card)
                    }
                    lastCards[id] = built.cardKey to built.card
                }
            }
            // A new background (theme change, or a new cover tint with Original) fades in
            // over about a quarter of a second: a few blended cards, then the real update.
            // Only the card is sent for the in-between steps.
            for (step in 1..FADE_STEPS) {
                if (fades.isEmpty()) break
                val t = step / (FADE_STEPS + 1f)
                for (fade in fades) {
                    val views = WidgetViews.cardOnly(context, fade.kind, playingLayout[fade.id] ?: false, WidgetArt.blend(fade.from, fade.to, t))
                    manager.partiallyUpdateAppWidget(fade.id, views)
                }
                delay(FADE_STEP_MS)
            }
            for ((id, views) in updates) {
                manager.updateAppWidget(id, views)
                playingLayout[id] = s.isPlaying
                lastLevels[id] = s.level()
            }
            // Keep only the images this render used.
            bitmapCache.keys.retainAll(usedKeys)
        } catch (e: Exception) {
            // A widget must never take the app down; the next change redraws it.
            Log.w(TAG, "Couldn't update widgets", e)
        }
    }

    /** The same inputs the Now Playing screen uses: theme, accent, display mode's background, cover tint. */
    private fun palette(input: RenderInput, tint: Long?): WidgetPalette {
        val scheme = appColorScheme(context, input.settings)
        val theme = ThemeColors(
            background = scheme.background.argbLong(),
            onBackground = scheme.onBackground.argbLong(),
            onSurfaceVariant = scheme.onSurfaceVariant.argbLong(),
            primary = scheme.primary.argbLong(),
            onPrimary = scheme.onPrimary.argbLong(),
        )
        val background = com.resono.player.domain.model.DisplayKind.background(input.settings.nowPlayingMode.kind, input.backgrounds)
        return WidgetPalette.resolve(background, theme, tint)
    }

    private fun Color.argbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL

    private class Fade(val id: Int, val kind: WidgetKind, val from: Bitmap, val to: Bitmap)

    private class Built(val views: RemoteViews, val cardKey: Any, val card: Bitmap)

    private fun build(kind: WidgetKind, id: Int, manager: AppWidgetManager, f: WidgetFrame, scale: Float): Built {
        val (wDp, hDp) = WidgetViews.sizeDp(manager, id, kind)
        val cardKey = listOf("card", kind, wDp, hDp, f.palette, scale)
        val card = cached(cardKey) {
            WidgetArt.background((wDp * scale).toInt(), (hDp * scale).toInt(), scale, f.palette, kind.cornerDp)
        }
        val artKey = f.snapshot.songId to (artCache?.first?.version ?: 0L)
        val views = when (kind) {
            WidgetKind.MINI, WidgetKind.COMPACT -> {
                // The cover fills the card's height; its pixel size only needs to be sharp.
                val coverDp = if (kind == WidgetKind.MINI) (hDp - 2 * (WidgetArt.GLOW_DP + 10f)) else (hDp - 2 * (WidgetArt.GLOW_DP + 8f))
                val coverPx = (coverDp.coerceIn(32f, 220f) * scale).toInt()
                val radius = (if (kind == WidgetKind.MINI) 18f else 14f) * scale
                val cover = cached(listOf("cover", artKey, coverPx, radius, f.palette.accent)) {
                    WidgetArt.cover(context, f.art, coverPx, radius, f.palette.accent)
                }
                if (kind == WidgetKind.MINI) WidgetViews.mini(context, f, card, cover) else WidgetViews.compact(context, f, card, cover)
            }
            WidgetKind.VINYL -> {
                val geometry = WidgetViews.VinylGeometry.forSize(wDp, hDp)
                val discPx = (geometry.discDp * scale).toInt()
                val disc = cached(listOf("disc", discPx, f.palette.accent, f.snapshot.isPlaying)) {
                    WidgetArt.disc(discPx, scale, f.palette.accent, f.snapshot.isPlaying)
                }
                // Labels stay small: 18 of them travel with every vinyl update.
                val labelPx = (geometry.labelDp * scale).toInt().coerceAtMost(LABEL_MAX_PX)
                val labels = if (f.snapshot.isPlaying) {
                    cached(listOf("labels", artKey, labelPx, f.palette.accent)) { WidgetArt.labelFrames(context, f.art, labelPx, f.palette.accent) }
                } else {
                    listOf(cached(listOf("label", artKey, labelPx, f.palette.accent)) { WidgetArt.label(context, f.art, labelPx, 0f, f.palette.accent) })
                }
                WidgetViews.vinyl(context, f, card, geometry, disc, labels)
            }
        }
        return Built(views, cardKey, card)
    }

    /** Images from the last render are reused when nothing about them changed. */
    private val usedKeys = HashSet<Any>()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> cached(key: Any, create: () -> T): T {
        usedKeys += key
        return bitmapCache.getOrPut(key, create) as T
    }

    /** The song's cover (custom if set) and its tint colour, loaded once per song and cover version. */
    private suspend fun loadArt(songId: Long?, versions: Map<Long, Long>): ArtBundle? {
        if (songId == null) return null
        val artwork = Artwork(songId, versions[songId] ?: 0L)
        artCache?.let { (key, bundle) -> if (key == artwork) return bundle }
        val request = ImageRequest.Builder(context)
            .data(artwork)
            .size(ART_PX)
            .allowHardware(false)
            .build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        val tint = ArtworkColors.coverTint(context, artwork)?.let { it.toLong() and 0xFFFFFFFFL }
        val bundle = bitmap?.let { ArtBundle(it, tint) }
        artCache = artwork to bundle
        return bundle
    }

    /** Moves the progress of every widget (partial update: no images, just a level). */
    private fun pushProgress() {
        try {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val level = snapshot.value.level()
            for ((kind, ids) in widgetIds(manager)) {
                for (id in ids) {
                    // The launcher re-applies the whole widget on every update, so only send real changes.
                    if (lastLevels[id] == level) continue
                    val views = RemoteViews(context.packageName, kind.layout(playingLayout[id] ?: false))
                    WidgetViews.progress(views, kind, level)
                    manager.partiallyUpdateAppWidget(id, views)
                    lastLevels[id] = level
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't update widget progress", e)
        }
    }

    private companion object {
        const val TAG = "WidgetUpdater"
        const val ART_PX = 480
        /** How often the progress moves while playing with the screen on. */
        const val PROGRESS_INTERVAL_MS = 2_000L
        const val FADE_STEPS = 3
        const val FADE_STEP_MS = 70L
        const val LABEL_MAX_PX = 150
    }
}
