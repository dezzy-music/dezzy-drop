/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// SocialChatScreen.kt: a chat with one friend (social2-boceto 2): bubbles, day separators, song and "listen together" cards,
// sending states, voice notes (the mic where the send button is while the field is empty) and the three-dots menu. The screen idea comes from OpenTune's P2PChatScreen.

package com.mochyy.mochymusic.ui.screens.social

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ListenTogetherUsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.listentogether.ListenTogetherClient
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.p2p.crypto.isHex64
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.social.ChatGroup
import com.mochyy.mochymusic.social.ChatMessage
import com.mochyy.mochymusic.social.ChatNotifier
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.VoicePlayer
import com.mochyy.mochymusic.social.VoiceRecorder
import com.mochyy.mochymusic.social.ChatState
import com.mochyy.mochymusic.social.GroupRules
import com.mochyy.mochymusic.social.SendStatus
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.LtRoutes
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.reportException
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

enum class InviteResult { OPEN_ROOM, JOINING, OTHER_ROOM }

@HiltViewModel
class SocialChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val repository: SocialRepository,
    private val listenTogether: ListenTogetherClient,
    private val feed: com.mochyy.mochymusic.social.SocialFeed,
    private val database: MusicDatabase,
) : ViewModel() {

    /** The key in the route (or the id of a group: a group chat is the same screen, see `social/group/{id}`). */
    val peer: String = (savedStateHandle.get<String>("pubkey") ?: savedStateHandle.get<String>("id"))?.lowercase().orEmpty()
    val valid: Boolean = peer.isHex64()

    private fun <T> Flow<T>.keep(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val messages: StateFlow<List<ChatMessage>> = repository.observeChat(peer).keep(emptyList())
    val chatState: StateFlow<ChatState?> = repository.observeChatState(peer).keep(null)
    val user: StateFlow<SocialUser?> = repository.observeProfile(peer).keep(null)
    val isBlocked: StateFlow<Boolean> = repository.blocked.map { peer in it }.keep(false)

    /** What this friend is listening to now (NIP-38), or null. */
    val status: StateFlow<com.mochyy.mochymusic.social.ListeningStatus?> = feed.statuses.map { it[peer] }.keep(null)
    val isMuted: StateFlow<Boolean> = repository.muted.map { peer in it }.keep(false)
    val offline: StateFlow<Boolean> = repository.offline

    /** The group, when this chat is one. */
    val group: StateFlow<ChatGroup?> = repository.observeGroup(peer).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repository.group(peer))
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val friends: StateFlow<List<String>> = repository.friends
    val me: StateFlow<String?> = repository.me
    val statuses: StateFlow<Map<String, com.mochyy.mochymusic.social.ListeningStatus>> = feed.statuses

    /** Covers to choose from when the name or cover of the group changes. */
    val covers = MutableStateFlow<List<String>>(emptyList())

    private val recorder = VoiceRecorder(context)
    private val voicePlayer = VoicePlayer(context)

    /** When the voice note being recorded began ([SystemClock.elapsedRealtime]), or null. */
    val recordingSince: StateFlow<Long?> = recorder.since

    /** The id of the voice note that plays now, and how far it is (0 to 1). */
    val playingVoice: StateFlow<String?> = voicePlayer.playing
    val voiceProgress: StateFlow<Float> = voicePlayer.position

    init {
        if (valid) {
            repository.start()
            viewModelScope.launch {
                repository.awaitReady()
                val members = repository.group(peer)?.members
                // a group has no profile of its own: the names and photos of its members are what is needed
                if (members == null) runCatching { repository.profile(peer) } else runCatching { repository.loadProfiles(members) }
            }
            viewModelScope.launch { runCatching { feed.refreshStatuses() } }
        }
    }

    fun send(text: String, song: ChatSong? = null, inviteCode: String? = null) {
        viewModelScope.launch { repository.sendChat(peer, text, song, inviteCode) }
    }

    /** False when the microphone cannot start. */
    fun startRecording(): Boolean {
        voicePlayer.stop()
        return recorder.start()
    }

    fun finishRecording(send: Boolean) {
        if (!send) {
            recorder.cancel()
            return
        }
        val clip = recorder.stop() ?: return
        viewModelScope.launch { repository.sendVoice(peer, clip) }
    }

    /** Plays or stops a voice note; [onFail] when its audio cannot be had. */
    fun toggleVoice(message: ChatMessage, onFail: () -> Unit) {
        if (playingVoice.value == message.id) {
            voicePlayer.stop()
            return
        }
        viewModelScope.launch {
            val file = repository.voiceFile(message)
            if (file == null) onFail() else voicePlayer.toggle(message.id, file)
        }
    }

    fun tickVoice() = voicePlayer.refresh()

    fun loadCovers() {
        if (covers.value.isNotEmpty()) return
        viewModelScope.launch { covers.value = recentCovers(database) }
    }

    fun renameGroup(name: String, cover: String) {
        viewModelScope.launch { repository.renameGroup(peer, name, cover) }
    }

    fun addToGroup(keys: List<String>) {
        viewModelScope.launch { repository.addToGroup(peer, keys) }
    }

    fun muteGroup(on: Boolean) = repository.muteGroup(peer, on)

    fun leaveGroup(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.leaveGroup(peer)
            onDone()
        }
    }

    /** "Join" in the group: plays the song some members listen to now. */
    fun playVideo(videoId: String, player: PlayerConnection?) {
        player?.playQueue(YouTubeQueue(WatchEndpoint(videoId = videoId)))
    }

    override fun onCleared() {
        recorder.cancel()
        voicePlayer.stop()
        super.onCleared()
    }

    fun retry(id: String) {
        viewModelScope.launch { repository.retryChat(peer, id) }
    }

    fun markRead() = repository.markChatRead(peer)

    fun accept() {
        viewModelScope.launch { repository.acceptChatRequest(peer) }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.deleteChatRequest(peer)
            onDone()
        }
    }

    fun mute(on: Boolean) {
        viewModelScope.launch { repository.mute(peer, on) }
    }

    suspend fun block() {
        repository.block(peer)
    }

    /** The Listen Together room I am in, if any. */
    fun currentRoomCode(): String? = listenTogether.roomState.value?.roomCode?.takeIf { it.isNotBlank() }

    /** Joins the room of an invitation (the room screen opens by itself when it is done). */
    suspend fun openInvite(code: String): InviteResult {
        val inRoom = listenTogether.roomState.value
        if (inRoom != null) return if (inRoom.roomCode.equals(code, ignoreCase = true)) InviteResult.OPEN_ROOM else InviteResult.OTHER_ROOM
        val name = context.dataStore.data.first()[ListenTogetherUsernameKey]?.takeIf { it.isNotBlank() }
            ?: repository.myProfile.value?.name?.takeIf { it.isNotBlank() }?.take(24)
            ?: context.getString(R.string.lt_default_name)
        listenTogether.joinRoom(code, name)
        return InviteResult.JOINING
    }

    /** Plays a shared song: the app looks it up by its id and starts it, like opening a YouTube link. */
    fun play(song: ChatSong, player: PlayerConnection?) {
        if (player == null) return
        viewModelScope.launch(Dispatchers.IO) {
            CatalogBackend.queue(listOf(song.videoId), null).onSuccess { queue ->
                withContext(Dispatchers.Main) {
                    player.playQueue(
                        YouTubeQueue(
                            WatchEndpoint(videoId = queue.firstOrNull()?.id),
                            queue.firstOrNull()?.toMediaMetadata(),
                        ),
                    )
                }
            }.onFailure { reportException(it) }
        }
    }
}

