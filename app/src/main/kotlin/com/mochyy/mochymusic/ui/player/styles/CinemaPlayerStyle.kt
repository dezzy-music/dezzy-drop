// Cinema poster: the cover fills the top with a slow zoom, a giant upper-case title, credits like a poster; shape from OpenTune RedesignedPlayers.kt CinematicPosterPlayer (GPL-3.0)

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.makeTimeString

@Composable
internal fun CinemaPlayerStyle(actions: StyleActions, modifier: Modifier, preview: Boolean) {
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val palette = rememberCoverPalette(track.artwork)
    val tones = rememberStyleTones(isDarkSurface = true)
    val duration = rememberDurationMs()
    // the zoom runs only while the player is open
    val clock = rememberOpenClock(running = !preview)
    StyleFrame(preview, modifier, tones, background = { Box(Modifier.fillMaxSize().background(Color.Black)) }) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(if (landscape) 1f else 0.72f).let { if (landscape) it.fillMaxWidth(0.5f) else it }
                .graphicsLayer {
                    val z = 1.04f + 0.04f * kotlin.math.sin(clock() / 6f)
                    scaleX = z; scaleY = z
                },
        ) { OpenCover(carousel, track.artwork, Modifier.fillMaxSize()) }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.3f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.85f), 0.8f to Color.Black)
            )
        )
        val poster: @Composable () -> Unit = {
            Text(
                stringResource(R.string.op_cinema_presents, track.artist).uppercase(),
                color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            Text(
                track.title.uppercase(), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), lineHeight = 42.sp,
            )
            Text(
                listOf(track.album, if (preview) "3:41" else makeTimeString(duration)).filter { it.isNotBlank() }.joinToString(" · ").uppercase(),
                color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, letterSpacing = 2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OpenSeekBar(preview)
            Spacer(Modifier.height(8.dp))
            OpenTransport(Color.White, Color.White, Color.Black, CircleShape, palette[0])
            Spacer(Modifier.height(6.dp))
            OpenExtrasRow(Color.White, actions)
        }
        if (!landscape) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 24.dp + insets.start, end = 24.dp + insets.end, bottom = insets.bottom + 18.dp),
            ) { poster() }
        } else {
            Column(
                Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.5f).padding(start = 12.dp, end = 24.dp + insets.end),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) { poster() }
        }
        OpenMenu(menuOpen, setMenuOpen, tones, actions, insets)
    }
}
