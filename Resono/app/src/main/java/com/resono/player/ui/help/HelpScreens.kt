package com.resono.player.ui.help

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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resono.player.appContainer
import com.resono.player.help.Forms
import com.resono.player.help.HelpPage
import com.resono.player.i18n.t

/** The rating dialog and the help pages, over whatever screen is open. */
@Composable
fun AppDialogsHost() {
    val help = LocalContext.current.appContainer.help
    val rating by help.rating.collectAsStateWithLifecycle()
    val page by help.page.collectAsStateWithLifecycle()
    val ratedStars by help.ratedStars.collectAsStateWithLifecycle()
    val feedbackSent by help.feedbackSent.collectAsStateWithLifecycle()
    if (rating) {
        RatingDialog(
            ratedStars = ratedStars,
            feedbackSent = feedbackSent,
            onLater = { help.closeRating() },
            onSubmit = { help.submitRating(it) },
            onDone = {
                help.closeRating()
                help.refresh()
            },
            onFeedback = {
                help.closeRating()
                help.refresh()
                help.open(HelpPage.FEEDBACK)
            },
        )
    }
    when (page) {
        HelpPage.FEEDBACK -> FeedbackScreen(
            alreadySent = feedbackSent,
            onClose = help::close,
            onSend = { message, email -> help.sendFeedback(message, email) },
        )
        HelpPage.FAQ -> FaqScreen(onClose = help::close, onFeedback = { help.open(HelpPage.FEEDBACK) })
        HelpPage.PRIVACY -> LegalScreen(t("Privacy Policy"), privacySections(), PRIVACY_URL, onClose = help::close)
        HelpPage.TERMS -> LegalScreen(t("Terms of use"), termsSections(), TERMS_URL, onClose = help::close)
        null -> Unit
    }
}

private const val PRIVACY_URL = "https://github.com/Pri9has/NP-Music/blob/main/PRIVACY.md"
private const val TERMS_URL = "https://github.com/Pri9has/NP-Music/blob/main/TERMS.md"
private val labels = listOf("Tap a star", "Not for me", "Could be better", "It's okay", "Really good", "Love it!")

@Composable
private fun RatingDialog(
    ratedStars: Int,
    feedbackSent: Boolean,
    onLater: () -> Unit,
    onSubmit: (Int) -> Unit,
    onDone: () -> Unit,
    onFeedback: () -> Unit,
) {
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        RatingPanel(ratedStars, feedbackSent, onLater, onSubmit, onDone, onFeedback, Modifier.padding(horizontal = 20.dp).widthIn(max = 420.dp))
    }
}

