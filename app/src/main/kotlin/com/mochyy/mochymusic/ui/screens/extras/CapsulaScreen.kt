// CapsulaScreen.kt: the time capsule (songs, a note and a voice for a friend, opening on a day) and the hidden dedication
// (a voice of up to 30 seconds at a moment of a song; the music goes down while it speaks). Both travel as encrypted chat
// messages through the social pieces Dezzy already has. The opening day is kept by the friend's app: it hides the capsule
// until then, but it is not a lock a changed app could not skip.

package com.mochyy.mochymusic.ui.screens.extras

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extras.capsula.ExtraPayload
import com.mochyy.mochymusic.extras.capsula.ExtraSong
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.ExtraLink
import com.mochyy.mochymusic.social.VoiceClip
import com.mochyy.mochymusic.social.VoiceRecorder
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

private const val CAPSULE_VOICE_MAX = 60
private const val DEDICATION_VOICE_MAX = 30

private fun ExtraSong.toItem(): MediaItem = MediaMetadata(
    id = id, title = title, artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
    duration = -1, thumbnailUrl = thumb.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
).toMediaItem()

private fun PlayerConnection.nowPlaying(): ExtraSong? = mediaMetadata.value?.let {
    ExtraSong(it.id, it.title, it.artists.joinToString { a -> a.name }, it.thumbnailUrl.orEmpty())
}

/** Plays recorded bytes; calls [onDone] at the end. Null when they cannot be played. */
private fun playVoice(context: Context, bytes: ByteArray, onDone: () -> Unit): MediaPlayer? {
    val file = File(context.cacheDir, "extras-voice.m4a").also { runCatching { it.writeBytes(bytes) } }
    return runCatching {
        MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnCompletionListener { onDone() }
            prepare()
            start()
        }
    }.getOrNull()
}

// ───────────────────────────── shared pieces ─────────────────────────────

@Composable
private fun FriendPicker(vm: ExtrasSocialViewModel, selected: String?, onSelect: (String) -> Unit) {
    val friends by vm.friends.collectAsState()
    ExText(stringResource(R.string.extras_for_who), size = 16, bold = true)
    if (friends.isEmpty()) {
        ExText(stringResource(R.string.extras_no_friends), secondary = true)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        friends.forEach { f -> ExButton(vm.nameOf(f), selected = f == selected) { onSelect(f) } }
    }
}

@Composable
private fun VoiceBox(maxSeconds: Int, clip: VoiceClip?, onClip: (VoiceClip?) -> Unit) {
    val context = LocalContext.current
    val recorder = remember { VoiceRecorder(context) }
    val since by recorder.since.collectAsState()
    var seconds by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }

    fun finish() {
        val c = recorder.stop()
        if (c != null) onClip(VoiceClip(c.file, minOf(c.seconds, maxSeconds)))
    }
    fun begin() {
        clip?.file?.delete()
        onClip(null)
        problem = !recorder.start()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) begin() else problem = true }

    LaunchedEffect(since) {
        val start = since ?: return@LaunchedEffect
        while (isActive) {
            seconds = ((android.os.SystemClock.elapsedRealtime() - start) / 1000L).toInt()
            if (seconds >= maxSeconds) {
                finish()
                return@LaunchedEffect
            }
            delay(300)
        }
    }

    ExText(stringResource(R.string.extras_voice_title, maxSeconds), size = 16, bold = true)
    when {
        since != null -> {
            ExText("%d:%02d / 0:%02d".format(seconds / 60, seconds % 60, maxSeconds), accent = true)
            ExButton(stringResource(R.string.extras_voice_stop)) { finish() }
        }
        clip != null -> {
            ExText(stringResource(R.string.extras_voice_ready, clip.seconds), secondary = true)
            ExButton(stringResource(R.string.extras_voice_delete), selected = false) { clip.file.delete(); onClip(null) }
        }
        else -> ExButton(stringResource(R.string.extras_voice_record), selected = false) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    if (problem) ExText(stringResource(R.string.extras_voice_problem), size = 12, accent = true)
}

