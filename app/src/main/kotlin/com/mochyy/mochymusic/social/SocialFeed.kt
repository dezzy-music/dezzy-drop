/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// SocialFeed.kt: the wall of Dezzy's social network (part 3). Posts (kind 1), likes (kind 7), comments (NIP-10),
// "listening now" (NIP-38) and the Activity list, on top of SocialRepository (friends, mute lists) and RelayPool.
// What was read is kept in `filesDir/social/feed.json` (no Room), so the wall opens at once and works with no network.
// No text of any post goes to the logs.

package com.mochyy.mochymusic.social

import android.content.Context
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The wall as saved on disk. Everything in it can be fetched again from the relays. */
@Serializable
internal data class FeedCache(
    /** The public key this copy belongs to. Another key starts from nothing. */
    val owner: String? = null,
    val posts: List<SocialPost> = emptyList(),
    val reactions: List<SocialReaction> = emptyList(),
    val comments: List<SocialComment> = emptyList(),
    /** Seconds. Activity up to this moment was seen (the bell dot is off). */
    val seenAt: Long = 0,
    /** Seconds. Likes and comments up to this moment already had their notice (or were seen on screen). 0 = first run. */
    val noticedAt: Long = 0,
)

@Singleton
class SocialFeed @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: SocialIdentity,
    private val repository: SocialRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file: File get() = File(context.filesDir, "social/feed.json")
    private val saveLock = Mutex()
    private val refreshLock = Mutex()
    private val cache = MutableStateFlow(FeedCache())

    private fun <T> Flow<T>.share(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, initial)

    // ───────────────────────────── What the screens read ─────────────────────────────

    /** The wall: posts of the people I follow and mine, newest first. */
    val items: StateFlow<List<FeedItem>> = combine(
        cache, repository.me, repository.following, repository.hidden, repository.hiddenPosts,
    ) { c, me, following, hidden, hiddenPosts ->
        val counts = Counts(c, me, hidden)
        WallRules.visible(c.posts, me, following, hidden, hiddenPosts).map(counts::itemOf)
    }.share(emptyList())

    /** The comments of a post, oldest first, nobody muted or blocked. */
    fun observeThread(postId: String): Flow<List<ThreadItem>> =
        combine(cache.map { it.comments }.distinctUntilChanged(), repository.hidden) { comments, hidden ->
            PostCodec.thread(postId, comments, hidden)
        }

    /** Cached posts authored by [pubkey], newest first. */
    fun postsByAuthor(pubkey: String): Flow<List<SocialPost>> =
        cache.map { c ->
            c.posts.asSequence()
                .filter { it.author == pubkey }
                .sortedByDescending { it.createdAt }
                .toList()
        }.distinctUntilChanged()

    /** Queries the relays for posts authored by [pubkey] and merges them into the local feed cache. */
    suspend fun refreshAuthor(pubkey: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val events = RelayPool.query(
            listOf(
                NostrFilter(
                    authors = listOf(pubkey),
                    kinds = listOf(Kinds.TEXT_NOTE),
                    tags = mapOf("#t" to listOf(SocialUser.APP_TAG)),
                    limit = 40,
                ),
            ),
            timeoutMs = 9000,
        )
        val posts = events.mapNotNull(PostCodec::parsePost)
        if (posts.isNotEmpty()) {
            edit { merge(it, posts = posts) }
            runCatching { fetchCounts(posts.map { it.id }) }
        }
    }

    /** Searches posts on [RelayPool.SEARCH_RELAY] plus local cache matches, newest first. */
    suspend fun searchPosts(query: String): List<SocialPost> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val remote = runCatching {
            RelayPool.query(
                listOf(
                    NostrFilter(
                        kinds = listOf(Kinds.TEXT_NOTE),
                        tags = mapOf("#t" to listOf(SocialUser.APP_TAG)),
                        search = q,
                        limit = 20,
                    ),
                ),
                relayUrls = listOf(RelayPool.SEARCH_RELAY),
                timeoutMs = 6000,
            ).mapNotNull(PostCodec::parsePost)
        }.getOrDefault(emptyList())

        val local = cache.value.posts.filter {
            it.text.contains(q, ignoreCase = true) ||
                it.song?.title?.contains(q, ignoreCase = true) == true ||
                it.song?.artist?.contains(q, ignoreCase = true) == true
        }
        val hidden = repository.hidden.value
        val friends = repository.friends.value
        val me = repository.me.value
        val users = repository.profiles.value
        val result = (remote + local)
            .distinctBy { it.id }
            .filter { post ->
                if (post.author in hidden) return@filter false
                val authorUser = users[post.author]
                if (authorUser?.isPrivate == true && post.author != me && post.author !in friends) {
                    return@filter false
                }
                true
            }
            .sortedByDescending { it.createdAt }
        if (result.isNotEmpty()) {
            edit { merge(it, posts = result) }
            runCatching { fetchCounts(result.map { it.id }) }
        }
        result
    }

    /** Posts the current user has liked, newest like first. */
    suspend fun likedByMe(): List<SocialPost> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val me = repository.me.value ?: return@withContext emptyList()
        val found = RelayPool.query(
            listOf(NostrFilter(kinds = listOf(Kinds.REACTION, Kinds.DELETION), authors = listOf(me), limit = 200)),
            timeoutMs = 7000,
        )
        // an unlike is a deletion of the like (setLiked), so a deleted like is not a like any more
        val deleted = found.filter { it.kind == Kinds.DELETION }.flatMap { it.tagValues("e") }.toSet()
        val likedIds = found.asSequence()
            .filter { it.id !in deleted }
            .mapNotNull(PostCodec::parseReaction)
            .sortedByDescending { it.createdAt }
            .map { it.postId }
            .distinct()
            .toList()
        if (likedIds.isEmpty()) return@withContext emptyList()

        val events = RelayPool.query(
            listOf(
                NostrFilter(
                    ids = likedIds,
                    kinds = listOf(Kinds.TEXT_NOTE),
                    tags = mapOf("#t" to listOf(SocialUser.APP_TAG)),
                    limit = likedIds.size,
                ),
            ),
            timeoutMs = 7000,
        )
        val hidden = repository.hidden.value
        val byId = events.mapNotNull(PostCodec::parsePost)
            .filter { it.author !in hidden }
            .associateBy { it.id }

        if (byId.isNotEmpty()) {
            edit { merge(it, posts = byId.values.toList()) }
            runCatching { fetchCounts(byId.keys.toList()) }
        }
        likedIds.mapNotNull { byId[it] }
    }

    /** One post with its counts; null when this phone does not have it (yet) or it is hidden. */
    fun observePost(postId: String): Flow<FeedItem?> =
        combine(cache, repository.me, repository.hidden, repository.hiddenPosts) { c, me, hidden, hiddenPosts ->
            c.posts.firstOrNull { it.id == postId && it.author !in hidden && it.id !in hiddenPosts }?.let { Counts(c, me, hidden).itemOf(it) }
        }.distinctUntilChanged()

    private class Counts(c: FeedCache, private val me: String?, hidden: Set<String>) {
        private val likes = c.reactions.filter { it.author !in hidden }.groupBy { it.postId }
        private val comments = c.comments.filter { it.author !in hidden }.groupBy { it.root }

        fun itemOf(post: SocialPost): FeedItem {
            val mine = likes[post.id].orEmpty()
            return FeedItem(
                post = post,
                likes = mine.map { it.author }.distinct().size,
                liked = me != null && mine.any { it.author == me },
                comments = comments[post.id].orEmpty().distinctBy { it.id }.size,
            )
        }
    }

    private val _refreshing = MutableStateFlow(false)

    /** True while the newest posts are being asked for. */
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val _loadingMore = MutableStateFlow(false)
    val loadingMore: StateFlow<Boolean> = _loadingMore.asStateFlow()
    private val _endReached = MutableStateFlow(false)

    /** True when the relays have nothing older to give. */
    val endReached: StateFlow<Boolean> = _endReached.asStateFlow()

    // ───────────────────────────── Saved copy ─────────────────────────────

    private suspend fun load(me: String?) {
        if (me == null) {
            cache.value = FeedCache()
            return
        }
        val saved = withContext(Dispatchers.IO) {
            runCatching { file.takeIf { it.isFile }?.readText()?.let { json.decodeFromString<FeedCache>(it) } }.getOrNull()
        }
        cache.value = if (saved?.owner == me) saved else FeedCache(owner = me)
    }

    /** The key, once the saved copy that belongs to it (and the friends' lists) are loaded. */
    private suspend fun ready(): NostrKeys? {
        val k = identity.keys.value ?: return null
        repository.awaitReady()
        withTimeoutOrNull(10_000) { cache.first { it.owner == k.publicKey } } ?: return null
        return k
    }

    private suspend fun edit(block: (FeedCache) -> FeedCache) {
        cache.update(block)
        saveLock.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val value = cache.value
                    if (value.owner == null) return@runCatching
                    val target = file
                    target.parentFile?.mkdirs()
                    val temp = File(target.parentFile, "feed.json.tmp")
                    temp.writeText(json.encodeToString(FeedCache.serializer(), value))
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                }.onFailure { Timber.tag("Social").w("Could not save the wall: ${it.javaClass.simpleName}") }
            }
        }
    }

    private fun merge(c: FeedCache, posts: Collection<SocialPost> = emptyList(), reactions: Collection<SocialReaction> = emptyList(), comments: Collection<SocialComment> = emptyList()): FeedCache =
        c.copy(
            posts = (posts + c.posts).distinctBy { it.id }.sortedByDescending { it.createdAt }.take(POSTS_MAX),
            reactions = (reactions + c.reactions).distinctBy { it.id }.sortedByDescending { it.createdAt }.take(REACTIONS_MAX),
            comments = (comments + c.comments).distinctBy { it.id }.sortedByDescending { it.createdAt }.take(COMMENTS_MAX),
        )

    private suspend fun publish(event: NostrEvent): ActionResult =
        if (RelayPool.publish(event) > 0) ActionResult.OK else ActionResult.OFFLINE

    // ───────────────────────────── Reading the wall ─────────────────────────────

    // where the next "older posts" page starts (seconds), and null when there is nothing older
    @Volatile private var cursor: Long? = null

    /** Asks for the newest posts, their likes and comments, and refreshes Activity. Keeps the saved copy when the network fails. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext
        if (!refreshLock.tryLock()) return@withContext
        _refreshing.value = true
        try {
            runCatching {
                val page = fetchPage(k, until = null)
                cursor = page.nextUntil
                _endReached.value = page.nextUntil == null
                absorb(page.events)
            }
            runCatching { refreshActivity(notify = false) }
        } finally {
            _refreshing.value = false
            refreshLock.unlock()
        }
    }

    /** The next page of older posts. */
    suspend fun loadMore() = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext
        val until = cursor ?: return@withContext
        if (_loadingMore.value || _refreshing.value) return@withContext
        _loadingMore.value = true
        try {
            runCatching {
                val page = fetchPage(k, until = until)
                cursor = page.nextUntil
                _endReached.value = page.nextUntil == null
                absorb(page.events)
            }
        } finally {
            _loadingMore.value = false
        }
    }

    private class Page(val events: List<NostrEvent>, val nextUntil: Long?)

    private suspend fun fetchPage(k: NostrKeys, until: Long?): Page {
        val chunks = (repository.following.value + k.publicKey).toList().chunked(AUTHORS_PER_FILTER)
        val filters = chunks.map {
            NostrFilter(authors = it, kinds = listOf(Kinds.TEXT_NOTE), tags = mapOf("#t" to listOf(SocialUser.APP_TAG)), until = until, limit = PAGE)
        }
        val events = RelayPool.query(filters, timeoutMs = 9000)
        // a person's chunk that came back full may have more behind it: the next page starts at the oldest of those
        val next = chunks.mapNotNull { chunk ->
            val own = events.filter { it.pubkey in chunk }
            if (own.size >= PAGE) own.minOf { it.createdAt } else null
        }.maxOrNull()?.let { it - 1 }
        return Page(events, next)
    }

    /** Keeps what was read: posts, who wrote them, and their likes and comments. */
    private suspend fun absorb(events: List<NostrEvent>) {
        val posts = events.mapNotNull(PostCodec::parsePost)
        if (posts.isNotEmpty()) edit { merge(it, posts = posts) }
        runCatching { repository.loadProfiles(posts.map { it.author }.filter { repository.cachedProfile(it) == null }) }
        if (posts.isNotEmpty()) fetchCounts(posts.map { it.id })
    }

    /** Likes and comments of many posts at once (one query per 100 posts, not one per post). */
    private suspend fun fetchCounts(ids: List<String>) {
        ids.distinct().chunked(100).forEach { chunk ->
            val events = runCatching {
                RelayPool.query(
                    listOf(
                        NostrFilter(kinds = listOf(Kinds.REACTION), tags = mapOf("#e" to chunk), limit = 1000),
                        NostrFilter(kinds = listOf(Kinds.TEXT_NOTE), tags = mapOf("#e" to chunk), limit = 1000),
                    ),
                    timeoutMs = 9000,
                )
            }.getOrDefault(emptyList())
            val wanted = chunk.toSet()
            val reactions = events.mapNotNull(PostCodec::parseReaction).filter { it.postId in wanted }
            val comments = events.mapNotNull(PostCodec::parseComment).filter { it.root in wanted }
            if (reactions.isNotEmpty() || comments.isNotEmpty()) edit { merge(it, reactions = reactions, comments = comments) }
            runCatching { repository.loadProfiles(comments.map { it.author }.distinct().filter { repository.cachedProfile(it) == null }.take(100)) }
        }
    }

    /** Opens one post: fetches it when this phone does not have it, then its likes and comments. */
    suspend fun openPost(id: String) = withContext(Dispatchers.IO) {
        if (id.length != 64) return@withContext
        ready() ?: return@withContext
        if (cache.value.posts.none { it.id == id }) {
            val found = runCatching { RelayPool.query(listOf(NostrFilter(ids = listOf(id))), timeoutMs = 8000) }
                .getOrDefault(emptyList()).firstOrNull { it.id == id }?.let(PostCodec::parsePost)
            if (found != null) {
                edit { merge(it, posts = listOf(found)) }
                runCatching { repository.loadProfiles(listOf(found.author)) }
            }
        }
        fetchCounts(listOf(id))
    }

    // ───────────────────────────── Writing ─────────────────────────────

    /** A public post. It shows on my wall at once and goes to the relays; OFFLINE = no relay took it yet. */
    suspend fun publish(text: String, song: ChatSong?): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val clean = PostCodec.cleanText(text)
        if (clean.isEmpty() && song == null) return@withContext ActionResult.REJECTED
        val event = NostrEvent.sign(k, Kinds.TEXT_NOTE, PostCodec.postTags(song), clean)
        edit { merge(it, posts = listOf(SocialPost(event.id, k.publicKey, event.createdAt, clean, song))) }
        publish(event)
    }

    /** A comment on [post]. */
    suspend fun comment(post: SocialPost, text: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val clean = PostCodec.cleanText(text)
        if (clean.isEmpty() || post.author in repository.blocked.value) return@withContext ActionResult.REJECTED
        val event = NostrEvent.sign(k, Kinds.TEXT_NOTE, PostCodec.commentTags(post), clean)
        edit { merge(it, comments = listOf(SocialComment(event.id, k.publicKey, post.id, event.createdAt, clean, null, post.author))) }
        publish(event)
    }

    /** Like ("+") or take the like back (a deletion of my reaction). Shows at once. */
    suspend fun setLiked(post: SocialPost, liked: Boolean): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val mine = cache.value.reactions.filter { it.postId == post.id && it.author == k.publicKey }
        if (liked) {
            if (mine.isNotEmpty() || post.author in repository.blocked.value) return@withContext ActionResult.OK
            val event = NostrEvent.sign(k, Kinds.REACTION, PostCodec.reactionTags(post), "+")
            edit { merge(it, reactions = listOf(SocialReaction(event.id, k.publicKey, post.id, post.author, event.createdAt))) }
            publish(event)
        } else {
            if (mine.isEmpty()) return@withContext ActionResult.OK
            val gone = mine.map { it.id }.toSet()
            edit { it.copy(reactions = it.reactions.filter { r -> r.id !in gone }) }
            val tags = gone.map { listOf("e", it) } + listOf(listOf("k", Kinds.REACTION.toString()))
            publish(NostrEvent.sign(k, Kinds.DELETION, tags, ""))
        }
    }

    /** Deletes one of my posts: gone from the wall now, and a deletion request goes to the relays (NIP-09). */
    suspend fun deletePost(id: String): ActionResult = withContext(Dispatchers.IO) {
        ready() ?: return@withContext ActionResult.REJECTED
        edit { it.copy(posts = it.posts.filter { p -> p.id != id }, reactions = it.reactions.filter { r -> r.postId != id }, comments = it.comments.filter { c -> c.root != id }) }
        repository.deletePosts(listOf(id))
    }

    // ───────────────────────────── Listening now (NIP-38) ─────────────────────────────

    private class Listening(val song: ChatSong, val expiresAt: Long)

    private val wish = MutableStateFlow<Listening?>(null)

    /** The song playing now (null when paused or stopped), whatever the sharing switches say. "Cerca de ti" decides on its own whether to publish it. */
    val nowPlaying: StateFlow<ChatSong?> = wish.map { it?.song }.distinctUntilChanged().share(null)
    @Volatile private var sentSongId: String? = null
    @Volatile private var lastStatusAt = 0L

    /** What the status should say now: nothing unless the account is public and the switch is on. */
    private fun effective(): Listening? =
        if (identity.keys.value != null && repository.privacy.value.listeningOn) wish.value else null

    /**
     * The player says what it plays: a song, or null when it paused or stopped. Same song again changes nothing.
     * [remainingSeconds] sets when the status ends (10 minutes when it is not known).
     */
    fun listening(song: ChatSong?, remainingSeconds: Long?) {
        if (song != null && song.videoId.length !in 6..32) return
        if (wish.value?.song?.videoId == song?.videoId) return
        wish.value = song?.let { Listening(it, StatusCodec.expiry(NostrEvent.now(), remainingSeconds)) }
    }

    private suspend fun sendStatus() {
        val k = identity.keys.value ?: return
        val target = effective()
        if (target?.song?.videoId == sentSongId) return
        val song = target?.song
        val event = NostrEvent.sign(
            k,
            Kinds.USER_STATUS,
            StatusCodec.tags(song, target?.expiresAt ?: 0L),
            if (song != null) StatusCodec.text(song.title, song.artist) else "",
        )
        sentSongId = song?.videoId
        lastStatusAt = System.currentTimeMillis()
        runCatching { RelayPool.publish(event) }
    }

    private val rawStatuses = MutableStateFlow<Map<String, ListeningStatus>>(emptyMap())

    /** What my friends listen to now (only friends; nobody muted or blocked; the ones that ran out are dropped on each refresh). */
    val statuses: StateFlow<Map<String, ListeningStatus>> = combine(rawStatuses, repository.friends, repository.hidden) { found, friends, hidden ->
        found.filterKeys { it in friends && it !in hidden }
    }.share(emptyMap())

    /** Asks the relays what my friends are playing. */
    suspend fun refreshStatuses() = withContext(Dispatchers.IO) {
        val friends = repository.friends.value
        if (friends.isEmpty()) {
            rawStatuses.value = emptyMap()
            return@withContext
        }
        val events = runCatching {
            RelayPool.query(
                friends.chunked(AUTHORS_PER_FILTER).map {
                    NostrFilter(authors = it, kinds = listOf(Kinds.USER_STATUS), tags = mapOf("#d" to listOf(StatusCodec.D_TAG)), limit = 200)
                },
                timeoutMs = 7000,
            )
        }.getOrNull() ?: return@withContext
        rawStatuses.value = StatusCodec.latest(events, NostrEvent.now())
    }

    // ───────────────────────────── Activity ─────────────────────────────

    /** Likes on my posts (grouped), comments on my posts and invitations to listen together, newest first. */
    val activity: StateFlow<List<ActivityItem>> = combine(cache, repository.me, repository.hidden, repository.invitations) { c, me, hidden, invites ->
        if (me == null) return@combine emptyList<ActivityItem>()
        val commentIds = c.comments.map { it.id }.toSet()
        val likes: List<ActivityItem> = ActivityRules.groupLikes(c.reactions.filter { it.postId !in commentIds }, me, hidden).map { ActivityItem.Likes(it) }
        val comments = c.comments.filter { it.postAuthor == me && it.author != me && it.author !in hidden }.distinctBy { it.id }.map { ActivityItem.Comment(it) }
        val oldest = NostrEvent.now() - INVITE_MAX_AGE
        val invitations = invites.filter { it.createdAt >= oldest && it.invite != null }.map { ActivityItem.Invite(it.peer, it.invite.orEmpty(), it.createdAt) }
        (likes + comments + invitations).sortedByDescending { it.at }
    }.share(emptyList())

    /** The dot on the bell: a request, or something in Activity newer than the last time it was opened. */
    val hasUnseen: StateFlow<Boolean> = combine(activity, cache.map { it.seenAt }.distinctUntilChanged(), repository.incomingRequests) { items, seenAt, requests ->
        requests.isNotEmpty() || items.any { it.at > seenAt }
    }.share(false)

    /** Opening Activity: everything up to now counts as seen. */
    suspend fun markActivitySeen() {
        ready() ?: return
        edit { it.copy(seenAt = NostrEvent.now()) }
    }

    /**
     * Asks for the likes and comments people left on my posts. With [notify] (the 15-minute check with the app closed)
     * the new ones make a notice, if the person did not turn that kind off or silence everything.
     */
    suspend fun refreshActivity(notify: Boolean) = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext
        val events = RelayPool.query(
            listOf(
                NostrFilter(
                    kinds = listOf(Kinds.REACTION, Kinds.TEXT_NOTE),
                    tags = mapOf("#p" to listOf(k.publicKey)),
                    since = NostrEvent.now() - ACTIVITY_WINDOW,
                    limit = 300,
                ),
            ),
            timeoutMs = 9000,
        )
        val reactions = events.mapNotNull(PostCodec::parseReaction).filter { it.postAuthor == k.publicKey && it.author != k.publicKey }
        val comments = events.mapNotNull(PostCodec::parseComment).filter { it.postAuthor == k.publicKey && it.author != k.publicKey }
        val before = cache.value.noticedAt
        val now = NostrEvent.now()
        edit { merge(it, reactions = reactions, comments = comments).copy(noticedAt = now) }
        val hidden = repository.hidden.value
        val freshLikes = reactions.filter { it.createdAt > before && it.createdAt >= now - NOTICE_MAX_AGE && it.author !in hidden }
        val freshComments = comments.filter { it.createdAt > before && it.createdAt >= now - NOTICE_MAX_AGE && it.author !in hidden }
        runCatching { repository.loadProfiles((freshLikes.map { it.author } + freshComments.map { it.author }).distinct().take(100)) }
        if (notify && before > 0) {
            noticeLikes(freshLikes)
            noticeComments(freshComments)
        }
    }

    private fun nameOf(pubkey: String): String =
        repository.cachedProfile(pubkey)?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, pubkey.take(6))

    private suspend fun noticeLikes(fresh: List<SocialReaction>) {
        val authors = fresh.sortedByDescending { it.createdAt }.map { it.author }.distinct()
        if (authors.isEmpty()) return
        val body = if (authors.size == 1) {
            context.getString(R.string.social_notice_like_one, nameOf(authors.first()))
        } else {
            context.getString(R.string.social_notice_like_more, nameOf(authors.first()), authors.size - 1)
        }
        ChatNotifier.notifyActivity(context, likes = true, title = context.getString(R.string.social_activity_title), body = body)
    }

    private suspend fun noticeComments(fresh: List<SocialComment>) {
        if (fresh.isEmpty()) return
        val authors = fresh.sortedByDescending { it.createdAt }.map { it.author }.distinct()
        val body = if (fresh.size == 1) {
            context.getString(R.string.social_notice_comment_one, nameOf(authors.first()))
        } else {
            context.getString(R.string.social_notice_comment_more, fresh.size)
        }
        ChatNotifier.notifyActivity(context, likes = false, title = context.getString(R.string.social_activity_title), body = body)
    }

    /** The 15-minute check with the app closed (called by ChatSyncWorker). Gives up quietly with no account or no network. */
    suspend fun syncInBackground() = withContext(Dispatchers.IO) {
        withTimeoutOrNull(15_000) { identity.awaitLoaded() } ?: return@withContext
        withTimeoutOrNull(60_000) { runCatching { refreshActivity(notify = true) } }
        Unit
    }

    // Starts last, once every property above exists (the coroutines below read them).
    init {
        if (SocialFeatures.Enabled) scope.launch { repository.me.collectLatest { load(it) } }
        // "listening now": one status per change of song, never more than one every MIN_GAP_MS
        if (SocialFeatures.Enabled) scope.launch {
            combine(wish, repository.privacy.map { it.listeningOn }.distinctUntilChanged(), identity.keys) { _, _, _ -> effective()?.song?.videoId }
                .distinctUntilChanged()
                .conflate()
                .collect {
                    // turning it off (or pausing) clears right away; only new songs wait
                    val wait = lastStatusAt + MIN_GAP_MS - System.currentTimeMillis()
                    if (wait > 0 && effective() != null) delay(wait)
                    sendStatus()
                }
        }
    }

    private companion object {
        const val POSTS_MAX = 300
        const val REACTIONS_MAX = 1500
        const val COMMENTS_MAX = 800
        const val PAGE = 60
        const val AUTHORS_PER_FILTER = 100
        const val MIN_GAP_MS = 20_000L
        const val ACTIVITY_WINDOW = 14 * 24 * 60 * 60L
        const val NOTICE_MAX_AGE = 3 * 24 * 60 * 60L
        const val INVITE_MAX_AGE = 7 * 24 * 60 * 60L
    }
}
