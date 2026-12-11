// SocialHomeRow.kt: "your people" on top of Home (social inicio-boceto 2, 4, 5, 6): circles of friends who listen now, the one urgent pill,
// the sheet for a friend, the invitation when there is no account, and the chats button of the header. All of it is off with "Show on Home".

package com.mochyy.mochymusic.ui.screens.social

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.SocialHomeInviteClosedKey
import com.mochyy.mochymusic.constants.SocialHomeShowKey
import com.mochyy.mochymusic.constants.SocialHomeUrgentDismissedKey
import com.mochyy.mochymusic.listentogether.ListenTogetherClient
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.social.ChatGroup
import com.mochyy.mochymusic.social.ChatSummary
import com.mochyy.mochymusic.social.HomeSocialMode
import com.mochyy.mochymusic.social.HomeUrgent
import com.mochyy.mochymusic.social.ListeningStatus
import com.mochyy.mochymusic.social.PrivacySettings
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialHomeRules
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialRequest
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.calls.CallRoutes
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SocialHomeViewModel @Inject constructor(
    private val repository: SocialRepository,
    private val feed: SocialFeed,
    private val listenTogether: ListenTogetherClient,
) : ViewModel() {
    val me: StateFlow<String?> = repository.me
    val friends: StateFlow<List<String>> = repository.friends
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val statuses: StateFlow<Map<String, ListeningStatus>> = feed.statuses
    val hidden: StateFlow<Set<String>> = repository.hidden
    val groups: StateFlow<Map<String, ChatGroup>> = repository.groups
    val chats: StateFlow<List<ChatSummary>> = repository.chats
    val incoming: StateFlow<List<SocialRequest>> = repository.incomingRequests
    val unread: StateFlow<Int> = repository.unreadChats
    val privacy: StateFlow<PrivacySettings> = repository.privacy
    val nowPlaying = feed.nowPlaying

    init {
        // does nothing until there is a key: Home never opens a connection for someone who never used the network
        repository.start()
    }

    suspend fun refresh() {
        runCatching { feed.refreshStatuses() }
    }

    suspend fun loadProfiles(keys: Collection<String>) {
        if (keys.isNotEmpty()) runCatching { repository.loadProfiles(keys) }
    }

    /** "Listen with": when I am in a Listen Together room its invitation is sent to [peer] in their chat; without a room only their chat opens. */
    fun inviteToRoom(peer: String) {
        val code = listenTogether.roomState.value?.roomCode?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch { runCatching { repository.sendChat(peer, "", null, code) } }
    }
}

private fun homeName(user: SocialUser?, key: String, fallback: (String) -> String): String =
    user?.name?.takeIf { it.isNotBlank() } ?: fallback(key.take(6))

private fun coverOf(videoId: String?): String? = videoId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }

