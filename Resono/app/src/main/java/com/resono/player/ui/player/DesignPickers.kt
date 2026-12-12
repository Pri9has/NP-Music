package com.resono.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.resono.player.domain.model.FrameStyle
import com.resono.player.domain.model.RoundStyle
import com.resono.player.i18n.t
import kotlin.math.sin

/** Picks the frame design, each shown as a small live preview. */
@Composable
internal fun FrameDesignPicker(selected: FrameStyle, colors: DesignColors, onSelect: (FrameStyle) -> Unit, modifier: Modifier = Modifier) {
    val time = rememberPreviewTime()
    val shown = colors.onDarkPreview()
    val art = remember(shown) { previewArt(shown) }
    DesignRow(t(selected.description), modifier) {
        FrameStyle.entries.forEach { style ->
            DesignCard(t(style.label), selected = style == selected, onClick = { onSelect(style) }) {
                FramedCover(style, 62.dp, time, ZERO_STATE, shown, DesignRoom.NONE, ambient = false, title = "N Music", art = art)
            }
        }
    }
}

/** Picks the round design, each shown as a small live preview. */
@Composable
internal fun RoundDesignPicker(selected: RoundStyle, colors: DesignColors, onSelect: (RoundStyle) -> Unit, modifier: Modifier = Modifier) {
    val time = rememberPreviewTime()
    // A made-up beat, so the previews move as they do with music.
    val beat = remember(time) { derivedStateOf { 0.35f + 0.35f * sin(time.value * 4.2f) } }
    val shown = colors.onDarkPreview()
    val art = remember(shown) { previewArt(shown) }
    DesignRow(t(selected.description), modifier) {
        RoundStyle.entries.forEach { style ->
            DesignCard(t(style.label), selected = style == selected, onClick = { onSelect(style) }) {
                RoundArtwork(style, 62.dp, isPlaying = true, time, beat, null, { 0.3f }, shown, DesignRoom.NONE, art)
            }
        }
    }
}

/** The previews sit on a dark tile, so the parts drawn in the text colour are drawn in white. */
private fun DesignColors.onDarkPreview() = DesignColors(first, second, third, ink = Color.White, accent = accent)

@Composable
private fun DesignRow(description: String, modifier: Modifier, cards: @Composable RowScope.() -> Unit) {
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = cards,
        )
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun DesignCard(label: String, selected: Boolean, onClick: () -> Unit, preview: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .width(92.dp)
            .clip(shape)
            .background(if (selected) scheme.primary.copy(alpha = 0.14f) else scheme.onSurface.copy(alpha = 0.05f))
            .border(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outline.copy(alpha = 0.35f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF15151B)),
            contentAlignment = Alignment.Center,
        ) { preview() }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}