@Composable
private fun NeedSocial(content: @Composable () -> Unit, vm: ExtrasSocialViewModel) {
    val me by vm.me.collectAsState()
    if (me == null) ExCard { ExText(stringResource(R.string.extras_need_social), secondary = true) } else content()
}

private fun resultText(r: ActionResult): Int = when (r) {
    ActionResult.OK -> R.string.extras_sent_ok
    ActionResult.OFFLINE -> R.string.extras_sent_offline
    else -> R.string.extras_sent_failed
}

// ───────────────────────────── time capsule ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CapsulaScreen(navController: NavController, vm: ExtrasSocialViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val connection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    var peer by remember { mutableStateOf<String?>(null) }
    var openAt by remember { mutableStateOf<Long?>(null) }
    var note by remember { mutableStateOf("") }
    var clip by remember { mutableStateOf<VoiceClip?>(null) }
    val songs = remember { mutableStateListOf<ExtraSong>() }
    var datePicker by remember { mutableStateOf(false) }
    var likedPicker by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Int?>(null) }
    val inbox by vm.inbox.collectAsState()
    val zone = ZoneOffset.UTC
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG) }

    ExPage(stringResource(R.string.extras_capsule_title), navController) {
        ExText(stringResource(R.string.extras_capsule_intro), secondary = true)
        NeedSocial(vm = vm, content = {
            ExCard {
                FriendPicker(vm, peer) { peer = it }
                ExText(stringResource(R.string.extras_capsule_opens), size = 16, bold = true)
                ExButton(
                    openAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().format(dateFormat) } ?: stringResource(R.string.extras_capsule_pick_day),
                    selected = false,
                ) { datePicker = true }
                ExText(stringResource(R.string.extras_capsule_songs, songs.size), size = 16, bold = true)
                songs.forEachIndexed { i, s -> ExText("${i + 1}. ${s.title} - ${s.artist}", size = 13, secondary = true) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExButton(stringResource(R.string.extras_capsule_add_playing), selected = false, enabled = songs.size < 20) {
                        connection?.nowPlaying()?.let { s -> if (songs.none { it.id == s.id }) songs.add(s) }
                    }
                    ExButton(stringResource(R.string.extras_capsule_add_liked), selected = false, enabled = songs.size < 20) { likedPicker = true }
                    if (songs.isNotEmpty()) ExButton(stringResource(R.string.extras_clear), selected = false) { songs.clear() }
                }
                OutlinedTextField(
                    note, { note = it.take(300) }, modifier = Modifier.fillMaxWidth(),
                    label = { ExText(stringResource(R.string.extras_capsule_note), size = 12, secondary = true) },
                )
                VoiceBox(CAPSULE_VOICE_MAX, clip) { clip = it }
                ExText(stringResource(R.string.extras_capsule_soft_lock), size = 12, secondary = true)
                val ready = peer != null && openAt != null && (songs.isNotEmpty() || clip != null) && !sending
                ExButton(stringResource(if (sending) R.string.extras_sending else R.string.extras_capsule_send), enabled = ready) {
                    val target = peer ?: return@ExButton
                    val day = openAt ?: return@ExButton
                    sending = true
                    scope.launch {
                        val voice = clip?.let { c -> runCatching { c.file.readBytes() }.getOrNull() }
                        val label = context.getString(
                            R.string.extras_capsule_label,
                            Instant.ofEpochMilli(day).atZone(zone).toLocalDate().format(dateFormat),
                        )
                        val r = vm.send(target, label, ExtraLink.KIND_CAPSULE, day, ExtraPayload(note.trim(), songs.toList(), voice, clip?.seconds ?: 0, 0L))
                        result = resultText(r)
                        if (r == ActionResult.OK || r == ActionResult.OFFLINE) {
                            clip?.file?.delete(); clip = null; songs.clear(); note = ""; openAt = null
                        }
                        sending = false
                    }
                }
                result?.let { ExText(stringResource(it), accent = true) }
            }
            ExText(stringResource(R.string.extras_capsule_received), size = 18, bold = true)
            val items = inbox.filter { it.link.kind == ExtraLink.KIND_CAPSULE }
            if (items.isEmpty()) ExText(stringResource(R.string.extras_capsule_none), secondary = true)
            items.forEach { CapsuleItem(vm, it) }
        })
    }

    if (datePicker) {
        val tomorrow = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= tomorrow
            },
        )
        AlertDialog(
            onDismissRequest = { datePicker = false },
            text = { DatePicker(state) },
            confirmButton = { TextButton({ openAt = state.selectedDateMillis; datePicker = false }) { ExText(stringResource(R.string.extras_ok), bold = true) } },
            dismissButton = { TextButton({ datePicker = false }) { ExText(stringResource(R.string.extras_cancel)) } },
        )
    }
    if (likedPicker) {
        val liked by remember(database) { database.likedSongsByRowIdAsc() }.collectAsState(emptyList())
        AlertDialog(
            onDismissRequest = { likedPicker = false },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(liked.take(200), key = { it.song.id }) { s ->
                        androidx.compose.foundation.layout.Column(
                            Modifier.fillMaxWidth().clickable {
                                if (songs.size < 20 && songs.none { it.id == s.song.id }) {
                                    songs.add(ExtraSong(s.song.id, s.song.title, s.artists.joinToString { a -> a.name }, s.song.thumbnailUrl.orEmpty()))
                                }
                            }.padding(vertical = 8.dp),
                        ) {
                            ExText(s.song.title, bold = true)
                            ExText(s.artists.joinToString { a -> a.name }, size = 12, secondary = true)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ likedPicker = false }) { ExText(stringResource(R.string.extras_ok), bold = true) } },
        )
    }
}