internal fun MediaMetadata.toChatSong(): ChatSong? =
    id.takeIf { it.isNotBlank() && !it.startsWith("LOCAL_") }?.let {
        ChatSong(it, title.take(200), artists.joinToString(", ") { a -> a.name }.take(200), thumbnailUrl?.takeIf { u -> u.startsWith("https://") })
    }

private sealed interface ChatRow {
    data class Day(val date: LocalDate) : ChatRow
    data class Msg(val message: ChatMessage) : ChatRow
}

/** The messages oldest first, with a separator before the first message of each day. */
private fun rowsOf(messages: List<ChatMessage>): List<ChatRow> {
    val rows = ArrayList<ChatRow>(messages.size + 8)
    var day: LocalDate? = null
    for (message in messages) {
        val date = dayOf(message.createdAt)
        if (date != day) {
            rows.add(ChatRow.Day(date))
            day = date
        }
        rows.add(ChatRow.Msg(message))
    }
    return rows
}

// ───────────────────────────── Screen ─────────────────────────────

@Composable
fun SocialChatScreen(navController: NavController, viewModel: SocialChatViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current
    val nowPlaying = player?.mediaMetadata?.collectAsState()?.value
    val peer = viewModel.peer
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val blocked by viewModel.isBlocked.collectAsStateWithLifecycle()
    val muted by viewModel.isMuted.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val group by viewModel.group.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val me by viewModel.me.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    // set when this chat is a group
    val g = group
    var showMembers by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }
    val name = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_user_short, peer.take(6))
    val rows = remember(messages) { rowsOf(messages) }
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showAttach by remember { mutableStateOf(false) }
    var askBlock by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Int?>(null) }
    val recordingSince by viewModel.recordingSince.collectAsStateWithLifecycle()
    val playingVoice by viewModel.playingVoice.collectAsStateWithLifecycle()
    val voiceProgress by viewModel.voiceProgress.collectAsStateWithLifecycle()
    var askMic by remember { mutableStateOf(false) }
    fun startRecord() {
        notice = if (viewModel.startRecording()) null else R.string.social_voice_record_failed
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecord() else notice = R.string.social_voice_denied
    }
    // while a note plays, its bar moves
    LaunchedEffect(playingVoice) {
        while (playingVoice != null) {
            viewModel.tickVoice()
            delay(100)
        }
    }

    // while this chat is open its messages do not make a notice, and what arrives counts as read
    DisposableEffect(peer) {
        ChatNotifier.activeChat = peer
        ChatNotifier.clear(context, peer)
        onDispose { if (ChatNotifier.activeChat == peer) ChatNotifier.activeChat = null }
    }
    LaunchedEffect(messages.size) {
        if (viewModel.valid) viewModel.markRead()
        // the list grows upwards from the bottom: stay at the newest message unless the person scrolled up to read
        if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }

    Column(Modifier.fillMaxSize().background(SocialColors.Ink)) {
        // top bar: back, the person (opens their profile), the three dots
        Box(modifier = Modifier.fillMaxWidth()) {
            val peerUser = user
            if (g == null && peerUser != null && (!peerUser.banner.isNullOrBlank() || !peerUser.bannerVideo.isNullOrBlank())) {
                FadedCoverMedia(
                    pubkey = peer,
                    imageUrl = peerUser.banner,
                    videoUrl = peerUser.bannerVideo,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 10.dp),
            ) {
                SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
                if (g != null) {
                    val others = g.members.filter { it != me }.joinToString(", ") { nameOfKey(context, profiles, it) }
                    GroupHeaderChip(g, stringResource(R.string.social_group_members_line, others), { showMembers = true }, Modifier.weight(1f))
                } else Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SocialColors.Glass)
                        .clickable(role = Role.Button) { navController.navigate(SocialRoutes.user(peer)) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    SocialAvatar(peer, name, user?.picture, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val live = status?.takeIf { it.isLive(com.mochyy.mochymusic.p2p.nostr.NostrEvent.now()) }
                        if (live != null) {
                            Text(stringResource(R.string.social_listening_now, live.text), style = socialTextStyle(12, color = SocialColors.Peach), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            user?.handle?.let { Text(it, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
                // a voice call: only with a friend in a chat of two, and never with someone blocked
                if (viewModel.valid && g == null && peer in friends && !blocked) {
                    SocialIconButton(R.drawable.call, stringResource(R.string.call_button_cd, name), { navController.navigate(com.mochyy.mochymusic.ui.screens.calls.CallRoutes.to(peer)) })
                    SocialIconButton(R.drawable.videocam, stringResource(R.string.call_button_video_cd, name), { navController.navigate(com.mochyy.mochymusic.ui.screens.calls.CallRoutes.to(peer, video = true)) })
                }
                if (viewModel.valid) SocialIconButton(R.drawable.more_vert, stringResource(R.string.social_more), { showMenu = true })
            }
        }
        OfflineBanner(offline, Modifier.padding(horizontal = 16.dp))

        if (!viewModel.valid) {
            Text(stringResource(R.string.social_invalid_user), style = socialTextStyle(16), modifier = Modifier.padding(24.dp))
            return@Column
        }

        // "playing in the group": the song some members listen to now
        if (g != null && !g.left) {
            val nowSec = com.mochyy.mochymusic.p2p.nostr.NostrEvent.now()
            val listening = statuses.values
                .filter { it.pubkey in g.members && it.pubkey != me && it.videoId != null && it.isLive(nowSec) }
                .sortedByDescending { it.createdAt }
            val top = listening.firstOrNull()
            val topId = top?.videoId
            if (top != null && topId != null) {
                val names = listening.filter { it.videoId == topId }.joinToString(", ") { nameOfKey(context, profiles, it.pubkey) }
                GroupNowPlaying(topId, top.text, names, { viewModel.playVideo(topId, player) }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
        }

        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(rows.asReversed(), key = { row -> if (row is ChatRow.Msg) row.message.id else "day-${(row as ChatRow.Day).date}" }) { row ->
                Box(Modifier.animateItem()) {
                    when (row) {
                        is ChatRow.Day -> DaySeparator(dayLabel(context, row.date))
                        is ChatRow.Msg -> if (row.message.call != null) CallLogCard(
                            log = row.message.call,
                            canCall = g == null && peer in friends && !blocked,
                            onCall = { navController.navigate(com.mochyy.mochymusic.ui.screens.calls.CallRoutes.to(peer, video = row.message.call.video)) },
                        ) else if (row.message.event != null) SystemLine(groupEventText(context, row.message, profiles)) else MessageBubble(
                            message = row.message,
                            name = if (g != null) nameOfKey(context, profiles, row.message.sender) else name,
                            authorKey = if (g != null && !row.message.fromMe) row.message.sender else null,
                            authorUser = if (g != null) profiles[row.message.sender] else null,
                            onPlay = { song -> viewModel.play(song, player) },
                            onJoin = { code ->
                                scope.launch {
                                    when (viewModel.openInvite(code)) {
                                        InviteResult.OPEN_ROOM -> navController.navigate(LtRoutes.Room)
                                        InviteResult.JOINING -> navController.navigate(LtRoutes.Entry)
                                        InviteResult.OTHER_ROOM -> notice = R.string.social_chat_other_room
                                    }
                                }
                            },
                            onRetry = { viewModel.retry(row.message.id) },
                            playingId = playingVoice,
                            voiceProgress = voiceProgress,
                            onVoice = { viewModel.toggleVoice(row.message) { notice = R.string.social_voice_unavailable } },
                        )
                    }
                }
            }
            // last in the code = first at the top of the screen
            item(key = "encrypted") { EncryptedNote() }
        }

        notice?.let {
            Text(
                stringResource(it),
                style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        when {
            g != null && g.left -> Text(
                stringResource(R.string.social_group_left_note),
                style = socialTextStyle(15, color = SocialColors.Soft),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ltBottomInset() + 12.dp),
            )
            blocked -> Text(
                stringResource(R.string.social_blocked_note),
                style = socialTextStyle(15, color = SocialColors.Soft),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ltBottomInset() + 12.dp),
            )
            chatState == ChatState.REQUEST -> RequestBar(
                name = name,
                onAccept = { viewModel.accept() },
                onDelete = { viewModel.delete { navController.popBackStack() } },
            )
            else -> InputBar(
                value = input,
                hint = if (g != null) R.string.social_group_input_hint else R.string.social_chat_message_hint,
                onValueChange = { input = it.take(com.mochyy.mochymusic.social.ChatCodec.TEXT_MAX) },
                onAttach = { showAttach = true },
                onSend = {
                    viewModel.send(input)
                    input = ""
                },
                recordingSince = recordingSince,
                onRecord = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecord() else askMic = true
                },
                onFinishRecording = { send -> viewModel.finishRecording(send) },
            )
        }
    }

    if (askMic) {
        AlertDialog(
            onDismissRequest = { askMic = false },
            title = { Text(stringResource(R.string.social_voice_perm_title)) },
            text = { Text(stringResource(R.string.social_voice_perm_body)) },
            confirmButton = { TextButton(onClick = { askMic = false; micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) { Text(stringResource(R.string.social_voice_perm_allow)) } },
            dismissButton = { TextButton(onClick = { askMic = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
    if (showMenu && g != null) {
        GroupMenuSheet(
            group = g,
            onDismiss = { showMenu = false },
            onMembers = { showMembers = true },
            onRename = { viewModel.loadCovers(); showRename = true },
            onAdd = { showAdd = true },
            onMute = { viewModel.muteGroup(!g.muted) },
            onLeave = { askLeave = true },
        )
    }
    if (showMembers && g != null) {
        GroupMembersSheet(g, me, profiles, { showMembers = false }, onOpen = { navController.navigate(SocialRoutes.user(it)) })
    }
    if (showRename && g != null) {
        GroupRenameDialog(g, covers, { showRename = false }) { newName, newCover -> viewModel.renameGroup(newName, newCover) }
    }
    if (showAdd && g != null) {
        GroupAddSheet(friends.filter { it !in g.members }, GroupRules.MAX_MEMBERS - g.members.size, profiles, { showAdd = false }) { viewModel.addToGroup(it) }
    }
    if (askLeave && g != null) {
        ConfirmSheet(
            icon = R.drawable.logout,
            title = stringResource(R.string.social_group_leave_title, g.name),
            points = listOf(
                R.drawable.check to stringResource(R.string.social_group_leave_1),
                R.drawable.check to stringResource(R.string.social_group_leave_2),
            ),
            confirm = stringResource(R.string.social_group_leave_confirm),
            onConfirm = {
                askLeave = false
                viewModel.leaveGroup { navController.popBackStack() }
            },
            onDismiss = { askLeave = false },
        )
    }
    if (showMenu && g == null) {
        ChatMenuSheet(
            name = name,
            muted = muted,
            onDismiss = { showMenu = false },
            onProfile = { navController.navigate(SocialRoutes.user(peer)) },
            onMute = { viewModel.mute(!muted) },
            onBlock = { askBlock = true },
            onReport = { navController.navigate(SocialRoutes.report(peer)) },
        )
    }
    if (showAttach) {
        AttachSheet(
            song = nowPlaying?.toChatSong(),
            roomCode = viewModel.currentRoomCode(),
            onDismiss = { showAttach = false },
            onSendSong = { song -> viewModel.send("", song = song) },
            onSendInvite = { code -> viewModel.send("", inviteCode = code) },
            onCreateRoom = { navController.navigate(LtRoutes.Create) },
        )
    }
    if (askBlock) {
        ConfirmSheet(
            icon = R.drawable.social_block,
            title = stringResource(R.string.social_block_title, name),
            points = listOf(
                R.drawable.check to stringResource(R.string.social_block_1),
                R.drawable.check to stringResource(R.string.social_block_2),
                R.drawable.check to stringResource(R.string.social_block_3),
                R.drawable.globe to stringResource(R.string.social_block_4),
                R.drawable.lock to stringResource(R.string.social_block_5),
            ),
            confirm = stringResource(R.string.social_block),
            onConfirm = {
                askBlock = false
                scope.launch {
                    viewModel.block()
                    navController.popBackStack()
                }
            },
            onDismiss = { askBlock = false },
        )
    }
}

// ───────────────────────────── Pieces ─────────────────────────────

@Composable
private fun DaySeparator(label: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = socialTextStyle(12, FontWeight.SemiBold, SocialColors.Soft),
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(SocialColors.Glass).padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

/** A change of a group ("Leo created the group"): a line in the middle, not a bubble. */
@Composable
private fun SystemLine(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = socialTextStyle(12, FontWeight.SemiBold, SocialColors.Soft),
            textAlign = TextAlign.Center,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(SocialColors.Glass).padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** A line of the call log: what happened, who started it, how long it lasted; "Call" on a missed one. */
@Composable
private fun CallLogCard(log: com.mochyy.mochymusic.social.CallLog, canCall: Boolean, onCall: () -> Unit) {
    val outcome = stringResource(
        when (log.outcome) {
            com.mochyy.mochymusic.social.CallOutcome.DONE -> if (log.video) R.string.call_log_video else R.string.call_log_voice
            com.mochyy.mochymusic.social.CallOutcome.MISSED -> if (log.video) R.string.call_log_video_missed else R.string.call_log_missed
            com.mochyy.mochymusic.social.CallOutcome.DECLINED -> R.string.call_log_declined
            com.mochyy.mochymusic.social.CallOutcome.NO_ANSWER -> R.string.call_log_no_answer
            com.mochyy.mochymusic.social.CallOutcome.BUSY -> R.string.call_log_busy
        },
    )
    val direction = stringResource(if (log.outgoing) R.string.call_log_outgoing else R.string.call_log_incoming)
    val base = if (log.outcome == com.mochyy.mochymusic.social.CallOutcome.DONE && log.seconds > 0) "$direction · ${log.clock}" else direction
    val detail = if (log.juntos) "$base · ${stringResource(R.string.call_log_juntos)}" else base
    val missed = log.outcome == com.mochyy.mochymusic.social.CallOutcome.MISSED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(SocialColors.Glass)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$outcome, $detail" },
    ) {
        Icon(painterResource(if (log.video) R.drawable.videocam else R.drawable.call), contentDescription = null, tint = if (missed) SocialColors.Danger else Color.White, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(outcome, style = socialTextStyle(15, FontWeight.Bold, if (missed) SocialColors.Danger else Color.White))
            Text(detail, style = socialTextStyle(13, color = SocialColors.Soft))
        }
        if (missed && canCall) {
            Text(
                stringResource(R.string.call_log_call_back),
                style = socialTextStyle(14, FontWeight.Bold, Color.Black),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .clickable(role = Role.Button, onClick = onCall)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
    }
}


@Composable
private fun EncryptedNote() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
    ) {
        Icon(painterResource(R.drawable.lock), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(6.dp))
        Text(stringResource(R.string.social_chat_encrypted), style = socialTextStyle(12, color = SocialColors.Soft), textAlign = TextAlign.Center)
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    name: String,
    authorKey: String? = null,
    authorUser: SocialUser? = null,
    onPlay: (ChatSong) -> Unit,
    onJoin: (String) -> Unit,
    onRetry: () -> Unit,
    playingId: String?,
    voiceProgress: Float,
    onVoice: () -> Unit,
) {
    val context = LocalContext.current
    val mine = message.fromMe
    val time = clockLabel(message.createdAt)
    val sender = if (mine) stringResource(R.string.social_you) else name
    val voice = message.voice
    val cd = if (voice != null) {
        pluralStringResource(R.plurals.social_voice_bubble_cd, voice.seconds, sender, voice.seconds, time)
    } else {
        stringResource(R.string.social_chat_bubble_cd, sender, ChatNotifier.preview(context, message), time)
    }
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val bubbleColor = if (mine) palette.pillActiveBg else palette.card
    val textColor = if (mine) palette.pillActiveText else palette.primary
    val shape = RoundedCornerShape(
        topStart = 22.dp,
        topEnd = 22.dp,
        bottomStart = if (mine) 22.dp else 6.dp,
        bottomEnd = if (mine) 6.dp else 22.dp,
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = if (authorKey != null) Alignment.Bottom else Alignment.Top,
    ) {
        // in a group: the photo of who wrote, and their name over the bubble
        if (authorKey != null) {
            SocialAvatar(authorKey, name, authorUser?.picture, 32.dp)
            Spacer(Modifier.size(8.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 300.dp)) {
            if (authorKey != null) {
                Text(
                    name,
                    style = socialTextStyle(12, FontWeight.SemiBold, SocialColors.Peach),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp, bottom = 3.dp).clearAndSetSemantics { },
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(shape)
                    .background(bubbleColor)
                    .padding(horizontal = if (message.text.isBlank()) 6.dp else 14.dp, vertical = if (message.text.isBlank()) 6.dp else 10.dp)
                    .semantics(mergeDescendants = true) { contentDescription = cd },
            ) {
                message.song?.let { SongCard(it, onClick = { onPlay(it) }) }
                message.invite?.let { code -> InviteCard(code, name, mine, onClick = { onJoin(code) }) }
                if (voice != null) {
                    val playing = playingId == message.id
                    VoiceCard(voice.clock, playing, if (playing) voiceProgress else 0f, mine, onClick = onVoice)
                }
                if (message.text.isNotBlank()) Text(message.text, style = socialTextStyle(16, FontWeight.Normal, textColor))
            }
            when (message.status) {
                SendStatus.FAILED -> Text(
                    stringResource(R.string.social_chat_not_sent),
                    style = socialTextStyle(12, FontWeight.SemiBold, SocialColors.Danger),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onRetry)
                        .padding(horizontal = 8.dp, vertical = 14.dp),
                )
                SendStatus.SENDING -> Text(
                    stringResource(R.string.social_chat_sending),
                    style = socialTextStyle(12, color = SocialColors.Soft),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
                SendStatus.SENT -> Text(
                    time,
                    style = socialTextStyle(12, color = SocialColors.Soft),
                    // the time is already in the spoken description of the bubble
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp).clearAndSetSemantics { },
                )
            }
        }
    }
}

@Composable
internal fun SongCard(song: ChatSong, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(6.dp),
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(fallbackBrush(song.videoId)),
            contentAlignment = Alignment.Center,
        ) {
            if (song.thumbnail != null) {
                AsyncImage(model = song.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(painterResource(R.drawable.music_note), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(song.title.ifBlank { song.videoId }, style = socialTextStyle(15, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (song.artist.isNotBlank()) Text(song.artist, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.play), contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
        }
    }
}

/** A voice note: play or pause, a progress bar and the length. */
@Composable
private fun VoiceCard(clock: String, playing: Boolean, progress: Float, mine: Boolean, onClick: () -> Unit) {
    val ink = if (mine) Color.Black else Color.White
    val label = stringResource(if (playing) R.string.social_voice_pause else R.string.social_voice_play)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.widthIn(min = 200.dp).heightIn(min = 48.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = 0.14f))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(if (playing) R.drawable.pause else R.drawable.play), contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        }
        Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(ink))
        }
        Text(clock, style = socialTextStyle(13, FontWeight.SemiBold, ink), modifier = Modifier.padding(end = 6.dp))
    }
}

@Composable
private fun InviteCard(code: String, name: String, mine: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF4B2C66), Color(0xFF241632))))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(R.drawable.group), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (mine) stringResource(R.string.social_chat_invite_mine) else stringResource(R.string.social_chat_invite_theirs, name),
                style = socialTextStyle(15, FontWeight.Bold),
            )
            Text(stringResource(R.string.social_chat_invite_room, code), style = socialTextStyle(13, color = SocialColors.Soft))
        }
        Box(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.social_chat_invite_enter), style = socialTextStyle(14, FontWeight.Bold, Color.Black))
        }
    }
}

@Composable
private fun InputBar(
    hint: Int,
    value: String,
    onValueChange: (String) -> Unit,
    onAttach: () -> Unit,
    onSend: () -> Unit,
    recordingSince: Long?,
    onRecord: () -> Unit,
    onFinishRecording: (send: Boolean) -> Unit,
) {
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (recordingSince != null) {
        RecordingBar(recordingSince, onFinishRecording, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = ltBottomInset() + 8.dp))
        return
    }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (imeOpen) 8.dp else ltBottomInset() + 8.dp),
    ) {
        SocialRoundIcon(R.drawable.add, stringResource(R.string.social_chat_attach), onAttach)
        TextField(
            value = value,
            onValueChange = onValueChange,
            maxLines = 5,
            placeholder = { Text(stringResource(hint), style = socialTextStyle(15, color = SocialColors.Soft)) },
            textStyle = socialTextStyle(16),
            shape = RoundedCornerShape(24.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SocialColors.Field,
                unfocusedContainerColor = SocialColors.Field,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Color.White,
            ),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        )
        val enabled = value.isNotBlank()
        val sendCd = stringResource(if (enabled) R.string.social_chat_send else R.string.social_voice_record)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(role = Role.Button, onClick = if (enabled) onSend else onRecord)
                .semantics { contentDescription = sendCd },
        ) {
            Icon(painterResource(if (enabled) R.drawable.send_chat else R.drawable.mic), contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
        }
    }
}

