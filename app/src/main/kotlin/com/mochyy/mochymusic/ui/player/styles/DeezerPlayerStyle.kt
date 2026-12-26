// Deezer: a pastel ground in the cover's tone (dark with white ink when the cover is dark), the cover with a Lyrics pill on it, a black play; shape from OpenTune DeezerPlayer.kt (GPL-3.0)

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.pieces.LocalPlayerPieces

@Composable
internal fun DeezerPlayerStyle(actions: StyleActions, modifier: Modifier, preview: Boolean) {
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val palette = rememberCoverPalette(track.artwork)
    val position = rememberLivePosition(animated = !preview)
    val duration = rememberDurationMs()
    // a light cover gets a pastel ground and dark ink, a dark one a deep ground and white ink
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(palette[1].toArgb(), it) }
    val light = hsl[2] > 0.3f
    val ground = Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1].coerceIn(0.2f, 0.55f), if (light) 0.88f else 0.12f)))
    // a swapped background (blurred cover, gradient, loop, black) is dark under a veil, so the ink turns white whatever the cover is; worked out here once
    val darkGround = LocalPlayerPieces.current.background != null
    val inkOnLight = light && !darkGround
    val ink = if (inkOnLight) Color(0xFF14151A) else Color.White
    val tones = rememberStyleTones(isDarkSurface = !inkOnLight)
    StyleFrame(preview, modifier, tones, background = { Box(Modifier.fillMaxSize().background(ground)) }) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)
        OpenLayout(
            landscape, insets,
            cover = {
                OpenSquare(Modifier.fillMaxSize()) { _ ->
                    val shape = RoundedCornerShape(10.dp)
                    Box(Modifier.fillMaxSize().squareOnly { shadow(12.dp, shape).clip(shape) }) {
                        OpenCover(carousel, track.artwork, Modifier.fillMaxSize())
                        if (!preview && actions.onLyrics != null) {
                            Text(
                                stringResource(R.string.op_lyrics), color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(CircleShape).background(Color.White)
                                    .clickable { actions.onLyrics.invoke() }.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            },
            controls = {
                OpenTitleRow(carousel, track, ink, ink.copy(alpha = 0.65f), ink, preview)
                Spacer(Modifier.height(6.dp))
                OpenInkBar(ink, position, duration, preview)
                Spacer(Modifier.height(8.dp))
                OpenTransport(ink, ink, if (darkGround) Color.Black else ground, CircleShape, ink)
                Spacer(Modifier.height(8.dp))
                OpenExtrasRow(ink, actions, lyrics = false)
            },
        )
        OpenMenu(menuOpen, setMenuOpen, tones, actions, insets)
    }
}
