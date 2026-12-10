package com.resono.player.ui.settings

import com.resono.player.i18n.t
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class Notice(val name: String, val use: String, val licence: String, val link: String)

private val notices = listOf(
    Notice(
        "FFmpeg n6.1.2",
        "Decodes APE, WavPack and ALAC. Built unmodified from source with only those decoders.",
        "GNU LGPL 2.1 or later",
        "https://github.com/FFmpeg/FFmpeg/tree/n6.1.2",
    ),
    Notice(
        "AndroidX Media3",
        "Playback and the FFmpeg decoder module (modified; changes are noted in its files).",
        "Apache License 2.0",
        "https://github.com/androidx/media",
    ),
    Notice(
        "Jetpack Compose, AndroidX, Kotlin, Coil",
        "The interface, storage and images.",
        "Apache License 2.0",
        "https://www.apache.org/licenses/LICENSE-2.0",
    ),
)

/** Settings → About → Open-source licences. */
@Composable
internal fun LicencesRow() {
    var open by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    NavRow(Icons.Rounded.Description, t("Open-source licences"), t("FFmpeg, AndroidX Media3 and more")) { open = true }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(t("Open-source licences")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                notices.forEach { notice ->
                    Text(notice.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(t(notice.use), style = MaterialTheme.typography.bodySmall)
                    Text(t(notice.licence), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { runCatching { uriHandler.openUri(notice.link) } }) { Text(t("Source and licence")) }
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    t("The full list, and how FFmpeg is built, is in THIRD_PARTY_NOTICES.md in the N Music repository."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { runCatching { uriHandler.openUri("https://github.com/Pri9has/NP-Music/blob/main/THIRD_PARTY_NOTICES.md") } }) {
                    Text(t("Open THIRD_PARTY_NOTICES.md"))
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(t("Close")) } },
    )
}
