package com.resono.player.ui.artwork

import com.resono.player.i18n.t
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RotateLeft
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resono.player.data.artwork.CropRenderer
import com.resono.player.domain.model.AspectPreset
import com.resono.player.domain.model.CropEdit
import com.resono.player.domain.model.CropGeometry
import com.resono.player.domain.model.CropHandle
import com.resono.player.domain.model.Homography
import com.resono.player.domain.model.Pt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import com.resono.player.domain.model.Box as CropBox

/** One line in the editor's ⋮ menu (replace image, restore original, remove cover…). */
class CropMenuAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** A place the result will appear, for the preview: a label and the shape there. */
class CropPreviewSlot(val label: String, val side: Dp, val corner: Dp)

private enum class EditorTab(val label: String) { CROP("CROP"), ROTATE("ROTATE"), PERSPECTIVE("PERSPECTIVE") }

/** Neutral dark backdrop behind the photo, as in photo editors, whatever the app theme. */
private val CanvasColor = Color(0xFF17171A)

/**
 * The cover crop editor. Drag inside the box to move it, drag its corners or edges
 * to resize it (free or with a fixed shape), straighten with the ruler, turn and
 * flip, and correct perspective. The picture glides to keep the box centred and
 * large after each change. ✓ hands the finished [CropEdit] to [onConfirm]; ✕ (or
 * Back) asks [onCancel], with whether anything changed, so nothing is saved.
 *
 * [sourceKey] identifies the picture; when it changes (a new image was picked) the
 * edit starts over from [initialEdit] or the [defaultAspect] box.
 */
