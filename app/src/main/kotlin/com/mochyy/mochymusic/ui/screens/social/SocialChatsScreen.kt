// SocialChatsScreen.kt: the Chats list with chat requests (social2-boceto 1) and, above the list, the strip of friends who
// are listening to something now (NIP-38 statuses read by SocialFeed).

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ChatGroup
import com.mochyy.mochymusic.social.ChatHit
import com.mochyy.mochymusic.social.ChatNotifier
import com.mochyy.mochymusic.social.ChatSearchResult
import com.mochyy.mochymusic.social.ChatSummary
import com.mochyy.mochymusic.social.ListeningStatus
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class SocialChatsViewModel @Inject constructor(
    private val repository: SocialRepository,
    private val feed: SocialFeed,
) : ViewModel() {
    val chats: StateFlow<List<ChatSummary>> = repository.chats
    val requests: StateFlow<List<ChatSummary>> = repository.chatRequests
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val groups: StateFlow<Map<String, ChatGroup>> = repository.groups
    val offline: StateFlow<Boolean> = repository.offline
    val me: StateFlow<String?> = repository.me
    val myProfile: StateFlow<SocialUser?> = repository.myProfile

    /** Friends listening to something now, by key. */
    val statuses: StateFlow<Map<String, ListeningStatus>> = feed.statuses

    suspend fun refreshStatuses() {
        runCatching { feed.refreshStatuses() }
    }

    init {
        repository.start()
        // names and photos of the people in the lists
        viewModelScope.launch {
            // a group has no profile to load (its members' are loaded when it is opened)
            combine(chats, requests) { c, r -> (c + r).map { it.peer }.filter { repository.group(it) == null }.toSet() }
                .collectLatest { peers -> runCatching { repository.loadProfiles(peers) } }
        }
    }

    /** Chats, friends and messages that match [query]. */
    fun search(query: String, nameOf: (String) -> String): ChatSearchResult = repository.searchChats(query, nameOf)

    fun accept(peer: String) {
        viewModelScope.launch { repository.acceptChatRequest(peer) }
    }

    fun delete(peer: String) {
        viewModelScope.launch { repository.deleteChatRequest(peer) }
    }
}

// ───────────────────────────── Time helpers (shared with the chat screen) ─────────────────────────────

private fun zoned(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault())

/** 12-hour clock, like "2:14 p.m.". */
internal fun clockLabel(seconds: Long): String =
    zoned(seconds).format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

/** For the list: the time today, "Yesterday", the weekday this week, otherwise dd/MMM/yyyy. */
internal fun listTimeLabel(context: Context, seconds: Long): String {
    val date = zoned(seconds).toLocalDate()
    val today = LocalDate.now()
    return when {
        date == today -> clockLabel(seconds)
        date == today.minusDays(1) -> context.getString(R.string.social_chat_yesterday)
        date.isAfter(today.minusDays(7)) -> date.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
        else -> date.format(DateTimeFormatter.ofPattern("dd/MMM/yyyy", Locale.getDefault()))
    }
}

/** For the day separators in a chat: "Today", "Yesterday" or dd/MMM/yyyy. */
internal fun dayLabel(context: Context, date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> context.getString(R.string.social_chat_today)
        today.minusDays(1) -> context.getString(R.string.social_chat_yesterday)
        else -> date.format(DateTimeFormatter.ofPattern("dd/MMM/yyyy", Locale.getDefault()))
    }
}

internal fun dayOf(seconds: Long): LocalDate = zoned(seconds).toLocalDate()

// ───────────────────────────── Screen ─────────────────────────────

