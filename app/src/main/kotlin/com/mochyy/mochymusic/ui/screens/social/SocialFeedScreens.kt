/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// SocialFeedScreens.kt: the wall (social2-boceto 3), a post with its comments (4) and writing a post (5).
// The data comes from SocialFeed; nothing here talks to the network.

package com.mochyy.mochymusic.ui.screens.social

import com.mochyy.mochymusic.ui.component.SkeletonPullBar
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.FeedItem
import com.mochyy.mochymusic.social.PostCodec
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialPost
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.social.ThreadItem
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@StringRes
private fun noticeFor(result: ActionResult): Int? = when (result) {
    ActionResult.OK -> null
    ActionResult.OFFLINE -> R.string.social_saved_offline
    ActionResult.REJECTED -> R.string.social_failed
}

// ───────────────────────────── 3. The wall ─────────────────────────────

@HiltViewModel
class SocialFeedViewModel @Inject constructor(
    private val repository: SocialRepository,
    private val feed: SocialFeed,
) : ViewModel() {
    val me: StateFlow<String?> = repository.me
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val items: StateFlow<List<FeedItem>> = feed.items
    val refreshing: StateFlow<Boolean> = feed.refreshing
    val loadingMore: StateFlow<Boolean> = feed.loadingMore
    val endReached: StateFlow<Boolean> = feed.endReached
    val offline: StateFlow<Boolean> = repository.offline
    val unseen: StateFlow<Boolean> = feed.hasUnseen
    val statuses = feed.statuses
    val friends = repository.friends

    suspend fun likedByMe() = feed.likedByMe()

    fun observePost(postId: String): Flow<FeedItem?> = feed.observePost(postId)

    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice.asStateFlow()

    init {
        repository.start()
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { feed.refresh() }
    }

    fun loadMore() {
        viewModelScope.launch { feed.loadMore() }
    }

    fun like(post: SocialPost, liked: Boolean) {
        viewModelScope.launch { _notice.value = noticeFor(runCatching { feed.setLiked(post, liked) }.getOrDefault(ActionResult.REJECTED)) }
    }

    fun delete(id: String) {
        viewModelScope.launch { _notice.value = noticeFor(runCatching { feed.deletePost(id) }.getOrDefault(ActionResult.REJECTED)) }
    }

    fun mute(pubkey: String) {
        viewModelScope.launch { repository.mute(pubkey, true) }
    }

    suspend fun block(pubkey: String) {
        repository.block(pubkey)
    }
}