/** The rating card on Home: the same panel as the dialog, shown when it's time to ask. */
@Composable
fun RatingHomeCard(modifier: Modifier = Modifier) {
    val help = LocalContext.current.appContainer.help
    val show by help.homeCard.collectAsStateWithLifecycle()
    val ratedStars by help.ratedStars.collectAsStateWithLifecycle()
    val feedbackSent by help.feedbackSent.collectAsStateWithLifecycle()
    AnimatedVisibility(visible = show, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        RatingPanel(
            ratedStars = ratedStars,
            feedbackSent = feedbackSent,
            onLater = help::snoozeCard,
            onSubmit = help::submitRating,
            onDone = help::closeCard,
            onFeedback = {
                help.closeCard()
                help.open(HelpPage.FEEDBACK)
            },
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/**
 * Stars, Not now and Submit, then a thank-you (with a way to send feedback after a low rating).
 * One rating per version: once given, the thank-you with the chosen stars is all it shows.
 */
@Composable
private fun RatingPanel(
    ratedStars: Int,
    feedbackSent: Boolean,
    onLater: () -> Unit,
    onSubmit: (Int) -> Unit,
    onDone: () -> Unit,
    onFeedback: () -> Unit,
    modifier: Modifier,
) {
    var picked by rememberSaveable { mutableIntStateOf(0) }
    // Rated just now (rather than earlier in this version).
    var justSent by rememberSaveable { mutableStateOf(false) }
    val sent = ratedStars > 0
    val stars = if (sent) ratedStars else picked
    val scheme = MaterialTheme.colorScheme
    run {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
        ) {
            if (!sent) {
                Column {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.16f), Color.Transparent)))
                            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(28.dp)) }
                        Spacer(Modifier.height(16.dp))
                        Text(t("Enjoying N Music?"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            t("Tap a star to rate it. It only takes a second."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (n in 1..5) {
                                IconButton(onClick = { picked = n }, modifier = Modifier.size(52.dp)) {
                                    Icon(
                                        if (n <= stars) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = if (n == 1) t("1 star") else t("{0} stars", n),
                                        tint = if (n <= stars) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(40.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            t(labels[stars]),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (stars > 0) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 20.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = onLater, modifier = Modifier.weight(1f).height(48.dp)) { Text(t("Not now")) }
                            Button(
                                onClick = {
                                    justSent = true
                                    onSubmit(stars)
                                },
                                enabled = stars > 0,
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text(t("Submit")) }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            t("Only your stars are sent. No name, email or account."),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    DoneBadge()
                    Spacer(Modifier.height(14.dp))
                    Text(t("Thanks for rating!"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    // The stars that were given, as they looked when picked.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .semantics(mergeDescendants = true) {
                                contentDescription = if (stars == 1) t("You gave 1 star") else t("You gave {0} stars", stars)
                            },
                    ) {
                        for (n in 1..5) {
                            Icon(
                                if (n <= stars) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = null,
                                tint = if (n <= stars) scheme.primary else scheme.onSurfaceVariant,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                    Text(t(labels[stars]), style = MaterialTheme.typography.titleSmall, color = scheme.primary, modifier = Modifier.padding(top = 2.dp))
                    Text(
                        if (stars <= 3) t("Sorry it isn't better yet. Tell us what to fix and we'll work on it.") else t("It helps make N Music better."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (!justSent) {
                        Text(
                            t("You've rated version {0}. You can rate again after the next update.", Forms.appVersion.substringBefore(' ')),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    if (stars <= 3 && !feedbackSent) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f).height(48.dp)) { Text(t("Close")) }
                            Button(onClick = onFeedback, modifier = Modifier.weight(1f).height(48.dp)) { Text(t("Send feedback")) }
                        }
                    } else {
                        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(t("Done")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DoneBadge(size: Int = 56) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size((size / 2).dp)) }
}

/** A full-screen page with a back arrow and a title. */
@Composable
internal fun FullScreenPage(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    // Drawn over the app inside its own window (not a dialog window), so the status bar,
    // navigation bar and keyboard insets are known and nothing ends up behind them.
    BackHandler(onBack = onClose)
    val background = MaterialTheme.colorScheme.background.let { if (it.alpha < 0.99f) Color(0xFF0E0E12) else it }
    Surface(Modifier.fillMaxSize(), color = background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back")) }
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp))
            }
            content()
        }
    }
}

@Composable
private fun FeedbackScreen(alreadySent: Boolean, onClose: () -> Unit, onSend: (String, String) -> Unit) {
    var message by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // One message per version: once sent, the thank-you stays until the next update.
    var justSent by rememberSaveable { mutableStateOf(false) }
    val sent = alreadySent
    val scheme = MaterialTheme.colorScheme
    FullScreenPage(t("Send feedback"), onClose) {
        if (!sent) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Text(t("A problem, an idea or anything else. Every message is read."), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it.take(Forms.MAX_MESSAGE) },
                    label = { Text(t("Your message")) },
                    placeholder = { Text(t("What can we improve? Tell us what went wrong or what you'd like to see.")) },
                    supportingText = { Text("${message.length} / ${Forms.MAX_MESSAGE}", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.take(200) },
                    label = { Text(t("Your email (optional)")) },
                    supportingText = { Text(t("Only if you'd like a reply.")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        t("Your app version ({0}) and phone model are added to help fix problems. Nothing else is sent.", Forms.appVersion.substringBefore(' ')),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            Button(
                onClick = {
                    justSent = true
                    onSend(message, email)
                },
                enabled = message.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(52.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Send"))
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                DoneBadge(72)
                Spacer(Modifier.height(20.dp))
                Text(t("Thanks! Message sent."), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    t("It goes straight to the person who makes N Music. No internet? It waits and is sent when you're back online."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (!justSent) {
                    Text(
                        t("You've sent feedback for version {0}. You can write again after the next update.", Forms.appVersion.substringBefore(' ')),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
            }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(52.dp)) { Text(t("Back to music")) }
        }
    }
}

private val faq = listOf(
    "Where does N Music find my music?" to
        "It lists the music Android knows about on your phone and SD card. Files your phone leaves out of its music list (often APE, WavPack and DSD) can be added in Settings › Library › Music folders.",
    "Some songs are missing. What can I do?" to
        "Tap Settings › Library › Rescan library. If the songs are APE, WavPack, DSD or AIFF files, add their folder under Music folders.",
    "Which formats can it play?" to
        "MP3, AAC/M4A, FLAC, ALAC, WAV, AIFF, Ogg Vorbis, Opus, APE, WavPack and DSD (DSF and DFF), on every phone.",
    "How do I get lyrics?" to
        "Open Now Playing and choose a view with lyrics. N Music searches the free LRCLIB database. You can also write lyrics yourself or import an .lrc file.",
    "How do I use the equalizer?" to
        "Open Settings › Playback › Equalizer & effects. Pick a preset or drag the bands, or switch to Parametric for exact control. The compressor and reverb have their own tabs.",
    "What does ReplayGain do?" to
        "It plays every song at about the same loudness, using the ReplayGain values saved in your files by tag editors. Turn it on in Settings › Now Playing.",
    "Music stops when the screen is off." to
        "Some phones close apps in the background to save battery. Open your phone's Settings › Apps › N Music › Battery and choose Unrestricted.",
    "How do I update N Music?" to
        "When a new version is out, N Music shows what's new as you open it. Tap Update, then open the downloaded N-Music.apk. Your playlists and settings are kept.",
    "Why does my phone scan N Music when I install it?" to
        "N Music is installed from outside the Play Store, so Google Play Protect checks it first. This is normal and only takes a moment.",
    "How do I keep my playlists when I change phones?" to
        "Settings › Backup & restore saves a backup file. Restore it on the new phone.",
    "How do I add a widget?" to
        "Settings › General › Add a widget, or long-press your home screen and pick N Music.",
    "Something that isn't music shows up in my library." to
        "Some apps keep recordings or backups as audio files, and Android lists them as music. Tap ⋮ on it and choose Hide song or Hide folder. Settings › Library › Hidden songs brings them back.",
    "How do I turn on crossfade?" to
        "Settings › Now Playing › Crossfade. Choose how many seconds the end of a song overlaps the next one. It works when a song ends by itself; albums played in order stay gapless unless you switch that off.",
    "Can I fix a song's title, artist or cover?" to
        "Yes. Tap ⋮ on the song and choose Edit tags, or Find cover online to pick a cover from the iTunes and Deezer catalogues. The changes are kept in N Music; your music files aren't changed.",
    "How do I delete a song from my phone?" to
        "Tap ⋮ on the song (or in the player) and choose Delete from phone. The file is deleted for good after you confirm; on Android 10 and later Android asks once more.",
    "How do I change the cover's frame or the round design?" to
        "Swipe sideways on the player to open Display mode, or go to Settings › Now Playing. Choose Plain Cover to pick a frame design, or Round Artwork to pick a round design. Tick Show lyrics to see the lyrics below.",
    "Is my music or data sent anywhere?" to
        "No. Your library stays on your phone. Only what you choose to use goes online: lyrics and cover searches, update checks, ratings and feedback. See the Privacy Policy for details.",
)

@Composable
private fun FaqScreen(onClose: () -> Unit, onFeedback: () -> Unit) {
    FullScreenPage(t("FAQ"), onClose) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            faq.forEachIndexed { index, (question, answer) ->
                FaqItem(index, t(question), t(answer))
                HorizontalDivider(Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }
            Text(
                t("Didn't find your answer?"),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 8.dp, top = 24.dp),
            )
            TextButton(onClick = onFeedback, modifier = Modifier.padding(bottom = 24.dp)) { Text(t("Send feedback")) }
        }
    }
}

@Composable
private fun FaqItem(index: Int, question: String, answer: String) {
    var open by rememberSaveable(index) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "faq")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { open = !open }
            .padding(horizontal = 8.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(question, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.rotate(rotation))
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Text(answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private fun privacySections(): List<Pair<String, String>> = listOf(
    "Your music stays on your phone" to
        t("Your library, playlists, favourites, listening history, lyrics and settings are stored only on your phone. There are no accounts, ads or trackers."),
    "What goes online, and only when you use it" to
        t("Lyrics search: the song's title, artist, album and length go to LRCLIB.\n") +
            t("Cover search: the words you search for go to the iTunes and Deezer catalogues.\n") +
        t("Update check: N Music reads the public list of N Music releases on GitHub.\n") +
        t("Rating: only the number of stars you choose goes to a Google Form.\n") +
        t("Feedback: your message, the app version, your phone model and, if you add it, your email go to a Google Form.\n") +
        t("Like any website, these services can see your internet address."),
    "Permissions" to
        t("Music and audio: to find and play your music.\n") +
        t("Notifications: for playback controls and update messages.\n") +
        t("Music folders: N Music reads only the folders you pick."),
    "Questions" to
        t("Use Settings › Help › Send feedback. The full policy is on GitHub."),
)

private fun termsSections(): List<Pair<String, String>> = listOf(
    "Using N Music" to
        t("N Music is free to use on your own devices for listening to your own music."),
    "Ownership" to
        t("N Music is © 2026 Pri9has. All rights reserved. You may not sell N Music, publish it under another name or share changed copies without written permission."),
    "Your music" to
        t("N Music doesn't provide music. You are responsible for having the right to play the files on your phone."),
    "Lyrics" to
        t("Lyrics come from the LRCLIB community or from you. They may contain mistakes and belong to their owners."),
    "Open-source parts" to
        t("N Music includes open-source components, such as FFmpeg (GNU LGPL) and AndroidX Media3 (Apache 2.0), under their own licences. See Settings › About › Open-source licences."),
    "No warranty" to
        t("N Music is provided as it is, without any warranty. Keep a backup of your music and playlists; we can't be responsible for lost data."),
    "Changes" to
        t("These terms may change with new versions of the app. The current terms are always on GitHub."),
)

@Composable
private fun LegalScreen(title: String, sections: List<Pair<String, String>>, url: String, onClose: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    FullScreenPage(title, onClose) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            sections.forEach { (heading, body) ->
                Text(t(heading), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                body.split('\n').forEach { line ->
                    Text(t(line), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            TextButton(onClick = { runCatching { uriHandler.openUri(url) } }, modifier = Modifier.padding(vertical = 16.dp)) {
                Text(t("Read the full text on GitHub"))
            }
        }
    }
}
