// Glass: the cover tinted and shadowed in its own colour, a glass panel under it with title, bar and buttons, the blurred cover behind; shape from OpenTune RedesignedPlayers.kt ModernGlassPlayer (GPL-3.0)

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun GlassPlayerStyle(actions: StyleActions, modifier: Modifier, preview: Boolean) {
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val palette = rememberCoverPalette(track.artwork)
    val tones = rememberStyleTones(isDarkSurface = true)
    StyleFrame(
        preview, modifier, tones,
        background = {
            Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0D)))
            track.artwork?.let {
                AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(60.dp))
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        },
    ) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)
        OpenLayout(
            landscape, insets,
            cover = {
                OpenSquare(Modifier.fillMaxSize()) { _ ->
                    OpenCover(
                        carousel, track.artwork,
                        Modifier.fillMaxSize().squareOnly {
                            shadow(24.dp, RoundedCornerShape(28.dp), ambientColor = palette[0], spotColor = palette[0])
                                .clip(RoundedCornerShape(28.dp))
                        },
                    )
                }
            },
            controls = {
                val panel = RoundedCornerShape(28.dp)
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxWidth()
                        .clip(panel)
                        .background(Color(0xFF131313).copy(alpha = 0.78f))
                        .border(1.dp, Color.White.copy(alpha = 0.05f), panel)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    OpenTitleRow(carousel, track, Color.White, Color.White.copy(alpha = 0.7f), palette[0], preview)
                    OpenSeekBar(preview)
                    androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                    OpenTransport(Color.White, Color.White, Color.Black, CircleShape, palette[0], playSize = 60.dp, modes = false)
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                OpenExtrasRow(Color.White, actions)
            },
        )
        OpenMenu(menuOpen, setMenuOpen, tones, actions, insets)
    }
}
