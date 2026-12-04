// ListenTogetherChatScreen.kt: the room's chat: words, replies, songs, emoji and voice notes (up to 30 s)

package com.mochyy.mochymusic.ui.screens.listentogether

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.listentogether.ChatMessagePayload
import com.mochyy.mochymusic.listentogether.RoomRole
import com.mochyy.mochymusic.listentogether.TrackInfo
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MaxVoiceMs = 30_000L
private val Emojis = listOf("🔥", "❤️", "😂", "😍", "👏", "😮", "🤘", "🎶", "👍", "😭", "🥳", "💀")
private val Wave = listOf(8, 14, 22, 12, 26, 18, 10, 20, 24, 14, 8, 16, 22, 12, 18, 9)

/** one line of the list: a chat message or a "Luis joined" line, in the order they happened */
private sealed interface ChatRow {
    val key: String
    val at: Long
    data class Msg(val message: ChatMessagePayload) : ChatRow {
        override val key = "m-" + message.messageId
        override val at = message.timestamp
    }
    data class Sys(val text: String, override val at: Long) : ChatRow {
        override val key = "s-$at-$text"
    }
}

/** plays one voice note at a time */
private class VoicePlayer {
    private var player: MediaPlayer? = null
    var playingId by mutableStateOf<String?>(null)
        private set

    fun toggle(id: String, file: File) {
        if (playingId == id) { stop(); return }
        stop()
        try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener { this@VoicePlayer.stop() }
                start()
            }
            playingId = id
        } catch (e: Exception) {
            stop()
        }
    }

    fun stop() {
        player?.release()
        player = null
        playingId = null
    }
}