@Composable
fun SocialChatsScreen(navController: NavController, viewModel: SocialChatsViewModel = hiltViewModel()) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val requests by viewModel.requests.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val meKey by viewModel.me.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    // it is worked out again when the text, the chats or the names change (new messages show up while searching)
    val found = remember(query, chats, requests, profiles, groups) {
        if (query.isBlank()) {
            null
        } else {
            viewModel.search(query) { peer ->
                groups[peer]?.name ?: profiles[peer]?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, peer.take(6))
            }
        }
    }
    // while the screen is on, look at what friends play once a minute
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refreshStatuses()
                kotlinx.coroutines.delay(60_000L)
            }
        }
    }

    // a chat opens by what it is: a person or a group
    fun openChat(peer: String) = navController.navigate(if (peer in groups) SocialRoutes.group(peer) else SocialRoutes.chat(peer))

    Column(Modifier.fillMaxSize().background(SocialColors.Ink)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
            SocialHeading(stringResource(R.string.social_chats_title), Modifier.weight(1f), size = 30)
            SocialIconButton(R.drawable.group_add, stringResource(R.string.social_group_new), { navController.navigate(SocialRoutes.GroupNew) })
            // a new chat starts from a friend
            SocialIconButton(R.drawable.edit, stringResource(R.string.social_chats_new), { navController.navigate(SocialRoutes.Friends) })
        }
        if (meKey != null) {
            val myName = myProfile?.name?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.social_user_short, meKey!!.take(6))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(com.mochyy.mochymusic.ui.theme.AppThemeState.palette.card)
                    .clickable(role = Role.Button) { navController.navigate(SocialRoutes.Me) },
            ) {
                if (!myProfile?.banner.isNullOrBlank() || !myProfile?.bannerVideo.isNullOrBlank()) {
                    FadedCoverMedia(
                        pubkey = meKey.orEmpty(),
                        imageUrl = myProfile?.banner,
                        videoUrl = myProfile?.bannerVideo,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                ) {
                    SocialAvatar(meKey.orEmpty(), myName, myProfile?.picture, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(myName, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        myProfile?.handle?.let {
                            Text(it, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Icon(
                        painter = painterResource(R.drawable.arrow_forward),
                        contentDescription = null,
                        tint = SocialColors.Soft,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        SearchField(query, { query = it.take(100) }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        OfflineBanner(offline, Modifier.padding(horizontal = 16.dp))
        if (found != null) {
            SearchResults(found, profiles, context, Modifier.weight(1f), onOpen = { openChat(it) }, groups = groups)
        } else {
        ListeningStrip(statuses, profiles, onOpen = { navController.navigate(SocialRoutes.chat(it)) })
        if (chats.isEmpty() && requests.isEmpty()) {
            EmptyChats(onFriends = { navController.navigate(SocialRoutes.Friends) })
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (requests.isNotEmpty()) {
                    item(key = "requests-label") {
                        SocialSectionLabel(stringResource(R.string.social_chat_requests_title))
                    }
                    items(requests, key = { "request-${it.peer}" }) { summary ->
                        Column {
                            ChatRow(summary, profiles[summary.peer], context, onClick = { openChat(summary.peer) })
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 66.dp, bottom = 8.dp)) {
                                SocialPill(stringResource(R.string.social_accept), { viewModel.accept(summary.peer) }, primary = true)
                                SocialPill(stringResource(R.string.social_chat_request_delete), { viewModel.delete(summary.peer) })
                            }
                        }
                    }
                    if (chats.isNotEmpty()) item(key = "chats-label") { SocialSectionLabel(stringResource(R.string.social_chats_title)) }
                }
                items(chats, key = { "chat-${it.peer}" }) { summary ->
                    Box(Modifier.animateItem()) {
                        ChatRow(summary, profiles[summary.peer], context, onClick = { openChat(summary.peer) }, group = groups[summary.peer], profiles = profiles)
                    }
                }
            }
        }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ltBottomInset() + 12.dp),
        ) {
            Icon(painterResource(R.drawable.lock), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.social_chats_encrypted), style = socialTextStyle(13, color = SocialColors.Soft), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.social_chats_search_hint), style = socialTextStyle(15, color = SocialColors.Soft)) },
        leadingIcon = { Icon(painterResource(R.drawable.search_outline), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp)) },
        trailingIcon = {
            if (value.isNotEmpty()) SocialIconButton(R.drawable.close, stringResource(R.string.social_chats_search_clear), { onValueChange("") })
        },
        textStyle = socialTextStyle(16),
        shape = RoundedCornerShape(24.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = SocialColors.Field,
            unfocusedContainerColor = SocialColors.Field,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Color.White,
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    )
}

/** What the search found: people first (chats, then friends with no chat), then messages with the piece of text that matched. */
@Composable
private fun SearchResults(
    result: ChatSearchResult,
    profiles: Map<String, SocialUser>,
    context: Context,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    groups: Map<String, ChatGroup>,
) {
    if (result.people.isEmpty() && result.hits.isEmpty()) {
        Text(
            stringResource(R.string.social_chats_search_empty),
            style = socialTextStyle(15, color = SocialColors.Soft),
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth().padding(32.dp),
        )
        return
    }
    LazyColumn(modifier = modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        if (result.people.isNotEmpty()) {
            item(key = "search-people-label") { SocialSectionLabel(stringResource(R.string.social_chats_search_people)) }
            items(result.people, key = { "search-person-${it.peer}" }) { summary ->
                ChatRow(summary, profiles[summary.peer], context, onClick = { onOpen(summary.peer) }, group = groups[summary.peer], profiles = profiles)
            }
        }
        if (result.hits.isNotEmpty()) {
            item(key = "search-messages-label") { SocialSectionLabel(stringResource(R.string.social_chats_search_messages)) }
            items(result.hits, key = { "search-hit-${it.peer}-${it.message.id}" }) { hit ->
                HitRow(hit, profiles[hit.peer], context, onClick = { onOpen(hit.peer) }, group = groups[hit.peer])
            }
        }
    }
}

@Composable
private fun HitRow(hit: ChatHit, user: SocialUser?, context: Context, onClick: () -> Unit, group: ChatGroup? = null) {
    val name = group?.name ?: user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_user_short, hit.peer.take(6))
    val time = listTimeLabel(context, hit.message.createdAt)
    val cd = stringResource(R.string.social_chat_row_cd, name, hit.snippet, time)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(vertical = 6.dp),
    ) {
        if (group != null) GroupCover(group.cover, group.id, group.name, 44.dp, 15.dp) else SocialAvatar(hit.peer, name, user?.picture, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = socialTextStyle(15, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hit.snippet, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(time, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1)
    }
}

/** Friends who are listening to something now: photo with a ring, name and the song. Nothing is drawn when nobody is. */
@Composable
private fun ListeningStrip(statuses: Map<String, ListeningStatus>, profiles: Map<String, SocialUser>, onOpen: (String) -> Unit) {
    val now = com.mochyy.mochymusic.p2p.nostr.NostrEvent.now()
    val live = statuses.values.filter { it.isLive(now) }.sortedByDescending { it.createdAt }
    if (live.isEmpty()) return
    androidx.compose.foundation.lazy.LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        items(live, key = { "listening-${it.pubkey}" }) { status ->
            val user = profiles[status.pubkey]
            val name = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_user_short, status.pubkey.take(6))
            val cd = stringResource(R.string.social_listening_cd, name, status.text)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .animateItem()
                    .width(76.dp)
                    .heightIn(min = 48.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { onOpen(status.pubkey) }
                    .semantics(mergeDescendants = true) { contentDescription = cd },
            ) {
                Box(Modifier.clip(CircleShape).background(SocialColors.Peach).padding(3.dp).clip(CircleShape).background(SocialColors.Ink).padding(3.dp)) {
                    SocialAvatar(status.pubkey, name, user?.picture, 56.dp)
                }
                Text(name, style = socialTextStyle(13, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(status.text, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ChatRow(
    summary: ChatSummary,
    user: SocialUser?,
    context: Context,
    onClick: () -> Unit,
    group: ChatGroup? = null,
    profiles: Map<String, SocialUser> = emptyMap(),
) {
    val name = group?.name ?: user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_user_short, summary.peer.take(6))
    val last = summary.last
    val preview = last?.let {
        val body = ChatNotifier.preview(context, it)
        when {
            it.fromMe -> stringResource(R.string.social_chat_you_prefix, body)
            // in a group, who wrote goes before the text ("Ana: Esa sí")
            group != null && it.event == null -> stringResource(R.string.social_group_row_preview, nameOfKey(context, profiles, it.sender), body)
            else -> body
        }
    }.orEmpty()
    val time = last?.let { listTimeLabel(context, it.createdAt) }.orEmpty()
    val cd = stringResource(if (summary.unread > 0) R.string.social_chat_row_unread_cd else R.string.social_chat_row_cd, name, preview, time)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(vertical = 6.dp),
    ) {
        if (group != null) GroupCover(group.cover, group.id, group.name, 54.dp, 18.dp) else SocialAvatar(summary.peer, name, user?.picture, 54.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(preview, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1)
            if (summary.unread > 0) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.size(12.dp).clip(CircleShape).background(SocialColors.Peach))
            }
        }
    }
}

@Composable
private fun EmptyChats(onFriends: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp).heightIn(min = 320.dp),
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(SocialColors.Glass), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.social_messages), contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.social_chats_empty_title),
            style = socialTextStyle(20, FontWeight.ExtraBold),
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.social_chats_empty_body), style = socialTextStyle(15, color = SocialColors.Soft), textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        SocialButton(stringResource(R.string.social_chats_empty_action), onFriends, icon = R.drawable.group)
    }
}
