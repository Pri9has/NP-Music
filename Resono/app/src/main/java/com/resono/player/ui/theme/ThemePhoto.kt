package com.resono.player.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.resono.player.domain.model.AppSettings
import com.resono.player.domain.model.ThemeStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The photo theme's picture: a downsized copy of the image the user picked, kept in the app's
 * own storage (the gallery original can be moved or deleted), plus a blurred version for the
 * background behind every screen.
 */
object ThemePhoto {
    private const val MAX_SIDE = 1440
    private const val BLUR_WIDTH = 240

    fun file(context: Context): File = File(context.filesDir, "theme/photo.jpg")

    fun exists(context: Context): Boolean = file(context).isFile

    /** Copies the picture at [uri] into the app; returns the accent colour picked from it, or null. */
    fun save(context: Context, uri: Uri): Long? {
        val resolver = context.contentResolver
        // Measure first (decoding bounds returns no bitmap, only the size).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val sized = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else {
            decoded
        }
        // Phone cameras store pictures sideways and note the turn in EXIF; apply it.
        val degrees = runCatching {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
        val bitmap = if (degrees != 0) {
            Bitmap.createBitmap(sized, 0, 0, sized.width, sized.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        } else {
            sized
        }
        val target = file(context)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "photo.tmp")
        temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return accentFrom(bitmap)
    }

    /** A lively colour from the photo, made light enough to read on the dark, dimmed background. */
    internal fun accentFrom(bitmap: Bitmap): Long {
        val palette = Palette.from(bitmap).maximumColorCount(16).generate()
        val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch
        val rgb = swatch?.rgb ?: return 0xFFF5B544
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(rgb, hsl)
        hsl[1] = hsl[1].coerceAtLeast(0.45f)
        hsl[2] = hsl[2].coerceIn(0.58f, 0.78f)
        return ColorUtils.HSLToColor(hsl).toLong() and 0xFFFFFFFFL
    }

    /** The background picture: sharp when [blur] is near 0, otherwise a small blurred copy (drawn scaled up). */
    fun load(context: Context, blur: Float): Bitmap? {
        val f = file(context)
        if (!f.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (blur < 0.02f) return BitmapFactory.decodeFile(f.path)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= BLUR_WIDTH * 2) sample *= 2
        val small = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val width = BLUR_WIDTH
        val height = (small.height * width.toFloat() / small.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(small, width, height, true).copy(Bitmap.Config.ARGB_8888, true)
        boxBlur(scaled, (1 + blur * 11).toInt())
        return scaled
    }

    /** Thumbnail for the theme swatch in Settings. */
    fun thumbnail(context: Context): Bitmap? {
        val f = file(context)
        if (!f.isFile) return null
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 })
    }

    /** Three box-blur passes in each direction: close to a Gaussian, and fast on a small bitmap. */
    private fun boxBlur(bitmap: Bitmap, radius: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(px.size)
        repeat(3) {
            blurPass(px, tmp, w, h, radius, horizontal = true)
            blurPass(tmp, px, w, h, radius, horizontal = false)
        }
        bitmap.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val window = 2 * r + 1
        for (line in 0 until lines) {
            var sr = 0
            var sg = 0
            var sb = 0
            fun at(i: Int): Int {
                val c = i.coerceIn(0, len - 1)
                return if (horizontal) src[line * w + c] else src[c * w + line]
            }
            for (i in -r..r) {
                val p = at(i)
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (i in 0 until len) {
                val out = (0xFF shl 24) or ((sr / window) shl 16) or ((sg / window) shl 8) or (sb / window)
                if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
                val add = at(i + r + 1)
                val sub = at(i - r)
                sr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
    }
}

/** Draws the photo theme's picture, dimmed, behind the app. Nothing for the other themes. */
@Composable
fun PhotoBackdrop(settings: AppSettings) {
    if (settings.theme != ThemeStyle.PHOTO) return
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, settings.photoVersion, settings.photoBlur) {
        value = withContext(Dispatchers.Default) { runCatching { ThemePhoto.load(context, settings.photoBlur)?.asImageBitmap() }.getOrNull() }
    }
    // A dark base shows while the photo loads, or if its file is gone (say, after a restore).
    Box(Modifier.fillMaxSize().background(Color(0xFF0E0E12))) {
        picture?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.photoDim)))
    }
}
