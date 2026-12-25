// RecognizeWordsScreen.kt: finding a song by saying (or writing) a piece of its lyrics

package com.mochyy.mochymusic.ui.screens.recognize

import android.app.Activity
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.recognition.WordHit
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.video.utils.canVoiceSearch
import com.mochyy.mochymusic.video.utils.launchVoiceSearch
import org.json.JSONArray

@Composable
fun RecognizeWordsScreen(
    navController: NavController,
    viewModel: RecognizeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val state by viewModel.wordHits.collectAsStateWithLifecycle()
    val viaje = rememberViaje3d()
    val canSpeak = remember { canVoiceSearch(context) }
    var writing by rememberSaveable { mutableStateOf(!canSpeak) }
    var text by rememberSaveable { mutableStateOf("") }
    var asked by rememberSaveable { mutableStateOf(false) }

    val listener = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        if (result.resultCode == Activity.RESULT_OK && !said.isNullOrEmpty()) viewModel.searchWords(said)
    }
    val title = stringResource(R.string.recon_words_title)
    val speak: () -> Unit = { launchVoiceSearch(title, listener::launch) }
    LaunchedEffect(Unit) {
        if (canSpeak && !asked) {
            asked = true
            speak()
        }
    }

    val now = state
    val said = when (now) {
        WordState.Quiet -> null
        is WordState.Searching -> now.said
        is WordState.Hits -> now.said
        is WordState.Failed -> now.said
    }
    val example = stringResource(R.string.recon_words_example)
    val lines = remember(said, example) { JSONArray(linesFor(said ?: example)).toString() }

    RecognizeStage(viaje, "va('voz',{w:$lines})") {
        Box(Modifier.align(Alignment.BottomCenter).imePadding()) {
            StageBottom(shade = 520.dp, soft = com.mochyy.mochymusic.ui.component.viaje.viajeGlass(viaje)) {
                when (now) {
                    WordState.Quiet -> {
                        LiveTitle(title)
                        ViajeText(stringResource(R.string.recon_words_body), maxLines = 6)
                    }
                    is WordState.Searching -> {
                        LiveTitle(stringResource(R.string.recognize_searching))
                        repeat(3) { BoneRow() }
                    }
                    is WordState.Hits -> {
                        LiveTitle(stringResource(if (now.songs.isEmpty()) R.string.recon_words_none else R.string.recon_words_found))
                        now.songs.take(4).forEach { hit ->
                            HitRow(hit) { playerConnection?.playQueue(YouTubeQueue(WatchEndpoint(videoId = hit.song.id), hit.song)) }
                        }
                    }
                    is WordState.Failed -> {
                        LiveTitle(stringResource(R.string.recognize_error))
                        ViajeText(stringResource(R.string.recon_words_failed), maxLines = 6)
                        ViajePill(stringResource(R.string.recognize_try_again), { viewModel.searchWords(now.said) }, Modifier.fillMaxWidth())
                    }
                }
                if (writing) WordField(text, { text = it }) { if (text.isNotBlank()) viewModel.searchWords(text.trim()) }
                if (canSpeak) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViajePill(stringResource(if (said == null) R.string.recon_words_say else R.string.recon_words_again), speak, Modifier.weight(1f), R.drawable.mic, main = true)
                        ViajeRound(R.drawable.search_filled, stringResource(R.string.recon_words_write), { writing = !writing })
                    }
                }
            }
        }
        StageTop({ navController.popBackStack() })
    }
}

/** What was said in at most four short lines, the way the drawing stacks them. */
private fun linesFor(said: String): List<String> {
    val lines = ArrayList<String>()
    for (word in said.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        val last = lines.lastOrNull()
        if (last != null && last.length + word.length < 14) lines[lines.lastIndex] = "$last $word"
        else if (lines.size == 4) break
        else lines += word.take(16)
    }
    return lines
}

@Composable
private fun HitRow(hit: WordHit, onPlay: () -> Unit) {
    val match = when {
        hit.almostAll -> stringResource(R.string.recon_match_most)
        hit.aPart -> stringResource(R.string.recon_match_part)
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongCover(hit.song.thumbnailUrl)
        Column(Modifier.weight(1f)) {
            ViajeText(hit.song.title, color = LocalAppPalette.current.primary, maxLines = 1)
            ViajeText(listOfNotNull(hit.song.artists.joinToString { it.name }, match).joinToString(" · "), size = 14, maxLines = 2)
        }
        ViajeRound(R.drawable.play, stringResource(R.string.recognize_action_play), onPlay, size = 48.dp)
    }
}

@Composable
private fun BoneRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ViajeBone(Modifier.size(52.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ViajeBone(Modifier.fillMaxWidth(0.6f).height(14.dp))
            ViajeBone(Modifier.fillMaxWidth(0.4f).height(12.dp))
        }
    }
}

@Composable
private fun WordField(text: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
    val palette = LocalAppPalette.current
    val focus = LocalFocusManager.current
    val search = { focus.clearFocus(); onSearch() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(CircleShape).background(palette.primary.copy(alpha = 0.13f)).padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = onChange,
            singleLine = true,
            textStyle = viajeStyle(16, FontWeight.Medium, palette.primary),
            cursorBrush = SolidColor(palette.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                if (text.isEmpty()) ViajeText(stringResource(R.string.recon_words_write), maxLines = 1)
                field()
            },
        )
        ViajeRound(R.drawable.search_filled, stringResource(R.string.recognize_search_words), search, size = 48.dp, enabled = text.isNotBlank())
    }
}