@Composable
private fun CapsuleItem(vm: ExtrasSocialViewModel, item: InboxItem) {
    val context = LocalContext.current
    val connection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    var payload by remember { mutableStateOf<ExtraPayload?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var voice by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { runCatching { voice?.release() } } }
    val days = ChronoUnit.DAYS.between(LocalDate.now(), Instant.ofEpochMilli(item.link.openAt).atZone(ZoneOffset.UTC).toLocalDate()).toInt()
    ExCard {
        ExText(stringResource(R.string.extras_from, vm.nameOf(item.peer)), size = 16, bold = true)
        val p = payload
        if (days > 0) {
            ExText(pluralStringResource(R.plurals.extras_days_left, days, days), size = 28, bold = true)
            ExText(stringResource(R.string.extras_capsule_closed), size = 12, secondary = true)
        } else if (p == null) {
            if (failed) ExText(stringResource(R.string.extras_open_failed), accent = true)
            ExButton(stringResource(if (loading) R.string.extras_opening else R.string.extras_open), enabled = !loading) {
                loading = true; failed = false
                scope.launch { payload = vm.open(item.link); failed = payload == null; loading = false }
            }
        } else {
            if (p.note.isNotEmpty()) ExText(p.note)
            p.songs.forEach { ExText("${it.title} - ${it.artist}", size = 13, secondary = true) }
            if (p.songs.isNotEmpty() && connection != null) {
                ExButton(pluralStringResource(R.plurals.extras_play_songs, p.songs.size, p.songs.size)) {
                    connection.playQueue(ListQueue(title = null, items = p.songs.map { it.toItem() }))
                }
            }
            p.voice?.let { bytes ->
                ExButton(stringResource(R.string.extras_play_voice, p.voiceSeconds), selected = false) {
                    runCatching { voice?.release() }
                    voice = playVoice(context, bytes) { }
                }
            }
        }
    }
}

