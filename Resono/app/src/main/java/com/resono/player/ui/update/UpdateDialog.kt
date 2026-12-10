package com.resono.player.ui.update

import com.resono.player.i18n.t
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.resono.player.BuildConfig
import com.resono.player.update.AppUpdate
import com.resono.player.update.InlineMarkdown
import com.resono.player.update.NoteItem
import com.resono.player.update.NoteKind
import com.resono.player.update.NoteSection
import com.resono.player.update.ReleaseNotes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "A new version is out": the versions, download size and release date, then what's new,
 * improved and fixed (from the release notes), and Update / Update later.
 * Tapping outside does nothing, so the choice is always one of the two buttons; Back means later.
 */
@Composable
fun UpdateDialog(update: AppUpdate, onUpdate: () -> Unit, onLater: () -> Unit) {
    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
                .heightIn(max = maxHeight),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column {
                val scroll = rememberScrollState()
                Header(update)
                ScrollEdge(visible = scroll.canScrollBackward)
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(scroll)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    Notes(update)
                }
                ScrollEdge(visible = scroll.canScrollForward)
                Footer(onUpdate = onUpdate, onLater = onLater)
            }
        }
    }
}

@Composable
private fun Header(update: AppUpdate) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val details = listOfNotNull(
        update.sizeBytes?.let { Formatter.formatShortFileSize(context, it) },
        formatDate(update.publishedAt)?.let { t("Released {0}", it) },
    ).joinToString("  ·  ")

    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.18f), Color.Transparent)))
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.RocketLaunch, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(t("New version available"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            VersionPill(BuildConfig.VERSION_NAME, current = false)
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "to",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(18.dp),
            )
            VersionPill(update.versionLabel, current = true)
        }
        if (details.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(details, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** The installed version (muted) or the new one (filled). */
@Composable
private fun VersionPill(text: String, current: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
        color = if (current) scheme.onPrimary else scheme.onSurfaceVariant,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (current) scheme.primary else scheme.surfaceContainerHighest)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/** A hairline that appears where the notes scroll under the header or the buttons. */
@Composable
private fun ScrollEdge(visible: Boolean) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, label = "edge")
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))
}

@Composable
private fun Notes(update: AppUpdate) {
    val uriHandler = LocalUriHandler.current
    val releases = update.notes.filterNot { it.isEmpty }
    // Small notes open in full; longer ones show one line per change, with details a tap away.
    val detailLines = releases.sumOf { r -> r.sections.sumOf { s -> s.items.sumOf { it.details.size } } }
    val expandAll = detailLines <= 6

    if (releases.isEmpty()) {
        SectionTitle(Icons.Rounded.AutoAwesome, MaterialTheme.colorScheme.primary, t("What's new"))
        Text(
            t("Improvements and bug fixes."),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
    }
    releases.forEachIndexed { index, release ->
        if (releases.size > 1) VersionHeading(release, first = index == 0)
        release.sections.forEach { Section(it, expandAll) }
    }
    TextButton(
        onClick = { runCatching { uriHandler.openUri(update.pageUrl) } },
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Text(t("Full release notes on GitHub"))
    }
}

/** Separates the versions when more than one release came out since the installed one. */
@Composable
private fun VersionHeading(release: ReleaseNotes, first: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = if (first) 12.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            t("Version {0}", release.versionName ?: t("build {0}", release.build)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(12.dp))
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun Section(section: NoteSection, expandAll: Boolean) {
    val (icon, tint) = sectionStyle(section.kind)
    SectionTitle(icon, tint, section.title)
    section.items.forEach { NoteRow(it, tint, expandAll) }
}

@Composable
private fun SectionTitle(icon: ImageVector, tint: Color, title: String) {
    Row(Modifier.padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun NoteRow(item: NoteItem, tint: Color, expandAll: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val hasDetails = item.details.isNotEmpty()
    var expanded by rememberSaveable(item.text) { mutableStateOf(expandAll) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val text = remember(item.text, hasDetails) { styled(item.text, trimColon = hasDetails) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (hasDetails) Modifier.clickable { expanded = !expanded } else Modifier)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Row {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (hasDetails) {
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) t("Hide details") else t("Show details"),
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(20.dp)
                        .rotate(rotation),
                )
            }
        }
        AnimatedVisibility(
            visible = hasDetails && expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.padding(start = 18.dp, top = 4.dp)) {
                item.details.forEach { detail ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Box(
                            Modifier
                                .padding(top = 7.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(scheme.onSurfaceVariant.copy(alpha = 0.6f)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            remember(detail) { styled(detail) },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Footer(onUpdate: () -> Unit, onLater: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                t("The APK downloads in your browser; open it to install. Playlists, lyrics and settings are kept."),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onLater,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text(t("Update later"))
            }
            Button(
                onClick = onUpdate,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Update"))
            }
        }
    }
}

@Composable
private fun sectionStyle(kind: NoteKind): Pair<ImageVector, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        NoteKind.NEW -> Icons.Rounded.AutoAwesome to scheme.primary
        NoteKind.IMPROVED -> Icons.Rounded.Upgrade to scheme.tertiary
        NoteKind.FIXED -> Icons.Rounded.BugReport to scheme.secondary
        NoteKind.OTHER -> Icons.Rounded.Info to scheme.onSurfaceVariant
    }
}

/** Notes markdown as styled text: bold stays bold; a trailing colon before hidden details goes. */
private fun styled(text: String, trimColon: Boolean = false): AnnotatedString = buildAnnotatedString {
    val spans = InlineMarkdown.spans(text)
    spans.forEachIndexed { index, span ->
        var part = span.text
        if (trimColon && index == spans.lastIndex) part = part.trimEnd().removeSuffix(":")
        if (span.bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
    }
}

private fun formatDate(iso: String?): String? = iso?.let {
    runCatching {
        Instant.parse(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }.getOrNull()
}