/** The top of Home. Draws nothing when "Show on Home" is off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialHomeRow(navController: NavController, modifier: Modifier = Modifier, viewModel: SocialHomeViewModel = hiltViewModel()) {
    val show by rememberPreference(SocialHomeShowKey, true)
    if (!show) return
    var inviteClosed by rememberPreference(SocialHomeInviteClosedKey, false)
    var dismissedAt by rememberPreference(SocialHomeUrgentDismissedKey, 0L)
    val me by viewModel.me.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val incoming by viewModel.incoming.collectAsStateWithLifecycle()
    val privacy by viewModel.privacy.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    var opened by remember { mutableStateOf<ListeningStatus?>(null) }

    // while Home is on screen, look at what friends play once a minute (never without a key)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hasAccount = me != null
    LaunchedEffect(lifecycle, hasAccount) {
        if (hasAccount) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refresh()
                delay(60_000L)
            }
        }
    }

    val now = NostrEvent.now()
    val circles = remember(statuses, friends, hidden, me, now / 30) { SocialHomeRules.friendCircles(statuses, friends, hidden, me, now) }
    val groupMusic = remember(groups, circles, me) { SocialHomeRules.groupsWithMusic(groups.values, circles, me) }
    val missed = remember(chats, groups, now / 30) { SocialHomeRules.missedCall(chats, groups.keys, now) }
    val urgent = remember(missed, incoming, dismissedAt) { SocialHomeRules.urgent(missed, incoming, dismissedAt) }
    val mode = SocialHomeRules.mode(true, hasAccount, inviteClosed, circles.isNotEmpty() || groupMusic.isNotEmpty())

    // names and photos of whoever is drawn
    val urgentKey = when (urgent) {
        is HomeUrgent.MissedCall -> urgent.peer
        is HomeUrgent.Requests -> urgent.first
        null -> null
    }
    val wanted = remember(circles, urgentKey) { (circles.map { it.pubkey } + listOfNotNull(urgentKey)).toSet() }
    LaunchedEffect(wanted) { viewModel.loadProfiles(wanted) }

    val context = LocalContext.current
    val fallback: (String) -> String = { context.getString(R.string.social_user_short, it) }

    Column(modifier) {
        when (mode) {
            HomeSocialMode.HIDDEN -> Unit
            HomeSocialMode.INVITE -> HomeInviteCard(
                onCreate = { navController.navigate(SocialRoutes.Welcome) },
                onClose = { inviteClosed = true },
            )
            HomeSocialMode.COMPACT -> CompactLine(friends.size) { navController.navigate(SocialRoutes.Friends) }
            HomeSocialMode.CIRCLES -> LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            ) {
                item(key = "me") {
                    val mine = nowPlaying?.takeIf { privacy.listeningOn }
                    val cd = if (mine != null) stringResource(R.string.social_home_me_cd, mine.title) else stringResource(R.string.social_home_share)
                    Circle(
                        cover = coverOf(mine?.videoId), ring = mine != null, fallbackKey = me.orEmpty(),
                        title = stringResource(R.string.social_you),
                        subtitle = mine?.title ?: stringResource(R.string.social_home_share),
                        cd = cd,
                        badge = { SocialAvatar(me.orEmpty(), homeName(me?.let { profiles[it] }, me.orEmpty(), fallback), me?.let { profiles[it]?.picture }, 24.dp) },
                        onClick = { if (mine != null) navController.navigate(SocialRoutes.Me) else navController.navigate(SocialRoutes.Settings) },
                    )
                }
                items(circles, key = { "f-${it.pubkey}" }) { status ->
                    val user = profiles[status.pubkey]
                    val name = homeName(user, status.pubkey, fallback)
                    val title = SocialHomeRules.title(status.text)
                    val artist = SocialHomeRules.artist(status.text)
                    Circle(
                        cover = coverOf(status.videoId), ring = true, fallbackKey = status.pubkey,
                        title = name, subtitle = title,
                        cd = if (artist.isNotEmpty()) stringResource(R.string.social_home_circle_cd, name, title, artist) else stringResource(R.string.social_listening_cd, name, title),
                        badge = { SocialAvatar(status.pubkey, name, user?.picture, 24.dp) },
                        onClick = { opened = status },
                    )
                }
                items(groupMusic, key = { "g-${it.group.id}" }) { gm ->
                    Circle(
                        cover = coverOf(gm.status.videoId), ring = true, fallbackKey = gm.group.id,
                        title = gm.group.name, subtitle = stringResource(R.string.social_home_group_playing),
                        cd = stringResource(R.string.social_home_group_cd, gm.group.name, SocialHomeRules.title(gm.status.text)),
                        badge = { GroupCover(gm.group.cover, gm.group.id, gm.group.name, 24.dp, 8.dp) },
                        onClick = { navController.navigate(SocialRoutes.group(gm.group.id)) },
                    )
                }
            }
        }
        if (mode == HomeSocialMode.CIRCLES || mode == HomeSocialMode.COMPACT) {
            urgent?.let { u ->
                val key = urgentKey.orEmpty()
                UrgentPill(
                    urgent = u,
                    key = key,
                    name = homeName(profiles[key], key, fallback),
                    picture = profiles[key]?.picture,
                    onAction = {
                        when (u) {
                            is HomeUrgent.MissedCall -> navController.navigate(CallRoutes.to(u.peer, u.video))
                            is HomeUrgent.Requests -> navController.navigate(SocialRoutes.Requests)
                        }
                    },
                    onDismiss = { dismissedAt = u.at },
                )
            }
        }
    }

    opened?.let { status ->
        FriendSheet(
            status = status,
            user = profiles[status.pubkey],
            nameFallback = fallback,
            onDismiss = { opened = null },
            onListenWith = { viewModel.inviteToRoom(status.pubkey); navController.navigate(SocialRoutes.chat(status.pubkey)) },
            onWrite = { navController.navigate(SocialRoutes.chat(status.pubkey)) },
            onCall = { navController.navigate(CallRoutes.to(status.pubkey)) },
        )
    }
}

/** A round cover with a ring, a small badge at the bottom right, the name and the song. At least 48 dp, text from 12 sp. */
@Composable
private fun Circle(
    cover: String?,
    ring: Boolean,
    fallbackKey: String,
    title: String,
    subtitle: String,
    cd: String,
    badge: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd },
    ) {
        Box(Modifier.size(70.dp)) {
            Box(
                Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(if (ring) SocialColors.Peach else SocialColors.Glass)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(fallbackBrush(fallbackKey)),
            ) {
                if (cover != null) {
                    // decoded at the size it is drawn, not as a full picture
                    AsyncImage(
                        model = remember(cover) { ImageRequest.Builder(context).data(cover).size(160, 160).build() },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(28.dp).clip(CircleShape).background(SocialColors.Ink).padding(2.dp),
                contentAlignment = Alignment.Center,
            ) { badge() }
        }
        Text(title, style = socialTextStyle(12, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Text(subtitle, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Nobody listens: one line that opens Friends. */
@Composable
private fun CompactLine(friends: Int, onClick: () -> Unit) {
    val text = stringResource(R.string.social_home_compact, pluralStringResource(R.plurals.social_friends_count, friends, friends))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Field)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Text(text, style = socialTextStyle(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(painterResource(R.drawable.navigate_next), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp))
    }
}

/** The most important thing: a missed call (with a button to call back) or friend requests. */
@Composable
private fun UrgentPill(urgent: HomeUrgent, key: String, name: String, picture: String?, onAction: () -> Unit, onDismiss: () -> Unit) {
    val title: String
    val detail: String
    when (urgent) {
        is HomeUrgent.MissedCall -> {
            title = stringResource(if (urgent.video) R.string.social_home_missed_video else R.string.social_home_missed, name)
            detail = DateUtils.getRelativeTimeSpanString(urgent.at * 1000L, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        }
        is HomeUrgent.Requests -> {
            title = if (urgent.count == 1) stringResource(R.string.social_home_request, name) else pluralStringResource(R.plurals.social_requests_waiting, urgent.count, urgent.count)
            detail = ""
        }
    }
    val callBackCd = stringResource(R.string.social_home_call_back) + ": " + name
    val dismissCd = stringResource(R.string.social_home_dismiss) + ": " + title
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Field)
            .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
    ) {
        SocialAvatar(key, name, picture, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = socialTextStyle(14, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1)
        }
        if (urgent is HomeUrgent.MissedCall) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2EAD6B))
                    .clickable(role = Role.Button, onClick = onAction)
                    .semantics { contentDescription = callBackCd },
            ) { Icon(painterResource(R.drawable.call), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        } else {
            SocialPill(stringResource(R.string.social_home_see), onAction, primary = true)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss)
                .semantics { contentDescription = dismissCd },
        ) { Icon(painterResource(R.drawable.close), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(18.dp)) }
    }
}

/** No account: an invitation that can be closed for good. */
@Composable
private fun HomeInviteCard(onCreate: () -> Unit, onClose: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(SocialColors.Field),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.social_home_invite_title), style = socialTextStyle(20, FontWeight.Bold), modifier = Modifier.padding(end = 40.dp))
            Text(stringResource(R.string.social_home_invite_body), style = socialTextStyle(13, color = SocialColors.Soft))
            SocialButton(stringResource(R.string.social_home_invite_button), onCreate, modifier = Modifier.fillMaxWidth())
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClose),
        ) { Icon(painterResource(R.drawable.close), contentDescription = stringResource(R.string.social_home_invite_hide), tint = SocialColors.Soft, modifier = Modifier.size(18.dp)) }
    }
}