// ───────────────────────────── hidden dedication ─────────────────────────────

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DedicatoriaScreen(navController: NavController, vm: ExtrasSocialViewModel = hiltViewModel()) {
    val connection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val playing by (connection?.mediaMetadata ?: remember { kotlinx.coroutines.flow.MutableStateFlow<MediaMetadata?>(null) }).collectAsState()
    var peer by remember { mutableStateOf<String?>(null) }
    var atMs by remember { mutableStateOf<Long?>(null) }
    var clip by remember { mutableStateOf<VoiceClip?>(null) }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val inbox by vm.inbox.collectAsState()
    var running by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    ExPage(stringResource(R.string.extras_dedic_title), navController) {
        ExText(stringResource(R.string.extras_dedic_intro), secondary = true)
        NeedSocial(vm = vm, content = {
            ExCard {
                FriendPicker(vm, peer) { peer = it }
                val song = playing
                if (song == null) {
                    ExText(stringResource(R.string.extras_dedic_play_first), secondary = true)
                } else {
                    ExText(stringResource(R.string.extras_dedic_song), size = 16, bold = true)
                    ExText("${song.title} - ${song.artists.joinToString { it.name }}", size = 13, secondary = true)
                    ExButton(
                        atMs?.let { stringResource(R.string.extras_dedic_at, it / 60000, (it / 1000) % 60) } ?: stringResource(R.string.extras_dedic_mark),
                        selected = false,
                    ) { atMs = connection?.player?.currentPosition }
                    ExText(stringResource(R.string.extras_dedic_mark_hint), size = 12, secondary = true)
                }
                VoiceBox(DEDICATION_VOICE_MAX, clip) { clip = it }
                val ready = peer != null && song != null && atMs != null && clip != null && !sending
                ExButton(stringResource(if (sending) R.string.extras_sending else R.string.extras_dedic_send), enabled = ready) {
                    val target = peer ?: return@ExButton
                    val s = connection?.nowPlaying() ?: return@ExButton
                    val c = clip ?: return@ExButton
                    val at = atMs ?: return@ExButton
                    sending = true
                    scope.launch {
                        val bytes = runCatching { c.file.readBytes() }.getOrNull()
                        val r = if (bytes == null) ActionResult.REJECTED
                        else vm.send(target, context.getString(R.string.extras_dedic_label), ExtraLink.KIND_DEDICATION, 0L, ExtraPayload("", listOf(s), bytes, c.seconds, at))
                        result = resultText(r)
                        if (r == ActionResult.OK || r == ActionResult.OFFLINE) { c.file.delete(); clip = null; atMs = null }
                        sending = false
                    }
                }
                result?.let { ExText(stringResource(it), accent = true) }
            }
            ExText(stringResource(R.string.extras_dedic_received), size = 18, bold = true)
            val items = inbox.filter { it.link.kind == ExtraLink.KIND_DEDICATION }
            if (items.isEmpty()) ExText(stringResource(R.string.extras_dedic_none), secondary = true)
            if (failed) ExText(stringResource(R.string.extras_open_failed), accent = true)
            items.forEach { item ->
                ExCard {
                    ExText(stringResource(R.string.extras_dedic_left_you, vm.nameOf(item.peer)), size = 16, bold = true)
                    ExText(stringResource(R.string.extras_dedic_ducks), size = 12, secondary = true)
                    ExButton(stringResource(if (running == item.messageId) R.string.extras_opening else R.string.extras_dedic_listen), enabled = running == null && connection != null) {
                        running = item.messageId; failed = false
                        scope.launch {
                            val p = vm.open(item.link)
                            if (p == null || p.songs.isEmpty() || p.voice == null || connection == null) failed = true
                            else runDedication(context, connection, p)
                            running = null
                        }
                    }
                }
            }
        })
    }
}

/** Plays the song from a few seconds before the moment; at the moment the music goes down, the voice speaks, and the music comes back. */
private suspend fun runDedication(context: Context, connection: PlayerConnection, payload: ExtraPayload) {
    val song = payload.songs.first()
    val voiceBytes = payload.voice ?: return
    connection.playQueue(ListQueue(title = song.title, items = listOf(song.toItem()), position = (payload.atMs - 8_000L).coerceAtLeast(0L)))
    val player = connection.player
    // wait until the song really passes the moment (stop waiting after 10 minutes)
    var waited = 0
    while (waited < 3000) {
        delay(200)
        waited++
        if (player.currentMediaItem?.mediaId == song.id && player.isPlaying && player.currentPosition >= payload.atMs) break
    }
    if (waited >= 3000) return
    var speaker: MediaPlayer? = null
    try {
        player.volume = 0.2f
        suspendCancellableCoroutine { cont: CancellableContinuation<Unit> ->
            speaker = playVoice(context, voiceBytes) { if (cont.isActive) cont.resume(Unit) }
            if (speaker == null) cont.resume(Unit)
        }
    } finally {
        runCatching { speaker?.release() }
        player.volume = connection.service.playerVolume.value
    }
}