@Composable
fun SocialFeedScreen(navController: NavController, viewModel: SocialFeedViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val me by viewModel.me.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val loadingMore by viewModel.loadingMore.collectAsStateWithLifecycle()
    val endReached by viewModel.endReached.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val unseen by viewModel.unseen.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<FeedItem?>(null) }
    var askDelete by remember { mutableStateOf<FeedItem?>(null) }
    var askBlock by remember { mutableStateOf<FeedItem?>(null) }
    val listState = rememberLazyListState()
    // near the last post: ask for older ones
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, loadingMore, endReached, items.size) {
        if (nearEnd && items.isNotEmpty() && !loadingMore && !endReached) viewModel.loadMore()
    }

    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(palette.page)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
            SocialHeading(stringResource(R.string.social_feed_title), Modifier.weight(1f), size = 30)
            SocialIconButton(R.drawable.add, stringResource(R.string.social_compose_title), { navController.navigate(SocialRoutes.Compose) })
            Box {
                SocialIconButton(
                    R.drawable.notification,
                    stringResource(if (unseen) R.string.social_activity_cd_new else R.string.social_activity_title),
                    { navController.navigate(SocialRoutes.Activity) },
                )
                if (unseen) {
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(12.dp).clip(CircleShape).background(SocialColors.Peach))
                }
            }
        }
        OfflineBanner(offline, Modifier.padding(horizontal = 16.dp))
        notice?.let {
            Text(
                stringResource(it),
                style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing,
            state = pullState,
            indicator = { SkeletonPullBar(pullState, refreshing, Modifier.align(Alignment.TopCenter)) },
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = ltBottomInset() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "stories") {
                    StoriesRow(
                        me = me,
                        profiles = profiles,
                        friends = friends.toSet(),
                        statuses = statuses,
                        onCompose = { navController.navigate(SocialRoutes.Compose) },
                        onOpenUser = { pk -> navController.navigate(SocialRoutes.user(pk)) },
                    )
                }
                when {
                    items.isEmpty() && refreshing -> item(key = "loading") { FeedLoading() }
                    items.isEmpty() && offline -> item(key = "offline") { FeedMessage(R.string.social_feed_offline_title, R.string.social_feed_offline_body, R.string.social_retry, R.drawable.refresh) { viewModel.refresh() } }
                    items.isEmpty() -> item(key = "empty") {
                        FeedMessage(R.string.social_feed_empty_title, R.string.social_feed_empty_body, R.string.social_feed_empty_action, R.drawable.group) { navController.navigate(SocialRoutes.Add) }
                    }
                    else -> {
                        items(items, key = { it.post.id }) { item ->
                            val author = profiles[item.post.author]
                            WallPostCard(
                                item = item,
                                user = author,
                                onOpen = { navController.navigate(SocialRoutes.post(item.post.id)) },
                                onOpenAuthor = { navController.navigate(SocialRoutes.user(item.post.author)) },
                                onLike = { viewModel.like(item.post, !item.liked) },
                                onComment = { navController.navigate(SocialRoutes.post(item.post.id)) },
                                onShare = { sharePost(context, item) },
                                onPlay = { song -> scope.playSong(song, player) },
                                onMenu = { menuFor = item },
                                modifier = Modifier.animateItem(),
                            )
                        }
                        item(key = "footer") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                when {
                                    loadingMore -> SkeletonRows(color = palette.ink)
                                    endReached -> Text(stringResource(R.string.social_feed_end), style = socialTextStyle(13, color = SocialColors.Soft))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    menuFor?.let { item ->
        val mine = item.post.author == me
        val name = nameOf(profiles[item.post.author], item.post.author, context)
        PostMenuSheet(
            name = name,
            mine = mine,
            onDismiss = { menuFor = null },
            onDelete = { askDelete = item },
            onProfile = { navController.navigate(SocialRoutes.user(item.post.author)) },
            onMute = { viewModel.mute(item.post.author) },
            onBlock = { askBlock = item },
            onReport = { navController.navigate(SocialRoutes.report(item.post.author)) },
        )
    }
    askDelete?.let { item ->
        DeletePostSheet(onConfirm = { askDelete = null; viewModel.delete(item.post.id) }, onDismiss = { askDelete = null })
    }
    askBlock?.let { item ->
        BlockSheet(
            name = nameOf(profiles[item.post.author], item.post.author, context),
            onConfirm = {
                askBlock = null
                scope.launch { viewModel.block(item.post.author) }
            },
            onDismiss = { askBlock = null },
        )
    }
}

/** "What are you listening to?": opens the compose screen; the note icon attaches the song that is playing. */
@Composable
private fun ComposerBar(me: String?, user: SocialUser?, onOpen: () -> Unit, onWithSong: () -> Unit) {
    val name = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_you)
    val songCd = stringResource(R.string.social_feed_compose_song_cd)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(SocialColors.Glass)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(start = 10.dp, end = 4.dp),
    ) {
        SocialAvatar(me.orEmpty(), name, user?.picture, 40.dp)
        Text(stringResource(R.string.social_feed_compose_hint), style = socialTextStyle(16, color = SocialColors.Soft), modifier = Modifier.weight(1f))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onWithSong)
                .semantics { contentDescription = songCd },
        ) {
            Icon(painterResource(R.drawable.music_note), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun FeedLoading() {
    val label = stringResource(R.string.social_feed_loading)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 200.dp).semantics { contentDescription = label; liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        SkeletonRows(color = Color.White)
    }
}

@Composable
private fun FeedMessage(@StringRes title: Int, @StringRes body: Int, @StringRes action: Int, icon: Int, onAction: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 280.dp),
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(SocialColors.Glass), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.music_note), contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(title), style = socialTextStyle(20, FontWeight.ExtraBold), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(6.dp))
        Text(stringResource(body), style = socialTextStyle(15, color = SocialColors.Soft), textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        SocialButton(stringResource(action), onAction, icon = icon)
    }
}

