package com.resono.player.playback

import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import com.resono.player.domain.model.NotificationButton
import com.resono.player.i18n.t

/**
 * The extra buttons in the playback notification and lock-screen controls (Settings › General ›
 * Notifications): favourite, shuffle and repeat, each showing its current state.
 */
@UnstableApi
internal object NotificationButtons {
    const val FAVOURITE = "com.resono.player.action.FAVOURITE"
    const val SHUFFLE = "com.resono.player.action.SHUFFLE"
    const val REPEAT = "com.resono.player.action.REPEAT"

    val commands: List<SessionCommand> = listOf(FAVOURITE, SHUFFLE, REPEAT).map { SessionCommand(it, Bundle.EMPTY) }

    fun layout(chosen: Set<NotificationButton>, favourite: Boolean, shuffle: Boolean, repeatMode: Int): List<CommandButton> =
        NotificationButton.entries.filter { it in chosen }.take(NotificationButton.MAX).map { button ->
            when (button) {
                NotificationButton.FAVOURITE -> CommandButton.Builder(if (favourite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                    .setDisplayName(if (favourite) t("Remove from favourites") else t("Add to favourites"))
                    .setSessionCommand(SessionCommand(FAVOURITE, Bundle.EMPTY))
                    .build()
                NotificationButton.SHUFFLE -> CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                    .setDisplayName(if (shuffle) t("Shuffle on") else t("Shuffle off"))
                    .setSessionCommand(SessionCommand(SHUFFLE, Bundle.EMPTY))
                    .build()
                NotificationButton.REPEAT -> CommandButton.Builder(
                    when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
                        Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
                        else -> CommandButton.ICON_REPEAT_OFF
                    },
                )
                    .setDisplayName(
                        when (repeatMode) {
                            Player.REPEAT_MODE_ONE -> t("Repeat one")
                            Player.REPEAT_MODE_ALL -> t("Repeat all")
                            else -> t("Repeat off")
                        },
                    )
                    .setSessionCommand(SessionCommand(REPEAT, Bundle.EMPTY))
                    .build()
            }
        }
}
