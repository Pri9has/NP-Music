package com.resono.player.ui.player

import com.resono.player.i18n.t
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Music volume for the swipe gesture. The level moves smoothly with the finger and
 * the system volume follows in its own steps, without the system volume panel (the
 * player shows its own indicator).
 */
@Stable
internal class VolumeController(private val audio: AudioManager?) {
    private val max = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

    /** False on devices with fixed volume (the gesture is then skipped). */
    val adjustable: Boolean = audio != null && !audio.isVolumeFixed

    var level by mutableFloatStateOf(read())
        private set
    var active by mutableStateOf(false)
        private set

    /** Bumped on every change, to keep the indicator up a moment after the last one. */
    var changes by mutableIntStateOf(0)
        private set

    private fun read(): Float = audio?.let { it.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat() } ?: 0f

    fun begin() {
        level = read()
        active = true
        changes++
    }

    fun adjust(delta: Float) {
        level = (level + delta).coerceIn(0f, 1f)
        val index = (level * max).roundToInt()
        try {
            if (audio != null && audio.getStreamVolume(AudioManager.STREAM_MUSIC) != index) {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
            }
        } catch (e: SecurityException) {
            // Some devices refuse volume changes in Do Not Disturb; the indicator still shows the level.
        }
        changes++
    }

    fun end() {
        active = false
        changes++
    }
}

@Composable
internal fun rememberVolumeController(context: Context): VolumeController =
    remember(context) { VolumeController(context.getSystemService(AudioManager::class.java)) }

/** The last double-tap skip shown on screen; repeated taps on the same side add up. */
internal data class SeekFeedback(val forward: Boolean, val seconds: Int, val at: Long)

/**
 * Double tap (left half back, right half forward), long press (when [onLongPress] is
 * given and lands where [longPressHit] allows) and vertical swipes for volume.
 * Horizontal swipes are left alone, so the Display Mode swipe keeps working, and the
 * lyrics are never covered: callers apply this only to the cover area.
 */
@Composable
internal fun Modifier.playerGestures(
    doubleTapSeek: Boolean,
    volume: VolumeController?,
    onDoubleTap: (forward: Boolean) -> Unit,
    onLongPress: (() -> Unit)?,
    longPressHit: (Offset) -> Boolean = { true },
): Modifier {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val tap by rememberUpdatedState(onDoubleTap)
    val longPress by rememberUpdatedState(onLongPress)
    val hit by rememberUpdatedState(longPressHit)
    // A swipe of this length goes from silent to full volume.
    val rangePx = with(density) { 260.dp.toPx() }
    val tapEnabled = doubleTapSeek || onLongPress != null
    val volumeEnabled = volume != null && volume.adjustable
    return this
        .then(
            if (tapEnabled) {
                Modifier.pointerInput(doubleTapSeek, onLongPress != null) {
                    detectTapGestures(
                        onDoubleTap = if (doubleTapSeek) { p -> tap(p.x > size.width / 2f) } else null,
                        onLongPress = if (onLongPress != null) {
                            { p ->
                                if (hit(p)) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    longPress?.invoke()
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            } else {
                Modifier
            },
        )
        .then(
            if (volumeEnabled && volume != null) {
                Modifier.pointerInput(volume) {
                    detectVerticalDragGestures(
                        onDragStart = { volume.begin() },
                        onDragEnd = { volume.end() },
                        onDragCancel = { volume.end() },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            volume.adjust(-dy / rangePx)
                        },
                    )
                }
            } else {
                Modifier
            },
        )
}

/**
 * The volume level while swiping: a slim glassy capsule that fills from the bottom,
 * with the percentage on top and a speaker icon below. Fades out shortly after the
 * finger lifts.
 */
@Composable
internal fun BoxScope.VolumeIndicator(volume: VolumeController) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(volume.changes, volume.active) {
        if (volume.changes == 0) return@LaunchedEffect
        shown = true
        if (!volume.active) {
            delay(900)
            shown = false
        }
    }
    val fill by animateFloatAsState(volume.level, tween(120), label = "volumeFill")
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(150)) + slideInHorizontally(tween(200)) { it / 2 },
        exit = fadeOut(tween(300)) + slideOutHorizontally(tween(300)) { it / 2 },
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .padding(end = 2.dp),
    ) {
        Column(
            Modifier
                .width(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(scheme.surface.copy(alpha = 0.82f))
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("${(volume.level * 100).roundToInt()}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .width(10.dp)
                    .height(150.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(scheme.onSurface.copy(alpha = 0.14f)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fill.coerceIn(0f, 1f))
                        .background(Brush.verticalGradient(listOf(scheme.primary, scheme.primary.copy(alpha = 0.7f)))),
                )
            }
            Spacer(Modifier.height(10.dp))
            Icon(
                when {
                    volume.level <= 0.001f -> Icons.AutoMirrored.Rounded.VolumeOff
                    volume.level < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                },
                contentDescription = t("Volume"),
                tint = scheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * The double-tap skip: a soft arc on the tapped side with the skip icon and how far
 * it went ("10 seconds", adding up on repeated taps).
 */
@Composable
internal fun SeekFeedbackOverlay(feedback: SeekFeedback?, onFinished: () -> Unit) {
    val done by rememberUpdatedState(onFinished)
    // The last skip, kept (not as state) so it stays readable while fading out.
    val last = remember { arrayOfNulls<SeekFeedback>(1) }
    if (feedback != null) last[0] = feedback
    LaunchedEffect(feedback) {
        if (feedback == null) return@LaunchedEffect
        delay(750)
        done()
    }
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(visible = feedback != null, enter = fadeIn(tween(120)), exit = fadeOut(tween(350)), modifier = Modifier.fillMaxSize()) {
        val shown = feedback ?: last[0] ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.height * 0.75f
                val cx = if (shown.forward) size.width + r * 0.42f else -r * 0.42f
                drawCircle(scheme.onSurface.copy(alpha = 0.09f), radius = r, center = Offset(cx, size.height / 2f))
            }
            Column(
                Modifier
                    .align(if (shown.forward) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    if (shown.forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(34.dp),
                )
                Text(
                    t("{0} seconds", shown.seconds),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurface,
                )
            }
        }
    }
}
