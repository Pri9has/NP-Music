package com.resono.player.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * One line of text that slides sideways when it is too long to fit, so a long song
 * title can be read in full. Text that fits stays still. With [scroll] off it is a
 * plain one-line text cut with "…" (used for rows that are not the current song, so
 * a long list does not move all at once).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScrollingText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    scroll: Boolean = true,
) {
    if (!scroll) {
        Text(
            text,
            modifier,
            color = color,
            style = style,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    // A new text starts again from its beginning, after a short pause.
    key(text) {
        Text(
            text,
            modifier.basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1_500,
                velocity = 30.dp,
            ),
            color = color,
            style = style,
            textAlign = textAlign,
            maxLines = 1,
            softWrap = false,
        )
    }
}
