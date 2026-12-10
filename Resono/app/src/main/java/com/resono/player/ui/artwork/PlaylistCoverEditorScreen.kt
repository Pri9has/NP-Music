package com.resono.player.ui.artwork

import com.resono.player.i18n.t
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import com.resono.player.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

/** Where a playlist cover edit starts. */
object PlaylistCoverSourceKind {
    /** Re-crop the current custom cover. */
    const val CURRENT = "current"
    /** Pick a picture from the gallery first. */
    const val GALLERY = "gallery"
    /** Start from a song's artwork in the library. */
    const val SONG = "song"
}

/**
 * Makes a custom cover for a playlist with the crop editor, from a gallery picture,
 * a song's artwork, or the current cover. Saved in the app's storage (it survives
 * restarts); cancelling leaves the playlist's cover as it was.
 */
@Composable
fun PlaylistCoverEditorScreen(playlistId: Long, sourceKind: String, songId: Long, onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val covers = container.playlistCovers
    val scope = rememberCoroutineScope()
    val versions by covers.versions.collectAsStateWithLifecycle()
    val hasCover = (versions[playlistId] ?: 0L) > 0L

    var loading by remember { mutableStateOf(sourceKind != PlaylistCoverSourceKind.GALLERY) }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var initialEdit by remember { mutableStateOf<CropEdit?>(null) }
    var newSource by remember { mutableStateOf(sourceKind != PlaylistCoverSourceKind.CURRENT) }
    var sourceVersion by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(playlistId, sourceKind, songId) {
        when (sourceKind) {
            PlaylistCoverSourceKind.CURRENT -> covers.loadEditSource(playlistId)?.let {
                source = it.bitmap
                initialEdit = it.edit
            }
            PlaylistCoverSourceKind.SONG -> source = container.customArtwork.loadDisplayedArtwork(songId)
        }
        loading = false
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) {
            // Nothing picked and nothing to edit yet: go back to the playlist.
            if (source == null) onBack()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                loading = true
                source = container.customArtwork.loadPickedImage(uri)
                newSource = true
                initialEdit = null
                sourceVersion++
            } catch (e: Exception) {
                container.events.show(e.message ?: t("That image couldn't be opened"))
            } finally {
                loading = false
            }
        }
    }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    var pickedOnOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sourceKind) {
        if (sourceKind == PlaylistCoverSourceKind.GALLERY && !pickedOnOpen) {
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
        confirmAlwaysEnabled = newSource,
        emptyMessage = t("Choose a picture for this playlist's cover."),
        previews = listOf(
            CropPreviewSlot(t("Playlist"), 96.dp, 14.dp),
            CropPreviewSlot(t("Lists"), 52.dp, 12.dp),
        ),
        menu = buildList {
            add(CropMenuAction(t("Choose from gallery"), Icons.Rounded.PhotoLibrary) { pick() })
            if (hasCover) add(CropMenuAction(t("Remove cover"), Icons.Rounded.Delete) { confirmRemove = true })
        },
        onPickImage = { pick() },
        onCancel = { changed -> if (changed || (newSource && source != null)) confirmDiscard = true else onBack() },
        onConfirm = { edit ->
            val bitmap = source
            if (bitmap != null && !saving) {
                saving = true
                scope.launch {
                    try {
                        covers.save(playlistId, bitmap, edit, newSource = newSource)
                        container.events.show(t("Playlist cover saved"))
                        onBack()
                    } catch (e: Exception) {
                        saving = false
                        container.events.show(e.message ?: t("Couldn't save the cover"))
                    }
                }
            }
        },
    )

    if (confirmRemove) {
        ConfirmDialog(
            title = t("Remove playlist cover?"),
            message = t("The playlist shows its default artwork again."),
            confirmLabel = t("Remove"),
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                scope.launch {
                    covers.remove(playlistId)
                    container.events.show(t("Playlist cover removed"))
                    onBack()
                }
            },
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = t("Discard changes?"),
            message = t("The new cover hasn't been saved. The playlist keeps its current cover."),
            confirmLabel = t("Discard"),
            onDismiss = { confirmDiscard = false },
            onConfirm = {
                confirmDiscard = false
                onBack()
            },
        )
    }
}