@Composable
fun CropEditor(
    source: Bitmap?,
    sourceKey: Any,
    loading: Boolean,
    initialEdit: CropEdit?,
    defaultAspect: AspectPreset,
    saving: Boolean,
    confirmAlwaysEnabled: Boolean,
    emptyMessage: String,
    previews: List<CropPreviewSlot>,
    menu: List<CropMenuAction>,
    onPickImage: (() -> Unit)?,
    onCancel: (changed: Boolean) -> Unit,
    onConfirm: (CropEdit) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var edit by remember(sourceKey) { mutableStateOf<CropEdit?>(null) }
    var changed by remember(sourceKey) { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(EditorTab.CROP) }
    var preview by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    // The crop box when a ruler drag began: straightening and perspective fit this box
    // to the picture on every step, so turning back restores it.
    var adjustBase by remember { mutableStateOf<CropBox?>(null) }

    LaunchedEffect(sourceKey, source) {
        val b = source ?: return@LaunchedEffect
        if (edit != null) return@LaunchedEffect
        val start = initialEdit ?: CropGeometry.initialEdit(b.width, b.height, defaultAspect)
        val quad = CropGeometry.quad(b.width, b.height, start)
        edit = start.copy(crop = CropGeometry.fitInside(start.crop, quad))
    }

    fun update(next: CropEdit) {
        edit = next
        changed = true
    }

    BackHandler(enabled = preview) { preview = false }
    BackHandler(enabled = !preview && !saving) { onCancel(changed) }

    Box(Modifier.fillMaxSize().background(scheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Top bar: cancel · quick turn · output size · preview · more · confirm.
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onCancel(changed) }, enabled = !saving) {
                    Icon(Icons.Rounded.Close, contentDescription = t("Cancel"))
                }
                Spacer(Modifier.weight(1f))
                val current = edit
                val bitmap = source
                if (current != null && bitmap != null) {
                    IconButton(onClick = { update(turned(current, bitmap, clockwise = true)) }) {
                        Icon(Icons.Rounded.RotateRight, contentDescription = t("Turn 90 degrees"))
                    }
                    val (w, h) = CropGeometry.outputSize(current.crop, bitmap.width, bitmap.height)
                    Text("$w × $h", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { preview = true }, enabled = edit != null) {
                    Icon(Icons.Rounded.Visibility, contentDescription = t("Preview"))
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = t("More options")) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        menu.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.label) },
                                leadingIcon = { Icon(item.icon, contentDescription = null) },
                                onClick = { menuOpen = false; item.onClick() },
                            )
                        }
                        if (current != null && bitmap != null) {
                            DropdownMenuItem(
                                text = { Text(t("Reset edits")) },
                                leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    update(CropGeometry.initialEdit(bitmap.width, bitmap.height, defaultAspect))
                                },
                            )
                        }
                    }
                }
                if (saving) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                } else {
                    IconButton(onClick = { edit?.let(onConfirm) }, enabled = edit != null && (changed || confirmAlwaysEnabled)) {
                        Icon(Icons.Rounded.Check, contentDescription = t("Save"), tint = if (edit != null && (changed || confirmAlwaysEnabled)) scheme.primary else scheme.onSurfaceVariant)
                    }
                }
            }

            // The photo with the crop box.
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(CanvasColor),
                contentAlignment = Alignment.Center,
            ) {
                val current = edit
                val bitmap = source
                when {
                    loading -> CircularProgressIndicator()
                    bitmap == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                        Text(emptyMessage, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
                        if (onPickImage != null) {
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = onPickImage) { Text(t("Choose image")) }
                        }
                    }
                    current != null -> CropCanvas(
                        bitmap = bitmap,
                        edit = current,
                        onEdit = ::update,
                    )
                }
            }

            // Tools for the selected tab, then the tabs.
            val current = edit
            val bitmap = source
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                if (current != null && bitmap != null) {
                    when (tab) {
                        EditorTab.CROP -> {
                            StraightenRuler(current, bitmap, adjustBase, { adjustBase = it }, ::update)
                            AspectRow(current.aspect) { preset ->
                                val ratio = CropGeometry.ratioFor(preset, bitmap.width, bitmap.height, current.quarterTurns)
                                val quad = CropGeometry.quad(bitmap.width, bitmap.height, current)
                                val box = if (preset == AspectPreset.FREE) current.crop else CropGeometry.largestBox(quad, ratio)
                                update(current.copy(aspect = preset, crop = box))
                            }
                        }
                        EditorTab.ROTATE -> {
                            StraightenRuler(current, bitmap, adjustBase, { adjustBase = it }, ::update)
                            RotateRow(
                                onTurnLeft = { update(turned(current, bitmap, clockwise = false)) },
                                onTurnRight = { update(turned(current, bitmap, clockwise = true)) },
                                onFlipH = { update(current.copy(flipH = !current.flipH)) },
                                onFlipV = { update(current.copy(flipV = !current.flipV)) },
                            )
                        }
                        EditorTab.PERSPECTIVE -> PerspectiveTools(current, bitmap, adjustBase, { adjustBase = it }, ::update)
                    }
                } else {
                    Spacer(Modifier.height(120.dp))
                }
                Spacer(Modifier.height(8.dp))
                TabBar(tab) { tab = it }
                Spacer(Modifier.height(8.dp))
            }
        }

        // Preview of the result in the places it will appear.
        AnimatedVisibility(visible = preview && edit != null && source != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            val current = edit
            val bitmap = source
            if (current != null && bitmap != null) ResultPreview(bitmap, current, previews) { preview = false }
        }
    }
}

/** Turns the picture a quarter; the crop box turns with it (shaped presets are re-fitted). */
private fun turned(edit: CropEdit, bitmap: Bitmap, clockwise: Boolean): CropEdit {
    val next = edit.copy(
        quarterTurns = (edit.quarterTurns + if (clockwise) 1 else 3) % 4,
        crop = CropGeometry.rotateBox(edit.crop, clockwise),
    )
    val quad = CropGeometry.quad(bitmap.width, bitmap.height, next)
    val keepShape = edit.aspect == AspectPreset.FREE || edit.aspect == AspectPreset.ORIGINAL || edit.aspect == AspectPreset.SQUARE
    val crop = if (keepShape) {
        CropGeometry.fitInside(next.crop, quad)
    } else {
        CropGeometry.largestBox(quad, CropGeometry.ratioFor(edit.aspect, bitmap.width, bitmap.height, next.quarterTurns))
    }
    return next.copy(crop = crop)
}