// ───────────────────────────── 4. A post and its comments ─────────────────────────────

@HiltViewModel
class SocialPostViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SocialRepository,
    private val feed: SocialFeed,
) : ViewModel() {
    val id: String = savedStateHandle.get<String>("id")?.lowercase().orEmpty()

    private fun <T> Flow<T>.keep(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val item: StateFlow<FeedItem?> = feed.observePost(id).keep(null)
    val thread: StateFlow<List<ThreadItem>> = feed.observeThread(id).keep(emptyList())
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val me: StateFlow<String?> = repository.me
    val offline: StateFlow<Boolean> = repository.offline

    private val _loaded = MutableStateFlow(false)

    /** True once the post was asked for (it may still be missing: deleted, or the relays do not have it). */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice.asStateFlow()

    init {
        repository.start()
        viewModelScope.launch {
            runCatching { feed.openPost(id) }
            _loaded.value = true
        }
    }

    fun like(post: SocialPost, liked: Boolean) {
        viewModelScope.launch { _notice.value = noticeFor(runCatching { feed.setLiked(post, liked) }.getOrDefault(ActionResult.REJECTED)) }
    }

    fun comment(post: SocialPost, text: String) {
        viewModelScope.launch { _notice.value = noticeFor(runCatching { feed.comment(post, text) }.getOrDefault(ActionResult.REJECTED)) }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            _notice.value = noticeFor(runCatching { feed.deletePost(id) }.getOrDefault(ActionResult.REJECTED))
            onDone()
        }
    }

    fun mute(pubkey: String) {
        viewModelScope.launch { repository.mute(pubkey, true) }
    }

    suspend fun block(pubkey: String) {
        repository.block(pubkey)
    }
}

