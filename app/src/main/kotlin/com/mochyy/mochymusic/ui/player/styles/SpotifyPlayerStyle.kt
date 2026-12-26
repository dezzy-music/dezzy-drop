// Spotify: the cover's colour fading to black, a sharp-cornered cover, a white play and the lyrics on a card below, with no Spotify green (the shuffle and repeat dots take the cover's colour); shape from OpenTune SpotifyPlayer.kt (GPL-3.0)

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.styles.rememberStyleLyrics

@Composable
internal fun SpotifyPlayerStyle(actions: StyleActions, modifier: Modifier, preview: Boolean) {
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val palette = rememberCoverPalette(track.artwork)
    val position = rememberLivePosition(animated = !preview)
    val lyrics = rememberStyleLyrics(readings = false)
    val tones = rememberStyleTones(isDarkSurface = true)
    val top = lerp(palette[2], Color.Black, 0.35f)
    val dot = lerp(palette[0], Color.White, 0.5f)
    StyleFrame(
        preview, modifier, tones,
        background = { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, Color.Black)))) },
    ) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)
        OpenLayout(
            landscape, insets,
            cover = {
                OpenSquare(Modifier.fillMaxSize()) { _ ->
                    OpenCover(carousel, track.artwork, Modifier.fillMaxSize().squareOnly { shadow(16.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)) })
                }
            },
            controls = {
                OpenTitleRow(carousel, track, Color.White, Color.White.copy(alpha = 0.7f), dot, preview)
                Spacer(Modifier.height(6.dp))
                OpenSeekBar(preview)
                Spacer(Modifier.height(8.dp))
                OpenTransport(Color.White, Color.White, Color.Black, CircleShape, dot)
                if (!landscape && !preview) {
                    // the line being sung and the next, on a card in the cover's colour; a tap opens the whole lyrics
                    val now = position.positionMs()
                    val lines = lyrics.lines
                    val at = lines.indexOfLast { it.time <= now }.coerceAtLeast(0)
                    if (lines.isNotEmpty()) {
                        Column(
                            Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(lerp(palette[2], Color.Black, 0.2f)).clickable { actions.onLyrics?.invoke() }.padding(16.dp),
                        ) {
                            Text(stringResource(R.string.op_lyrics), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(lines[at].text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            lines.getOrNull(at + 1)?.let { Text(it.text, color = Color.White.copy(alpha = 0.55f), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            },
        )
        OpenMenu(menuOpen, setMenuOpen, tones, actions, insets)
    }
}
