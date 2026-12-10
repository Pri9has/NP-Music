package com.resono.player.ui.artwork

import com.resono.player.i18n.t
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.domain.model.AspectPreset
import com.resono.player.domain.model.CropEdit
import com.resono.player.domain.model.Song
import com.resono.player.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

/**
 * Edits a song's cover in the crop editor: crop (free or a fixed shape), straighten,
 * turn, flip and correct perspective; replace it with a gallery image; or restore the
 * original. The result is saved in the app's storage as a separate cover, so the
 * music file and its own artwork are never changed. Cancelling keeps the cover as it was.
 */
@Composable
fun ArtworkEditorScreen(songId: Long, onBack: () -> Unit, pickOnOpen: Boolean = false) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    val versions by container.customArtwork.versions.collectAsStateWithLifecycle()
    val hasCustom = (versions[songId] ?: 0L) > 0L

    var song by remember { mutableStateOf<Song?>(null) }
    var loading by remember { mutableStateOf(true) }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var initialEdit by remember { mutableStateOf<CropEdit?>(null) }
    var replaced by remember { mutableStateOf(false) }
    // True once a new image was picked in this session (it must be saved as the new source).
    var newSource by remember { mutableStateOf(false) }
    var sourceVersion by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(songId) {
        song = container.library.songsByIds(listOf(songId)).firstOrNull()
        container.customArtwork.loadEditSource(songId)?.let { edit ->
            source = edit.bitmap
            replaced = edit.replaced
            initialEdit = edit.edit
        }
        loading = false
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                source = container.customArtwork.loadPickedImage(uri)
                replaced = true
                newSource = true
                initialEdit = null
                sourceVersion++
            } catch (e: Exception) {
                container.events.show(e.message ?: t("That image couldn't be opened"))
            }
        }
    }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    // "Replace image" from the cover's long-press menu opens the gallery straight away (once).
    var pickedOnOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pickOnOpen) {
        if (pickOnOpen && !pickedOnOpen) {
            pickedOnOpen = true
            pick()
        }
    }

    CropEditor(
        source = source,
        sourceKey = sourceVersion,
        loading = loading,
        initialEdit = initialEdit,
        defaultAspect = AspectPreset.SQUARE,
        saving = saving,
        confirmAlwaysEnabled = newSource || !hasCustom,
        emptyMessage = t("This song has no artwork to crop.\nPick an image from your gallery."),
        previews = listOf(
            CropPreviewSlot(t("Player"), 84.dp, 9.dp),
            CropPreviewSlot(t("Mini player"), 44.dp, 8.dp),
            CropPreviewSlot(t("Lists"), 48.dp, 10.dp),
        ),
        menu = buildList {
            add(CropMenuAction(t("Replace image"), Icons.Rounded.PhotoLibrary) { pick() })
            if (hasCustom) add(CropMenuAction(t("Restore original"), Icons.Rounded.Restore) { confirmRestore = true })
        },
        onPickImage = { pick() },
        onCancel = { changed -> if (changed || newSource) confirmDiscard = true else onBack() },
        onConfirm = { edit ->
            val s = song
            val bitmap = source
            if (s != null && bitmap != null && !saving) {
                saving = true
                scope.launch {
                    try {
                        container.customArtwork.saveEdited(s, bitmap, edit, replacement = replaced, newSource = newSource)
                        container.events.show(t("Cover saved"))
                        onBack()
                    } catch (e: Exception) {
                        saving = false
                        container.events.show(e.message ?: t("Couldn't save the cover"))
                    }
                }
            }
        },
    )

    if (confirmRestore) {
        ConfirmDialog(
            title = t("Restore original artwork?"),
            message = t("Your custom cover for this song is removed and the song's own artwork is shown again."),
            confirmLabel = t("Restore"),
            onDismiss = { confirmRestore = false },
            onConfirm = {
                confirmRestore = false
                scope.launch {
                    container.customArtwork.restoreOriginal(songId)
                    container.events.show(t("Original artwork restored"))
                    onBack()
                }
            },
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = t("Discard changes?"),
            message = t("Your cover changes haven't been saved. The current cover stays as it is."),
            confirmLabel = t("Discard"),
            onDismiss = { confirmDiscard = false },
            onConfirm = {
                confirmDiscard = false
                onBack()
            },
        )
    }
}
