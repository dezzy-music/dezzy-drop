// DjViajeLocutor.kt: the host's player in 3D. The page (assets/viaje3d/locutor.js) only draws the ring, the disc and the covers; the DJ she picked is cut out in Compose on top, with her blink, breathing and mouth.
// Nothing here touches the DJ's logic: opening or closing never pauses or changes the song. If the 3D can't start, the old stage comes back.

package com.mochyy.mochymusic.ui.screens.dj

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjPhase
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.screens.calls.reducedMotion
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** the three scenes of locutor.js: she talks, the song plays, she presents the next one */
private enum class LocutorScene { Habla, Suena, Entrega }

private fun quoted(id: String?): String = id?.let { JSONObject.quote(it) } ?: "null"

/** [fallback] is the old stage, shown only when the 3D can't start on this phone */
@Composable
internal fun DjViajeStage(connection: PlayerConnection, collapse: () -> Unit, fallback: @Composable () -> Unit) {
    val viaje = rememberViaje3d()
    if (viaje.phase == ViajePhase.Failed) {
        fallback()
        return
    }
    val session = connection.service.djSession
    val state by session.state.collectAsState()
    val song by connection.mediaMetadata.collectAsState()
    val playing by connection.isPlaying.collectAsState()
    val palette = LocalAppPalette.current
    val reduced = reducedMotion(LocalContext.current)
    val ready = viaje.phase == ViajePhase.Ready
    val speaking = state.phase == DjPhase.SPEAKING
    val upcoming = state.upcoming.take(3)

    // the last seconds of the song: she presents the next one (only reads the player, never touches it)
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(connection) {
        while (true) {
            val left = connection.effectiveDurationMs - connection.effectivePositionMs
            closing = connection.effectiveDurationMs > 0L && left in 0L..14_000L
            delay(1000)
        }
    }
    val scene = when {
        speaking -> LocutorScene.Habla
        closing && upcoming.isNotEmpty() && !state.askingTaste -> LocutorScene.Entrega
        else -> LocutorScene.Suena
    }

    val id = song?.id
    val thumbnail = song?.thumbnailUrl
    LaunchedEffect(ready, id, thumbnail) {
        if (!ready || id == null) return@LaunchedEffect
        thumbnail?.let { viaje.covers[id] = it }
        viaje.call("cancion(${quoted(id)})")
    }
    val upcomingKey = upcoming.joinToString { it.mediaId }
    LaunchedEffect(ready, scene, id, upcomingKey) {
        if (!ready) return@LaunchedEffect
        when (scene) {
            LocutorScene.Habla -> viaje.call("va('habla',{})")
            LocutorScene.Suena -> viaje.call("va('suena',{id:${quoted(id)},on:$playing})")
            LocutorScene.Entrega -> {
                upcoming.forEach { next -> next.artworkUri?.let { viaje.covers[next.mediaId] = it } }
                viaje.call("va('entrega',{id:${quoted(upcoming[0].mediaId)},ids:${JSONArray(upcoming.drop(1).map { it.mediaId })}})")
            }
        }
    }
    LaunchedEffect(ready, playing) { if (ready) viaje.call("gira($playing)") }
    // the ring beats with the real level of her voice, about sixteen times a second
    LaunchedEffect(ready, speaking, reduced) {
        if (!ready || reduced) return@LaunchedEffect
        if (!speaking) {
            viaje.call("voz(0)")
            return@LaunchedEffect
        }
        while (true) {
            viaje.call("voz(${String.format(Locale.US, "%.2f", session.voiceLevel())})")
            delay(60)
        }
    }

    Box(Modifier.fillMaxSize().background(viajeShade())) {
        Viaje3d("locutor", viaje, viajeLook(), reduced, Modifier.fillMaxSize())
        DjPortrait(
            pose = DjPortraitPose.MIC,
            light = { Color.White },
            level = { if (speaking) session.voiceLevel() else 0f },
            modifier = Modifier.fillMaxSize(),
            cutout = true,
        )
        ViajeShade(120.dp, Modifier.align(Alignment.TopCenter), up = true)
        ViajeShade(380.dp, Modifier.align(Alignment.BottomCenter))
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).height(56.dp)) {
            ViajeRound(R.drawable.expand_more, stringResource(R.string.dj_host_close), collapse, Modifier.align(Alignment.CenterStart), size = 48.dp)
            AireChip(stringResource(R.string.locutor_aire, state.djName), Modifier.align(Alignment.Center))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 28.dp)) {
            val words = state.script.orEmpty()
            val title = song?.title
            when {
                scene == LocutorScene.Habla && words.isNotEmpty() ->
                    DjScript(
                        script = words,
                        durationMs = state.voiceDurationMs,
                        session = session,
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 25.sp,
                        lineHeight = 29.sp,
                        pageWords = 12,
                        ink = palette.primary,
                        faint = palette.secondary.copy(alpha = 0.6f),
                    )
                scene == LocutorScene.Entrega -> {
                    ViajeText(stringResource(R.string.locutor_ahora_viene), size = 15)
                    ViajeTitle(upcoming[0].title, Modifier.padding(top = 2.dp), size = 46)
                    ViajeText(upcoming[0].artist, Modifier.padding(top = 6.dp), size = 18, maxLines = 1)
                }
                title != null -> {
                    ViajeTitle(title, size = 46)
                    ViajeText(song?.artists?.joinToString(", ") { it.name }.orEmpty(), Modifier.padding(top = 6.dp), size = 18, maxLines = 1)
                }
                else -> {
                    ViajeBone(Modifier.width(240.dp).height(46.dp))
                    ViajeBone(Modifier.padding(top = 10.dp).width(130.dp).height(16.dp))
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // as before: if a call or the headphones stopped the music, the button brings it back instead of skipping
                val skips = playing || speaking
                ViajePill(
                    stringResource(if (skips) R.string.locutor_siguiente else R.string.dj_host_resume),
                    onClick = { if (skips) session.skipSong() else connection.togglePlayPauseHere() },
                    modifier = Modifier.weight(1f),
                    icon = if (skips) R.drawable.skip_next else R.drawable.play,
                    main = true,
                )
                DjViajeMic { session.request(it, connection) }
            }
        }
    }
}

/** the red "<DJ> on air" chip */
@Composable
private fun AireChip(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.height(30.dp).clip(CircleShape).background(Color(0xFFE5362B)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
        Spacer(Modifier.width(7.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, maxLines = 1)
    }
}

/** the phone's own speech recogniser (as in DjMicButton): what she hears is sent to the DJ as a request. Goes away if the phone has none. */
@Composable
private fun DjViajeMic(onText: (String) -> Unit) {
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
        }
    }
    if (unavailable) return
    ViajeRound(
        R.drawable.mic,
        stringResource(R.string.dj_mic),
        onClick = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            try {
                launcher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                unavailable = true
                Toast.makeText(context, R.string.dj_mic_unavailable, Toast.LENGTH_SHORT).show()
            }
        },
    )
}
