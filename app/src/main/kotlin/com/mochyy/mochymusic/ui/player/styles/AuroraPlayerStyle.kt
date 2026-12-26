// Aurora: an almost black ground with animated aurora curtains in the cover's colours, the cover and the controls over it; shape from OpenTune AuroraPlayer.kt (GPL-3.0)

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@Composable
internal fun AuroraPlayerStyle(actions: StyleActions, modifier: Modifier, preview: Boolean) {
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val palette = rememberCoverPalette(track.artwork)
    val tones = rememberStyleTones(isDarkSurface = true)
    // the curtains move only while the player is open
    val clock = rememberOpenClock(running = !preview)
    val accent = lerp(palette[0], Color.White, 0.4f)
    StyleFrame(
        preview, modifier, tones,
        background = {
            Box(Modifier.fillMaxSize().background(Color(0xFF05060A)))
            Canvas(Modifier.fillMaxSize()) {
                val t = clock()
                for (i in 0 until 3) {
                    val c = palette[i * 2 % palette.size]
                    val path = Path()
                    val baseY = size.height * (0.18f + 0.2f * i)
                    val amp = size.height * 0.06f
                    path.moveTo(0f, 0f)
                    var x = 0f
                    while (x <= size.width + 24f) {
                        path.lineTo(x, baseY + amp * sin(x / size.width * 6.28f * (1f + i * 0.4f) + t * (0.35f + 0.15f * i) + i))
                        x += 24f
                    }
                    path.lineTo(size.width, 0f)
                    path.close()
                    drawPath(path, Brush.verticalGradient(listOf(Color.Transparent, c.copy(alpha = 0.55f), Color.Transparent), startY = baseY - size.height * 0.3f, endY = baseY + size.height * 0.3f))
                }
            }
        },
    ) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)
        OpenLayout(
            landscape, insets,
            cover = {
                OpenSquare(Modifier.fillMaxSize()) { _ ->
                    OpenCover(carousel, track.artwork, Modifier.fillMaxSize().squareOnly { shadow(20.dp, RoundedCornerShape(20.dp), ambientColor = accent, spotColor = accent).clip(RoundedCornerShape(20.dp)) })
                }
            },
            controls = {
                OpenTitleRow(carousel, track, Color.White, Color.White.copy(alpha = 0.7f), accent, preview)
                Spacer(Modifier.height(6.dp))
                OpenSeekBar(preview)
                Spacer(Modifier.height(8.dp))
                OpenTransport(Color.White, Color.White, Color.Black, CircleShape, accent)
                Spacer(Modifier.height(6.dp))
                OpenExtrasRow(Color.White, actions)
            },
        )
        OpenMenu(menuOpen, setMenuOpen, tones, actions, insets)
    }
}