/** What opens when a friend's circle is tapped: their song and four ways to go on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendSheet(
    status: ListeningStatus,
    user: SocialUser?,
    nameFallback: (String) -> String,
    onDismiss: () -> Unit,
    onListenWith: () -> Unit,
    onWrite: () -> Unit,
    onCall: () -> Unit,
) {
    val name = homeName(user, status.pubkey, nameFallback)
    val player = LocalPlayerConnection.current
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = Color(0xFF1A1A1C),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(fallbackBrush(status.pubkey))) {
                    coverOf(status.videoId)?.let { url ->
                        AsyncImage(
                            model = remember(url) { ImageRequest.Builder(context).data(url).size(160, 160).build() },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(64.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(SocialHomeRules.title(status.text), style = socialTextStyle(18, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val artist = SocialHomeRules.artist(status.text)
                    if (artist.isNotEmpty()) Text(artist, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.social_home_sheet_now, name), style = socialTextStyle(13, color = SocialColors.Peach), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            SettingRow(
                title = stringResource(R.string.social_home_listen_with, name),
                description = stringResource(R.string.social_home_listen_with_desc),
                icon = R.drawable.group,
                onClick = { onDismiss(); onListenWith() },
            )
            status.videoId?.let { id ->
                SettingRow(
                    title = stringResource(R.string.social_home_play_only),
                    description = stringResource(R.string.social_home_play_only_desc),
                    icon = R.drawable.play,
                    onClick = { onDismiss(); player?.playQueue(YouTubeQueue(WatchEndpoint(videoId = id))) },
                )
            }
            SettingRow(
                title = stringResource(R.string.social_home_write),
                description = stringResource(R.string.social_home_write_desc),
                icon = R.drawable.social_messages,
                onClick = { onDismiss(); onWrite() },
            )
            SettingRow(
                title = stringResource(R.string.social_home_call),
                description = stringResource(R.string.social_home_call_desc),
                icon = R.drawable.call,
                onClick = { onDismiss(); onCall() },
            )
        }
    }
}

/** The chats button of Home's header, with unread messages. Nothing without an account or with "Show on Home" off. */
@Composable
fun SocialHomeChatsButton(navController: NavController, viewModel: SocialHomeViewModel = hiltViewModel()) {
    val show by rememberPreference(SocialHomeShowKey, true)
    val me by viewModel.me.collectAsStateWithLifecycle()
    val unread by viewModel.unread.collectAsStateWithLifecycle()
    if (!show || me == null) return
    val cd = stringResource(
        R.string.social_home_chats_cd,
        if (unread > 0) pluralStringResource(R.plurals.social_chats_unread, unread, unread) else stringResource(R.string.social_chats_title),
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) { navController.navigate(SocialRoutes.Chats) }
            .semantics { contentDescription = cd },
    ) {
        Icon(painterResource(R.drawable.chat_msg), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        if (unread > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 0.dp)
                    .heightIn(min = 18.dp)
                    .widthIn(min = 18.dp)
                    .clip(CircleShape)
                    .background(SocialColors.Peach)
                    .padding(horizontal = 4.dp),
            ) { Text(if (unread > 9) "9+" else unread.toString(), style = socialTextStyle(12, FontWeight.Bold, Color.Black)) }
        }
    }
}