private class VoiceClip(val file: File, val durationMs: Long)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListenTogetherChatScreen(navController: NavController, viewModel: ListenTogetherViewModel = hiltViewModel()) {
    val room by viewModel.roomState.collectAsStateWithLifecycle()
    val role by viewModel.role.collectAsStateWithLifecycle()
    val myId by viewModel.userId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val notices by viewModel.notices.collectAsStateWithLifecycle()
    val typing by viewModel.typingUsers.collectAsStateWithLifecycle()
    RoomGoneEffect(navController, room != null)
    val state = room ?: return
    val track = state.currentTrack
    val context = LocalContext.current
    val pc = LocalPlayerConnection.current
    val meta = pc?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val scope = rememberCoroutineScope()

    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<ChatMessagePayload?>(null) }
    var showEmoji by remember { mutableStateOf(false) }
    val voice = remember { VoicePlayer() }
    DisposableEffect(Unit) { onDispose { voice.stop() } }

    // "typing" goes out once when someone starts and stops 2.5 s after the last key
    var typingSent by remember { mutableStateOf(false) }
    LaunchedEffect(text) {
        if (text.isBlank()) {
            if (typingSent) { viewModel.sendTyping(false); typingSent = false }
            return@LaunchedEffect
        }
        if (!typingSent) { viewModel.sendTyping(true); typingSent = true }
        delay(2_500)
        viewModel.sendTyping(false)
        typingSent = false
    }
    DisposableEffect(Unit) { onDispose { if (typingSent) viewModel.sendTyping(false) } }

    // voice note: hold the mic; at most 30 s; under half a second is thrown away
    var recording by remember { mutableStateOf(false) }
    val recorder = remember { mutableStateOf<MediaRecorder?>(null) }
    val recordFile = remember { mutableStateOf<File?>(null) }
    val recordStart = remember { mutableLongStateOf(0L) }
    val deniedText = stringResource(R.string.lt_voice_denied)
    val hintText = stringResource(R.string.lt_voice_hint)
    val emojiCd = stringResource(R.string.lt_emoji)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(context, deniedText, Toast.LENGTH_SHORT).show()
    }

    fun finishRecording(send: Boolean) {
        val rec = recorder.value ?: return
        recorder.value = null
        recording = false
        val file = recordFile.value
        recordFile.value = null
        val ok = try { rec.stop(); true } catch (e: Exception) { false }
        rec.release()
        val longEnough = System.currentTimeMillis() - recordStart.longValue >= 500
        if (file != null) {
            if (send && ok && longEnough && file.length() > 0) {
                scope.launch {
                    val encoded = withContext(Dispatchers.IO) { Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) }
                    viewModel.sendChat(encoded, replyTo, "audio")
                    replyTo = null
                    file.delete()
                }
            } else {
                file.delete()
            }
        }
    }

    fun startRecording() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        try {
            val file = File.createTempFile("lt_rec", ".m4a", context.cacheDir)
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(22_050)
                setAudioEncodingBitRate(32_000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recordFile.value = file
            recorder.value = rec
            recordStart.longValue = System.currentTimeMillis()
            recording = true
        } catch (e: Exception) {
            recording = false
        }
    }
    // the 30 s ceiling: it sends what it has
    LaunchedEffect(recording) {
        if (recording) {
            delay(MaxVoiceMs)
            finishRecording(send = true)
        }
    }
    DisposableEffect(Unit) { onDispose { if (recorder.value != null) finishRecording(send = false) } }

    val rows = remember(messages, notices) {
        val lines = notices.map {
            ChatRow.Sys(context.getString(if (it.joined) R.string.lt_joined else R.string.lt_left, it.username), it.at)
        }
        (messages.map { ChatRow.Msg(it) } + lines).distinctBy { it.key }.sortedBy { it.at }
    }
    val canAddDirect = role == RoomRole.HOST || state.settings?.allowGuestsToAddTracks == true
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    ProvideLtAccent(track?.thumbnail) {
    Box(Modifier.fillMaxSize()) {
        CoverWash(track?.thumbnail)
        Column(Modifier.fillMaxSize().imePadding()) {
            // top bar: back, the song that plays, the people
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = ltTopInset() + 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LtIconButton(R.drawable.arrow_back, stringResource(R.string.lab_back), { navController.navigateUp() })
                Row(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(LtGlass)
                        .padding(start = 6.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CoverArt(track?.thumbnail, 40.dp, RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f)) {
                        LtText(track?.title.orEmpty(), size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1)
                        LtText(track?.artist.orEmpty(), size = 13.sp, color = LtSoft, maxLines = 1)
                    }
                    EqBars(Color.White)
                }
                LtIconButton(R.drawable.group, stringResource(R.string.lt_people_cd), { navController.navigate(LtRoutes.People) })
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                reverseLayout = true,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (typing.isNotEmpty()) {
                    item(key = "typing") {
                        val who = typing.first()
                        val cd = stringResource(R.string.lt_typing_cd, who)
                        Row(
                            Modifier.semantics { contentDescription = cd },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Face(who, who, 24.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                repeat(3) { Box(Modifier.size(7.dp).clip(CircleShape).background(LtSoft)) }
                            }
                        }
                    }
                }
                items(rows.asReversed(), key = { it.key }) { row ->
                    when (row) {
                        is ChatRow.Sys -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            LtText(row.text, size = 13.sp, color = LtSoft)
                        }
                        is ChatRow.Msg -> MessageRow(
                            message = row.message,
                            mine = row.message.userId == myId,
                            voice = voice,
                            canAddDirect = canAddDirect,
                            onReply = { replyTo = row.message },
                            onSong = { song ->
                                if (canAddDirect && pc != null) pc.addToQueue(song.toQueueItem())
                                else viewModel.suggest(song)
                            },
                        )
                    }
                }
            }

            // reply banner
            replyTo?.let { target ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LtText(
                        stringResource(R.string.lt_reply_to, target.username) + ": " + chatPreview(target),
                        size = 13.sp,
                        color = LtSoft,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    LtIconButton(R.drawable.close, stringResource(R.string.lt_cancel_reply), { replyTo = null }, glass = false, iconSize = 20.dp)
                }
            }

            if (showEmoji) {
                LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    items(Emojis) { emoji ->
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable {
                                viewModel.sendChat(emoji, replyTo, "sticker")
                                replyTo = null
                                showEmoji = false
                            },
                            contentAlignment = Alignment.Center,
                        ) { LtText(emoji, size = 26.sp) }
                    }
                }
            }

            // input
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = (if (imeOpen) 8.dp else ltBottomInset()) + 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(LtGlass)
                        .padding(start = 18.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                        if (recording) {
                            LtText(stringResource(R.string.lt_voice_recording), size = 15.sp, color = LtAccent, maxLines = 1)
                        } else {
                            if (text.isEmpty()) LtText(stringResource(R.string.lt_message), size = 15.sp, color = LtSoft, maxLines = 1)
                            BasicTextField(
                                value = text,
                                onValueChange = { text = it.take(500) },
                                textStyle = TextStyle(color = Color.White, fontFamily = InterFontFamily, fontSize = 16.sp),
                                cursorBrush = SolidColor(Color.White),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    LtIconButton(
                        R.drawable.music_note,
                        stringResource(R.string.lt_share_song),
                        { meta?.let { viewModel.shareSong(it) } },
                        glass = false,
                        iconSize = 22.dp,
                        enabled = meta != null,
                    )
                    // emoji: a text face, since the app has no emoji icon of its own
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { showEmoji = !showEmoji }.semantics { contentDescription = emojiCd },
                        contentAlignment = Alignment.Center,
                    ) { LtText("🙂", size = 20.sp) }
                }
                if (text.isNotBlank()) {
                    LtIconButton(
                        R.drawable.send_chat,
                        stringResource(R.string.lt_send),
                        {
                            viewModel.sendChat(text.trim(), replyTo)
                            text = ""
                            replyTo = null
                        },
                        size = 56.dp,
                        container = Color.White,
                        tint = Color.Black,
                    )
                } else {
                    val micCd = stringResource(R.string.lt_voice_note)
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(if (recording) LtAccent else Color.White)
                            .semantics { contentDescription = micCd }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        if (!recording) startRecording()
                                        val released = tryAwaitRelease()
                                        val quick = System.currentTimeMillis() - recordStart.longValue < 500
                                        if (recorder.value != null) finishRecording(send = released)
                                        if (quick && released) Toast.makeText(context, hintText, Toast.LENGTH_SHORT).show()
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(
                            androidx.compose.ui.res.painterResource(R.drawable.mic),
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
    }
}

private fun TrackInfo.toQueueItem() = MediaMetadata(
    id = id,
    title = title,
    artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
    duration = (duration / 1000L).toInt(),
    thumbnailUrl = thumbnail,
).toMediaItem()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    message: ChatMessagePayload,
    mine: Boolean,
    voice: VoicePlayer,
    canAddDirect: Boolean,
    onReply: () -> Unit,
    onSong: (TrackInfo) -> Unit,
) {
    val song = remember(message.message) { if (message.type == "text") parseSharedSong(message.message) else null }
    val replyLabel = stringResource(R.string.lt_reply_action)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { customActions = listOf(CustomAccessibilityAction(replyLabel) { onReply(); true }) },
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!mine) {
            Face(message.username, message.userId, 34.dp)
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.widthIn(max = 300.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            when {
                song != null -> SongCard(song, canAddDirect, onClick = { onSong(song) })
                message.type == "sticker" -> LtText(message.message, size = 44.sp, modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onReply))
                message.type == "audio" -> VoiceBubble(message, mine, voice, onReply)
                else -> TextBubble(message, mine, onReply)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TextBubble(message: ChatMessagePayload, mine: Boolean, onReply: () -> Unit) {
    val shape = if (mine) RoundedCornerShape(24.dp, 24.dp, 8.dp, 24.dp) else RoundedCornerShape(24.dp, 24.dp, 24.dp, 8.dp)
    val ink = if (mine) LtAccentInk else Color.White
    Column(
        Modifier
            .clip(shape)
            .background(if (mine) LtAccent else LtGlass)
            .combinedClickable(onClick = {}, onLongClick = onReply)
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        if (!mine) LtText(message.username, size = 13.sp, weight = FontWeight.SemiBold, color = LtSoft)
        if (!message.replyToText.isNullOrBlank()) {
            val line = if (mine) ink.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.5f)
            LtText(
                message.replyToText.orEmpty(),
                size = 13.sp,
                color = if (mine) ink.copy(alpha = 0.8f) else LtSoft,
                maxLines = 2,
                modifier = Modifier
                    .padding(bottom = 5.dp)
                    .drawBehind { drawRect(line, size = Size(3.dp.toPx(), size.height)) }
                    .padding(start = 8.dp),
            )
        }
        LtText(message.message, size = 16.sp, color = ink)
    }
}

@Composable
private fun SongCard(song: TrackInfo, canAddDirect: Boolean, onClick: () -> Unit) {
    val action = stringResource(if (canAddDirect) R.string.lt_add_to_queue else R.string.lt_suggest_to_room)
    Box(
        Modifier
            .size(width = 236.dp, height = 210.dp)
            .clip(RoundedCornerShape(28.dp, 28.dp, 28.dp, 8.dp)),
    ) {
        CoverFill(song.thumbnail, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                LtText(song.title, size = 20.sp, weight = FontWeight.ExtraBold, maxLines = 2)
                LtText(song.artist, size = 13.sp, color = LtSoft, maxLines = 1)
            }
            LtIconButton(R.drawable.add, "$action: ${song.title}", onClick, container = Color.White, tint = Color.Black)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VoiceBubble(message: ChatMessagePayload, mine: Boolean, voice: VoicePlayer, onReply: () -> Unit) {
    val context = LocalContext.current
    val voiceClip by produceState<VoiceClip?>(null, message.messageId) {
        value = withContext(Dispatchers.IO) {
            try {
                val file = File.createTempFile("lt_play", ".m4a", context.cacheDir)
                file.writeBytes(Base64.decode(message.message, Base64.DEFAULT))
                val retriever = MediaMetadataRetriever()
                val duration = try {
                    retriever.setDataSource(file.absolutePath)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } finally {
                    retriever.release()
                }
                VoiceClip(file, duration)
            } catch (e: Exception) {
                null
            }
        }
    }
    DisposableEffect(voiceClip) { onDispose { voiceClip?.file?.delete() } }
    val playing = voice.playingId == message.messageId
    val time = formatMs(voiceClip?.durationMs ?: 0L)
    val cd = stringResource(R.string.lt_voice_msg_cd, time)
    val shape = if (mine) RoundedCornerShape(24.dp, 24.dp, 8.dp, 24.dp) else RoundedCornerShape(24.dp, 24.dp, 24.dp, 8.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (mine) Color(0x33FFC2A3) else LtGlass)
            .combinedClickable(onClick = {}, onLongClick = onReply)
            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
            .semantics { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LtIconButton(
            icon = if (playing) R.drawable.pause else R.drawable.play,
            description = stringResource(if (playing) R.string.lt_stop_voice else R.string.lt_play_voice),
            onClick = { voiceClip?.let { voice.toggle(message.messageId, it.file) } },
            container = Color.White,
            tint = Color.Black,
            iconSize = 22.dp,
            enabled = voiceClip != null,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Wave.forEach { h -> Box(Modifier.size(width = 3.dp, height = h.dp).clip(CircleShape).background(LtAccent)) }
        }
        LtText(time, size = 13.sp, color = LtSoft)
    }
}