/** Where the unit-space picture sits on screen: screen = unit × scale + offset. */
private data class ViewFit(val scale: Float, val offsetX: Float, val offsetY: Float)

private fun fitFor(box: CropBox, width: Float, height: Float, padding: Float): ViewFit {
    val scale = min((width - 2 * padding) / box.width.toFloat(), (height - 2 * padding) / box.height.toFloat()).coerceAtLeast(0.01f)
    return ViewFit(scale, width / 2f - box.centerX.toFloat() * scale, height / 2f - box.centerY.toFloat() * scale)
}

/**
 * The photo (drawn through the same transform the saved image uses) under a dimmed
 * surround, the crop frame with its 3×3 grid (finer while dragging), and the corner
 * and edge handles.
 */
@Composable
private fun CropCanvas(bitmap: Bitmap, edit: CropEdit, onEdit: (CropEdit) -> Unit) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val currentEdit by rememberUpdatedState(edit)
    val emit by rememberUpdatedState(onEdit)
    var dragging by remember { mutableStateOf(false) }
    // While a handle is held the view stays still, so the handle follows the finger;
    // afterwards the picture glides to centre the new box.
    var frozenBox by remember { mutableStateOf<CropBox?>(null) }
    val transform = remember(bitmap, edit.quarterTurns, edit.straighten, edit.flipH, edit.flipV, edit.perspectiveV, edit.perspectiveH) {
        CropGeometry.transform(bitmap.width, bitmap.height, edit)
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val matrix = remember { Matrix() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val pad = with(density) { 28.dp.toPx() }
        val target = fitFor(frozenBox ?: edit.crop, w, h, pad)
        val spec = tween<Float>(320)
        val scale by animateFloatAsState(target.scale, spec, label = "viewScale")
        val ox by animateFloatAsState(target.offsetX, spec, label = "viewX")
        val oy by animateFloatAsState(target.offsetY, spec, label = "viewY")
        val view = ViewFit(scale, ox, oy)
        val viewNow by rememberUpdatedState(view)

        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = t("Crop area. Drag inside to move, drag the corners or edges to resize.") }
                .pointerInput(bitmap) {
                    val touch = 26.dp.toPx().toDouble()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val v = viewNow
                        val start = currentEdit
                        val box = CropBox(
                            start.crop.left * v.scale + v.offsetX, start.crop.top * v.scale + v.offsetY,
                            start.crop.right * v.scale + v.offsetX, start.crop.bottom * v.scale + v.offsetY,
                        )
                        val handle = CropGeometry.handleAt(box, Pt(down.position.x.toDouble(), down.position.y.toDouble()), touch)
                            ?: return@awaitEachGesture
                        down.consume()
                        frozenBox = start.crop
                        dragging = true
                        if (handle != CropHandle.MOVE) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val ratio = CropGeometry.ratioFor(start.aspect, bitmap.width, bitmap.height, start.quarterTurns)
                        val startQuad = CropGeometry.quad(bitmap.width, bitmap.height, start)
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            val dx = (c.position.x - down.position.x) / v.scale
                            val dy = (c.position.y - down.position.y) / v.scale
                            val crop = CropGeometry.resize(start.crop, handle, dx.toDouble(), dy.toDouble(), ratio, startQuad)
                            emit(currentEdit.copy(crop = crop))
                            c.consume()
                        }
                        dragging = false
                        frozenBox = null
                    }
                },
        ) {
            matrix.setValues(Homography.translate(view.offsetX.toDouble(), view.offsetY.toDouble()).after(Homography.scale(view.scale.toDouble())).after(transform).toFloatArray())
            drawIntoCanvas { it.nativeCanvas.drawBitmap(bitmap, matrix, paint) }
            val c = edit.crop
            val left = (c.left * view.scale + view.offsetX).toFloat()
            val top = (c.top * view.scale + view.offsetY).toFloat()
            val right = (c.right * view.scale + view.offsetX).toFloat()
            val bottom = (c.bottom * view.scale + view.offsetY).toFloat()
            drawCropOverlay(left, top, right, bottom, dragging)
        }
    }
}

