// RecognizeStage.kt: what the recognizer's 3D screens share: the drawing behind, the bar on top and the texts at the bottom

package com.mochyy.mochymusic.ui.screens.recognize

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.recognition.RecognitionController
import com.mochyy.mochymusic.ui.component.LookDropdownMenuItem
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import com.mochyy.mochymusic.ui.screens.songdna.dnaTopPadding
import com.mochyy.mochymusic.ui.theme.LocalAppPalette

/** The colours of the drawing while there is no cover to take them from. */
private const val WarmTint = "tinta('255,150,70','190,60,110')"

/** The page with the 3D drawing behind [content]; [scene] is what it shows, as the page's own call, and [cover] the song whose colours it takes. With [toEdge] the content leaves the room of the bars by itself; [glass] = the picture blurs behind them. */
@Composable
internal fun RecognizeStage(viaje: Viaje3dState, scene: String, cover: String? = null, icon: Int = R.drawable.mic, glass: Boolean = true, toEdge: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val ready = viaje.phase == ViajePhase.Ready
    LaunchedEffect(ready, scene, cover) {
        if (!ready) return@LaunchedEffect
        viaje.call(if (cover != null) "cancion('$cover')" else WarmTint)
        viaje.call(scene)
    }
    Box(Modifier.fillMaxSize().background(experiencePageColor())) {
        if (viaje.phase != ViajePhase.Failed) Viaje3d("reconocer", viaje, viajeLook(), dnaReduced(), Modifier.fillMaxSize(), foot = dnaBottomPadding(), glass = glass)
        Box(Modifier.fillMaxSize().padding(bottom = if (toEdge) 0.dp else dnaBottomPadding())) {
            if (viaje.phase == ViajePhase.Failed) {
                // a phone that can't draw it still says what is going on
                Box(
                    Modifier.align(Alignment.TopCenter).padding(top = 180.dp).size(120.dp).background(LocalAppPalette.current.primary.copy(alpha = 0.13f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(icon), contentDescription = null, tint = LocalAppPalette.current.primary, modifier = Modifier.size(56.dp)) }
            }
            content()
        }
    }
}

/** Texts and buttons at the bottom of the page, over a shade; with big letters or a short screen they can be scrolled. */
@Composable
internal fun BoxScope.StageBottom(shade: Dp = 460.dp, soft: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    ViajeShade(shade, Modifier.align(Alignment.BottomCenter), below = dnaBottomPadding(), soft = soft)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxHeight - dnaTopPadding() - 140.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun BoxScope.StageTop(onBack: () -> Unit, backIcon: Int = R.drawable.arrow_back, end: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = dnaTopPadding() + 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ViajeRound(backIcon, stringResource(R.string.recognize_back), onBack, size = 48.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = end)
    }
}

/** One mark per try; the ones already made are lit. */
@Composable
internal fun AttemptMeter(attempt: Int, modifier: Modifier = Modifier) {
    val ink = LocalAppPalette.current.primary
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(RecognitionController.Attempts) { i ->
            val color by animateColorAsState(ink.copy(alpha = if (i < attempt) 1f else 0.2f), label = "attempt")
            Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
internal fun SongCover(url: String?, size: Dp = 52.dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(LocalAppPalette.current.primary.copy(alpha = 0.13f)),
    )
}

@Composable
internal fun StageMenuItem(text: String, onClick: () -> Unit) {
    LookDropdownMenuItem(text = { Text(text, style = viajeStyle(16, FontWeight.Medium, LocalAppPalette.current.primary)) }, onClick = onClick)
}