@Composable
fun SocialPostScreen(navController: NavController, viewModel: SocialPostViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val item by viewModel.item.collectAsStateWithLifecycle()
    val thread by viewModel.thread.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val me by viewModel.me.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var askBlock by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(SocialColors.Ink)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
            SocialHeading(stringResource(R.string.social_post_title), Modifier.weight(1f), size = 22)
        }
        OfflineBanner(offline, Modifier.padding(horizontal = 16.dp))
        val current = item
        if (current == null) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                if (loaded) {
                    Text(stringResource(R.string.social_post_missing), style = socialTextStyle(16, color = SocialColors.Soft), textAlign = TextAlign.Center)
                } else {
                    SkeletonRows(color = Color.White)
                }
            }
            return@Column
        }
        val post = current.post
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "post") {
                PostCard(
                    item = current,
                    user = profiles[post.author],
                    onOpen = null,
                    onLike = { viewModel.like(post, !current.liked) },
                    onComment = {},
                    onShare = { sharePost(context, current) },
                    onPlay = { song -> scope.playSong(song, player) },
                    onMenu = { showMenu = true },
                )
            }
            item(key = "count") {
                Text(
                    if (thread.isEmpty()) stringResource(R.string.social_post_no_comments) else pluralStringResource(R.plurals.social_post_comments_title, thread.size, thread.size),
                    style = socialTextStyle(15, FontWeight.Bold, SocialColors.Soft),
                    modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
                )
            }
            items(thread, key = { it.comment.id }) { entry ->
                val author = entry.comment.author
                val name = nameOf(profiles[author], author, context)
                val time = relativeTime(entry.comment.createdAt)
                val cd = stringResource(R.string.social_post_comment_cd, name, time, entry.comment.text)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (entry.depth > 0) 36.dp else 0.dp)
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) { contentDescription = cd },
                ) {
                    SocialAvatar(author, name, profiles[author]?.picture, 34.dp)
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, style = socialTextStyle(14, FontWeight.Bold))
                            Text(time, style = socialTextStyle(12, color = SocialColors.Soft))
                        }
                        Text(entry.comment.text, style = socialTextStyle(15), modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        notice?.let {
            Text(
                stringResource(it),
                style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val myUser = me?.let { profiles[it] }
        SendBar(
            value = input,
            onValueChange = { input = it.take(PostCodec.TEXT_MAX) },
            hint = stringResource(R.string.social_post_comment_hint),
            sendDescription = stringResource(R.string.social_post_comment_send),
            onSend = {
                viewModel.comment(post, input)
                input = ""
            },
            leading = {
                Box(Modifier.padding(bottom = 2.dp)) { SocialAvatar(me.orEmpty(), nameOf(myUser, me.orEmpty(), context), myUser?.picture, 44.dp) }
            },
        )

        if (showMenu) {
            PostMenuSheet(
                name = nameOf(profiles[post.author], post.author, context),
                mine = post.author == me,
                onDismiss = { showMenu = false },
                onDelete = { askDelete = true },
                onProfile = { navController.navigate(SocialRoutes.user(post.author)) },
                onMute = { viewModel.mute(post.author); navController.popBackStack() },
                onBlock = { askBlock = true },
                onReport = { navController.navigate(SocialRoutes.report(post.author)) },
            )
        }
        if (askDelete) {
            DeletePostSheet(onConfirm = { askDelete = false; viewModel.delete { navController.popBackStack() } }, onDismiss = { askDelete = false })
        }
        if (askBlock) {
            BlockSheet(
                name = nameOf(profiles[post.author], post.author, context),
                onConfirm = {
                    askBlock = false
                    scope.launch {
                        viewModel.block(post.author)
                        navController.popBackStack()
                    }
                },
                onDismiss = { askBlock = false },
            )
        }
    }
}

// ───────────────────────────── 5. Write a post ─────────────────────────────

@HiltViewModel
class SocialComposeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SocialRepository,
    private val feed: SocialFeed,
) : ViewModel() {
    /** Opened with the note icon of the wall: the song that is playing goes in. */
    val attachNow: Boolean = savedStateHandle.get<Boolean>("song") ?: false
    val me: StateFlow<String?> = repository.me
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val friends: StateFlow<List<String>> = repository.friends

    init {
        repository.start()
    }

    suspend fun publish(text: String, song: ChatSong?): ActionResult = runCatching { feed.publish(text, song) }.getOrDefault(ActionResult.REJECTED)

    suspend fun sendToFriend(peer: String, text: String, song: ChatSong?): ActionResult =
        runCatching { repository.sendChat(peer, text, song) }.getOrDefault(ActionResult.REJECTED)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialComposeScreen(navController: NavController, viewModel: SocialComposeViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current
    val nowPlaying = player?.mediaMetadata?.collectAsState()?.value?.toChatSong()
    val me by viewModel.me.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var song by remember { mutableStateOf<ChatSong?>(null) }
    var friendOnly by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Int?>(null) }
    var pickFriend by remember { mutableStateOf(false) }
    var attachedOnce by rememberSaveable { mutableStateOf(false) }

    // opened with the note icon: the song that is playing goes in (once)
    LaunchedEffect(nowPlaying?.videoId) {
        if (viewModel.attachNow && !attachedOnce && nowPlaying != null) {
            song = nowPlaying
            attachedOnce = true
        }
    }

    val myUser = me?.let { profiles[it] }
    val myName = myUser?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_you)
    val canSend = !sending && (text.isNotBlank() || song != null)

    fun finish(result: ActionResult) {
        sending = false
        val message = noticeFor(result)
        if (result == ActionResult.REJECTED) notice = message else navController.popBackStack()
    }

    Column(Modifier.fillMaxSize().background(SocialColors.Ink).imePadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.close, stringResource(R.string.social_close), { navController.popBackStack() })
            SocialHeading(stringResource(R.string.social_compose_title), Modifier.weight(1f), size = 22)
            SocialButton(
                text = stringResource(
                    when {
                        sending -> R.string.social_compose_sending
                        friendOnly -> R.string.social_compose_send_friend
                        else -> R.string.social_compose_publish
                    },
                ),
                onClick = {
                    if (friendOnly) {
                        pickFriend = true
                    } else {
                        sending = true
                        notice = null
                        scope.launch { finish(viewModel.publish(text, song)) }
                    }
                },
                enabled = canSend,
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = ltBottomInset() + 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                SocialAvatar(me.orEmpty(), myName, myUser?.picture, 44.dp)
                Text(myName, style = socialTextStyle(16, FontWeight.Bold))
            }
            TextField(
                value = text,
                onValueChange = { text = it.take(PostCodec.TEXT_MAX) },
                placeholder = { Text(stringResource(R.string.social_feed_compose_hint), style = socialTextStyle(18, color = SocialColors.Soft)) },
                textStyle = socialTextStyle(18),
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.07f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.07f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = SocialColors.Peach,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            )
            Text(
                stringResource(R.string.social_compose_counter, text.length, PostCodec.TEXT_MAX),
                style = socialTextStyle(12, color = SocialColors.Soft),
                modifier = Modifier.align(Alignment.End).padding(top = 4.dp, end = 8.dp),
            )

            SocialSectionLabel(stringResource(R.string.social_compose_song))
            val chosen = song
            if (chosen != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { SongCard(chosen, onClick = {}) }
                    SocialRoundIcon(R.drawable.close, stringResource(R.string.social_compose_song_remove), { song = null })
                }
            } else {
                SettingRow(
                    title = stringResource(R.string.social_compose_attach),
                    description = nowPlaying?.title?.ifBlank { null } ?: stringResource(R.string.social_compose_attach_none),
                    icon = R.drawable.music_note,
                    onClick = nowPlaying?.let { s -> { song = s } },
                )
            }

            SocialSectionLabel(stringResource(R.string.social_compose_who))
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudienceOption(R.drawable.globe, R.string.social_compose_public, R.string.social_compose_public_desc, !friendOnly, Modifier.weight(1f)) { friendOnly = false }
                AudienceOption(R.drawable.lock, R.string.social_compose_friend, R.string.social_compose_friend_desc, friendOnly, Modifier.weight(1f)) { friendOnly = true }
            }
            Text(
                stringResource(if (friendOnly) R.string.social_compose_friend_note else R.string.social_compose_note),
                style = socialTextStyle(13, color = SocialColors.Soft),
                modifier = Modifier.padding(top = 14.dp),
            )
            notice?.let {
                Text(
                    stringResource(it),
                    style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                    modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }

    if (pickFriend) {
        ModalBottomSheet(
            onDismissRequest = { pickFriend = false },
            sheetState = rememberModalBottomSheetState(),
            containerColor = SocialColors.SheetSurface,
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
                Text(stringResource(R.string.social_compose_pick_friend), style = socialTextStyle(18, FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
                if (friends.isEmpty()) {
                    Text(stringResource(R.string.social_compose_no_friends), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 12.dp))
                }
                friends.forEach { key ->
                    PersonRow(key, profiles[key], onClick = {
                        pickFriend = false
                        sending = true
                        notice = null
                        scope.launch { finish(viewModel.sendToFriend(key, text, song)) }
                    })
                }
            }
        }
    }
}