private fun DrawScope.drawCropOverlay(left: Float, top: Float, right: Float, bottom: Float, dragging: Boolean) {
    // Dim everything outside the box.
    val hole = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
        addRect(androidx.compose.ui.geometry.Rect(left, top, right, bottom))
    }
    drawPath(hole, Color.Black.copy(alpha = 0.62f))
    val bw = right - left
    val bh = bottom - top
    // Finer lines while adjusting, as in photo editors; the 3×3 grid always.
    if (dragging) {
        val fine = Color.White.copy(alpha = 0.22f)
        for (i in 1..5) {
            if (i % 2 == 0) continue
            val x = left + bw * i / 6f
            val y = top + bh * i / 6f
            drawLine(fine, Offset(x, top), Offset(x, bottom), strokeWidth = 0.8.dp.toPx())
            drawLine(fine, Offset(left, y), Offset(right, y), strokeWidth = 0.8.dp.toPx())
        }
    }
    val grid = Color.White.copy(alpha = 0.5f)
    for (i in 1..2) {
        val x = left + bw * i / 3f
        val y = top + bh * i / 3f
        drawLine(grid, Offset(x, top), Offset(x, bottom), strokeWidth = 1.dp.toPx())
        drawLine(grid, Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
    }
    drawRect(Color.White.copy(alpha = 0.9f), Offset(left, top), Size(bw, bh), style = Stroke(1.2.dp.toPx()))
    // Corner brackets and edge bars, drawn just outside the frame.
    val s = 3.5.dp.toPx()
    val arm = min(22.dp.toPx(), min(bw, bh) / 3f)
    val o = s / 2f
    val white = Color.White
    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(white, Offset(x - dx * o, y - dy * o), Offset(x + dx * arm, y - dy * o), strokeWidth = s, cap = StrokeCap.Square)
        drawLine(white, Offset(x - dx * o, y - dy * o), Offset(x - dx * o, y + dy * arm), strokeWidth = s, cap = StrokeCap.Square)
    }
    corner(left, top, 1f, 1f)
    corner(right, top, -1f, 1f)
    corner(right, bottom, -1f, -1f)
    corner(left, bottom, 1f, -1f)
    val bar = min(26.dp.toPx(), min(bw, bh) / 3f) / 2f
    val cx = (left + right) / 2f
    val cy = (top + bottom) / 2f
    drawLine(white, Offset(cx - bar, top - o), Offset(cx + bar, top - o), strokeWidth = s, cap = StrokeCap.Round)
    drawLine(white, Offset(cx - bar, bottom + o), Offset(cx + bar, bottom + o), strokeWidth = s, cap = StrokeCap.Round)
    drawLine(white, Offset(left - o, cy - bar), Offset(left - o, cy + bar), strokeWidth = s, cap = StrokeCap.Round)
    drawLine(white, Offset(right + o, cy - bar), Offset(right + o, cy + bar), strokeWidth = s, cap = StrokeCap.Round)
}

/** Straighten: the fine-rotation ruler, −45° to 45°. */
@Composable
private fun StraightenRuler(
    edit: CropEdit,
    bitmap: Bitmap,
    base: CropBox?,
    setBase: (CropBox?) -> Unit,
    onEdit: (CropEdit) -> Unit,
) {
    Ruler(
        value = edit.straighten.toFloat(),
        range = -CropGeometry.MAX_STRAIGHTEN.toFloat()..CropGeometry.MAX_STRAIGHTEN.toFloat(),
        suffix = "°",
        label = t("Straighten"),
        onDragStart = { setBase(edit.crop) },
        onDragEnd = { setBase(null) },
        onChange = { v ->
            val next = edit.copy(straighten = v.toDouble())
            val quad = CropGeometry.quad(bitmap.width, bitmap.height, next)
            onEdit(next.copy(crop = CropGeometry.fitInside(base ?: edit.crop, quad)))
        },
    )
}