/** While a voice note is recorded: cancel, a red dot with the time, and send. It stops and sends by itself at 2 minutes. */
@Composable
private fun RecordingBar(since: Long, onFinish: (send: Boolean) -> Unit, modifier: Modifier) {
    var now by remember(since) { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(since) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            if (now - since >= com.mochyy.mochymusic.social.ChatCodec.VOICE_MAX_SECONDS * 1000L) {
                onFinish(true)
                break
            }
            delay(250)
        }
    }
    val seconds = ((now - since) / 1000L).toInt().coerceAtLeast(0)
    val clock = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    val recordingCd = stringResource(R.string.social_voice_recording, clock)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        SocialRoundIcon(R.drawable.close, stringResource(R.string.social_voice_cancel), { onFinish(false) })
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(SocialColors.Field)
                .padding(horizontal = 16.dp)
                .semantics { contentDescription = recordingCd },
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(SocialColors.Danger))
            Text(clock, style = socialTextStyle(16, FontWeight.SemiBold))
        }
        val sendCd = stringResource(R.string.social_voice_send)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(role = Role.Button) { onFinish(true) }
                .semantics { contentDescription = sendCd },
        ) {
            Icon(painterResource(R.drawable.send_chat), contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
        }
    }
}

/** A stranger wrote while only friends may: read it, then accept or delete. */
@Composable
private fun RequestBar(name: String, onAccept: () -> Unit, onDelete: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = ltBottomInset() + 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Glass)
            .padding(16.dp),
    ) {
        Text(stringResource(R.string.social_chat_request_body, name), style = socialTextStyle(15))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SocialButton(stringResource(R.string.social_accept), onAccept, modifier = Modifier.weight(1f))
            SocialButton(stringResource(R.string.social_chat_request_delete), onDelete, primary = false, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatMenuSheet(
    name: String,
    muted: Boolean,
    onDismiss: () -> Unit,
    onProfile: () -> Unit,
    onMute: () -> Unit,
    onBlock: () -> Unit,
    onReport: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = SocialColors.SheetSurface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
            Text(name, style = socialTextStyle(17, FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
            fun item(action: () -> Unit) = { onDismiss(); action() }
            SettingRow(stringResource(R.string.social_chat_view_profile), icon = R.drawable.person, onClick = item(onProfile))
            SettingRow(
                title = stringResource(if (muted) R.string.social_menu_unmute else R.string.social_menu_mute),
                description = stringResource(R.string.social_chat_mute_desc),
                icon = R.drawable.volume_off,
                onClick = item(onMute),
            )
            SettingRow(stringResource(R.string.social_block), icon = R.drawable.social_block, danger = true, onClick = item(onBlock))
            SettingRow(stringResource(R.string.social_report_title), icon = R.drawable.social_flag, danger = true, onClick = item(onReport))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttachSheet(
    song: ChatSong?,
    roomCode: String?,
    onDismiss: () -> Unit,
    onSendSong: (ChatSong) -> Unit,
    onSendInvite: (String) -> Unit,
    onCreateRoom: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = SocialColors.SheetSurface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
            SettingRow(
                title = stringResource(R.string.social_chat_send_song),
                description = song?.title?.ifBlank { null } ?: stringResource(R.string.social_chat_send_song_none),
                icon = R.drawable.music_note,
                onClick = song?.let { s -> { onDismiss(); onSendSong(s) } },
            )
            SettingRow(
                title = stringResource(R.string.social_chat_send_invite),
                description = if (roomCode != null) stringResource(R.string.social_chat_invite_room, roomCode) else stringResource(R.string.social_chat_send_invite_none),
                icon = R.drawable.group,
                onClick = { onDismiss(); if (roomCode != null) onSendInvite(roomCode) else onCreateRoom() },
            )
        }
    }
}