/** One of the two "who sees it" cards: a radio button for TalkBack, white when chosen. */
@Composable
private fun AudienceOption(icon: Int, @StringRes title: Int, @StringRes description: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val fore = if (selected) Color.Black else Color.White
    Column(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.07f))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = fore, modifier = Modifier.size(20.dp))
        Text(stringResource(title), style = socialTextStyle(16, FontWeight.Bold, fore), modifier = Modifier.padding(top = 6.dp))
        Text(stringResource(description), style = socialTextStyle(13, color = fore.copy(alpha = 0.7f)))
    }
}

@Composable
private fun StoriesRow(
    me: String?,
    profiles: Map<String, com.mochyy.mochymusic.social.SocialUser>,
    friends: Set<String>,
    statuses: Map<String, com.mochyy.mochymusic.social.ListeningStatus>,
    onCompose: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val sortedFriends = remember(friends, statuses) {
        friends.sortedByDescending { it in statuses }
    }
    Column {
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "story_you") {
                val meUser = me?.let { profiles[it] }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(68.dp).clickable(onClick = onCompose),
                ) {
                    Box(Modifier.size(62.dp)) {
                        SocialAvatar(
                            pubkey = me.orEmpty(),
                            name = meUser?.name ?: stringResource(R.string.social_stories_you),
                            picture = meUser?.picture,
                            size = 62.dp,
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(2.dp, palette.page, CircleShape),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.add),
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.social_stories_you),
                        color = palette.ink,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            items(sortedFriends.size, key = { "story_${sortedFriends[it]}" }) { idx ->
                val pk = sortedFriends[idx]
                val user = profiles[pk]
                val listening = pk in statuses
                val ringColor = if (listening) Color(0xFF1DB954) else SocialColors.Soft.copy(alpha = 0.4f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.animateItem().width(68.dp).clickable { onOpenUser(pk) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(66.dp)
                            .border(2.dp, ringColor, CircleShape)
                            .padding(3.dp),
                    ) {
                        SocialAvatar(
                            pubkey = pk,
                            name = user?.name ?: pk.take(6),
                            picture = user?.picture,
                            size = 58.dp,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = user?.name?.takeIf { it.isNotBlank() } ?: pk.take(6),
                        color = palette.ink,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        androidx.compose.material3.HorizontalDivider(
            color = palette.ink.copy(alpha = 0.08f),
            thickness = 0.5.dp,
        )
    }
}

@Composable
fun LikedPostsScreen(
    navController: NavController,
    viewModel: SocialFeedViewModel = hiltViewModel(),
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var likedPosts by remember { mutableStateOf<List<com.mochyy.mochymusic.social.SocialPost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loading = true
        likedPosts = runCatching { viewModel.likedByMe() }.getOrDefault(emptyList())
        loading = false
    }

    Column(Modifier.fillMaxSize().background(palette.page)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
            SocialHeading(stringResource(R.string.social_liked_title), Modifier.weight(1f), size = 26)
        }
        when {
            loading -> FeedLoading()
            likedPosts.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.social_liked_empty),
                        style = socialTextStyle(15, color = SocialColors.Soft),
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = ltBottomInset() + 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(likedPosts, key = { it.id }) { post ->
                        val initialItem = remember(post) {
                            FeedItem(
                                post = post,
                                likes = 1,
                                comments = 0,
                                liked = true,
                            )
                        }
                        val postFlow = remember(post.id) { viewModel.observePost(post.id) }
                        val observed by postFlow.collectAsStateWithLifecycle(initialValue = initialItem)
                        val item = observed ?: initialItem
                        WallPostCard(
                            item = item,
                            user = profiles[post.author],
                            onOpen = { navController.navigate(SocialRoutes.post(post.id)) },
                            onOpenAuthor = { navController.navigate(SocialRoutes.user(post.author)) },
                            onLike = {
                                viewModel.like(post, false)
                                likedPosts = likedPosts.filterNot { it.id == post.id }
                            },
                            onComment = { navController.navigate(SocialRoutes.post(post.id)) },
                            onShare = { sharePost(context, item) },
                            onPlay = { song -> scope.playSong(song, player) },
                            onMenu = { navController.navigate(SocialRoutes.post(post.id)) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}