/** Perspective: vertical or horizontal keystone correction, −30 to 30. */
@Composable
private fun PerspectiveTools(
    edit: CropEdit,
    bitmap: Bitmap,
    base: CropBox?,
    setBase: (CropBox?) -> Unit,
    onEdit: (CropEdit) -> Unit,
) {
    var vertical by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth()) {
        Ruler(
            value = ((if (vertical) edit.perspectiveV else edit.perspectiveH) * 30).toFloat(),
            range = -30f..30f,
            suffix = "",
            label = if (vertical) t("Vertical") else t("Horizontal"),
            onDragStart = { setBase(edit.crop) },
            onDragEnd = { setBase(null) },
            onChange = { v ->
                val amount = (v / 30f).toDouble()
                val next = if (vertical) edit.copy(perspectiveV = amount) else edit.copy(perspectiveH = amount)
                val quad = CropGeometry.quad(bitmap.width, bitmap.height, next)
                onEdit(next.copy(crop = CropGeometry.fitInside(base ?: edit.crop, quad)))
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            ToolChip(t("Vertical"), selected = vertical, icon = null) { vertical = true }
            ToolChip(t("Horizontal"), selected = !vertical, icon = null) { vertical = false }
        }
    }
}

/**
 * A horizontal ruler with ticks every unit and numbers every 10; the value sits under
 * the fixed centre mark. Drag to change it, double-tap to return to 0.
 */
@Composable
private fun Ruler(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    label: String,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onChange: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val start by rememberUpdatedState(onDragStart)
    val end by rememberUpdatedState(onDragEnd)
    val labelStyle = TextStyle(fontSize = 11.sp, color = scheme.onSurfaceVariant)
    val shown = if (abs(value) < 0.05f) "0" else String.format(java.util.Locale.US, "%.1f", value).removeSuffix(".0")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$label  $shown$suffix", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .semantics { contentDescription = t("{0} ruler", label) }
                .pointerInput(range) {
                    detectTapGestures(onDoubleTap = {
                        start()
                        change(0f)
                        end()
                    })
                }
                .pointerInput(range) {
                    val step = 9.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var startValue = current
                        var started = false
                        var lastTick = floor(current / 5f)
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            val dx = c.position.x - down.position.x
                            if (!started && abs(dx) > viewConfiguration.touchSlop) {
                                started = true
                                startValue = current
                                start()
                            }
                            if (started) {
                                val next = (startValue - (dx - viewConfiguration.touchSlop * kotlin.math.sign(dx)) / step)
                                    .coerceIn(range.start, range.endInclusive)
                                val tick = floor(next / 5f)
                                if (tick != lastTick) {
                                    lastTick = tick
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change(next)
                                c.consume()
                            }
                        }
                        if (started) end()
                    }
                },
        ) {
            val step = 9.dp.toPx()
            val cx = size.width / 2f
            val baseY = size.height - 6.dp.toPx()
            val first = range.start.toInt()
            val last = range.endInclusive.toInt()
            for (u in first..last) {
                val x = cx + (u - value) * step
                if (x < -step || x > size.width + step) continue
                val major = u % 10 == 0
                val tickH = if (major) 16.dp.toPx() else 9.dp.toPx()
                drawLine(
                    scheme.onSurface.copy(alpha = if (major) 0.75f else 0.35f),
                    Offset(x, baseY - tickH),
                    Offset(x, baseY),
                    strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
                )
                if (major) {
                    val layout = measurer.measure(u.toString(), labelStyle)
                    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, 0f))
                }
            }
            // The fixed centre mark in the accent colour.
            drawLine(scheme.primary, Offset(cx, baseY - 24.dp.toPx()), Offset(cx, baseY + 2.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun AspectRow(selected: AspectPreset, onSelect: (AspectPreset) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AspectPreset.entries.forEach { preset ->
            val isSelected = preset == selected
            val scheme = MaterialTheme.colorScheme
            Column(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) scheme.onSurface.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onSelect(preset) }
                    .widthIn(min = 58.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val tint = if (isSelected) scheme.primary else scheme.onSurface
                when (preset) {
                    AspectPreset.FREE -> Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                    AspectPreset.ORIGINAL -> Icon(Icons.Rounded.Image, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                    else -> RatioGlyph(preset.ratio ?: 1.0, tint)
                }
                Spacer(Modifier.height(4.dp))
                Text(t(preset.label), style = MaterialTheme.typography.labelSmall, color = tint)
            }
        }
    }
}

@Composable
private fun RatioGlyph(ratio: Double, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val maxSide = size.minDimension * 0.86f
        val w = if (ratio >= 1) maxSide else (maxSide * ratio).toFloat()
        val h = if (ratio >= 1) (maxSide / ratio).toFloat() else maxSide
        drawRoundRect(
            color,
            topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f),
            size = Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
            style = Stroke(1.8.dp.toPx()),
        )
    }
}

