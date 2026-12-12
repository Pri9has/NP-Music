package com.resono.player.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.resono.player.domain.model.FrameStyle
import com.resono.player.domain.model.RoundStyle
import org.junit.Rule
import org.junit.Test

/**
 * Renders every Now Playing design to images, for review (run by the check workflow with
 * -Ppreview=true; not part of the normal tests).
 */
class DesignPreviewTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, theme = "android:Theme.Material.NoActionBar")

    private val colors = DesignColors(
        first = Color(0xFF3E8C76),
        second = Color(0xFFD9B66E),
        third = Color(0xFF5B6FA8),
        ink = Color.White,
        accent = Color(0xFFFFB300),
    )

    /** A stand-in cover with a sun, hills and stripes, so turning and cropping show. */
    private val art: ArtSlot = { modifier, shape ->
        Box(modifier.clip(shape)) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF2B5876), Color(0xFFE0A96D))))
                drawCircle(Color(0xFFFFE29A), size.minDimension * 0.16f, Offset(size.width * 0.68f, size.height * 0.36f))
                drawCircle(Color(0xFF203A2E), size.width * 0.55f, Offset(size.width * 0.2f, size.height * 1.15f))
                drawCircle(Color(0xFF2F5640), size.width * 0.5f, Offset(size.width * 0.85f, size.height * 1.2f))
                for (i in 0 until 5) {
                    drawRect(Color.White.copy(alpha = 0.25f), Offset(0f, size.height * (0.1f + i * 0.04f)), androidx.compose.ui.geometry.Size(size.width * 0.3f, 2f))
                }
            }
        }
    }

    private val playerBackground = Brush.verticalGradient(listOf(Color(0xFF008577), Color(0xFF00352F), Color(0xFF000000)))

    @Composable
    private fun Label(text: String) = Text(text, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))

    private fun frames(time: Float) = paparazzi.snapshot("frames_t$time") {
        val t = mutableFloatStateOf(time)
        val beat = mutableFloatStateOf(0.6f)
        Column(
            Modifier
                .fillMaxSize()
                .background(playerBackground)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FrameStyle.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    pair.forEach { style ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(180.dp, 230.dp), contentAlignment = Alignment.Center) {
                                FramedCover(style, 150.dp, t, beat, colors, DesignRoom(15.dp, 30.dp, 30.dp), ambient = false, title = "Meghla Din", art = art)
                            }
                            Label(style.name)
                        }
                    }
                }
            }
        }
    }

    private fun rounds(time: Float) = paparazzi.snapshot("rounds_t$time") {
        val t = mutableFloatStateOf(time)
        val beat = mutableFloatStateOf(0.55f)
        val bands = androidx.compose.runtime.mutableStateOf(floatArrayOf(0.8f, 0.5f, 0.3f, 0.6f, 0.2f))
        Column(
            Modifier
                .fillMaxSize()
                .background(playerBackground)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RoundStyle.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    pair.forEach { style ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(190.dp, 330.dp), contentAlignment = Alignment.Center) {
                                RoundArtwork(style, 170.dp, isPlaying = true, t, beat, bands, { 0.4f }, colors, DesignRoom(10.dp, 20.dp, 20.dp), art)
                            }
                            Label(style.name)
                        }
                    }
                }
            }
        }
    }

    /** The player as on the phone: the area is cut off 24 dp from the sides, like the real one. */
    private fun player(style: FrameStyle, ambient: Boolean) = paparazzi.snapshot("player_${style.name}_ambient$ambient") {
        val t = mutableFloatStateOf(2.2f)
        val beat = mutableFloatStateOf(0.7f)
        Box(
            Modifier
                .fillMaxSize()
                .background(playerBackground),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(520.dp)
                        .clipToBounds(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(12.dp))
                        FramedCover(style, 300.dp, t, beat, colors, DesignRoom(22.dp, 12.dp, 20.dp), ambient = ambient, title = "Meghla Din", art = art)
                        Spacer(Modifier.height(40.dp))
                        Text("♪", color = Color(0xFFF5B544), fontSize = 28.sp)
                    }
                }
            }
        }
    }

    /** The Display Mode panel with Plain Cover chosen and lyrics ticked. */
    @Test
    fun modePanel() = paparazzi.snapshot("mode_panel") {
        androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(primary = Color(0xFF4DD0A1))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF6B2A0E), Color(0xFF1A0E0C))))
                    .padding(horizontal = 24.dp),
            ) {
                ModePanel(
                    selected = com.resono.player.domain.model.NowPlayingMode.COVER_LYRICS,
                    topInset = 40.dp,
                    bottomInset = 0.dp,
                    onSelect = {},
                    background = com.resono.player.domain.model.NowPlayingBackground.DEFAULT,
                    tint = Color(0xFFB5652F),
                    designColors = colors,
                )
            }
        }
    }

    @Test
    fun framesAtStart() = frames(0.4f)

    @Test
    fun framesLater() = frames(3.7f)

    @Test
    fun roundsAtStart() = rounds(0.4f)

    @Test
    fun roundsLater() = rounds(2.9f)

    @Test
    fun playerGlass() = player(FrameStyle.GLASS, ambient = true)

    @Test
    fun playerGlassCustomBackground() = player(FrameStyle.GLASS, ambient = false)

    @Test
    fun playerNeon() = player(FrameStyle.NEON, ambient = false)

    @Test
    fun playerAurora() = player(FrameStyle.AURORA, ambient = false)
}