@Composable
private fun RotateRow(onTurnLeft: () -> Unit, onTurnRight: () -> Unit, onFlipH: () -> Unit, onFlipV: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        ToolButton(t("Turn left"), Icons.Rounded.RotateLeft, 0f, onTurnLeft)
        ToolButton(t("Turn right"), Icons.Rounded.RotateRight, 0f, onTurnRight)
        ToolButton(t("Flip across"), Icons.Rounded.Flip, 0f, onFlipH)
        ToolButton(t("Flip down"), Icons.Rounded.Flip, 90f, onFlipV)
    }
}

@Composable
private fun ToolButton(label: String, icon: ImageVector, iconRotation: Float, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp).rotate(iconRotation))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ToolChip(label: String, selected: Boolean, icon: ImageVector?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primary.copy(alpha = 0.16f) else scheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.primary else scheme.onSurface)
    }
}

/** CROP · ROTATE · PERSPECTIVE, as a pill-shaped switcher. */
@Composable
private fun TabBar(selected: EditorTab, onSelect: (EditorTab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, scheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(5.dp),
    ) {
        EditorTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) scheme.onSurface.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    t(tab.label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The finished image, rendered exactly as it will be saved, plus how it looks where it appears. */
@Composable
private fun ResultPreview(bitmap: Bitmap, edit: CropEdit, slots: List<CropPreviewSlot>, onClose: () -> Unit) {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(bitmap, edit) {
        image = withContext(Dispatchers.Default) { CropRenderer.render(bitmap, edit, 900).asImageBitmap() }
    }
    val (ow, oh) = CropGeometry.outputSize(edit.crop, bitmap.width, bitmap.height)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.94f))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(t("Preview"), style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text("$ow × $oh", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.height(16.dp))
            val img = image
            val ratio = (edit.crop.width / edit.crop.height).toFloat()
            Box(
                Modifier
                    .widthIn(max = 300.dp)
                    .heightIn(max = 300.dp)
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center,
            ) {
                if (img == null) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = Color.White)
                } else {
                    Image(img, contentDescription = t("Result"), modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
            }
            if (img != null && slots.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Bottom) {
                    slots.forEach { slot ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .size(slot.side)
                                    .clip(RoundedCornerShape(slot.corner))
                                    .background(Color(0xFF2A2A30)),
                            ) {
                                // Covers are shown whole in the app (fitted, never stretched).
                                Image(img, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(slot.label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            OutlinedButton(onClick = onClose) { Text(t("Back to editing"), color = Color.White) }
            TextButton(onClick = onClose) { Text(t("Tap anywhere to close"), color = Color.White.copy(alpha = 0.6f)) }
        }
    }
}
