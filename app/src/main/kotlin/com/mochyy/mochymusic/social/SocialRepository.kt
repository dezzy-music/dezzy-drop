// SocialRepository.kt: Dezzy's social network on Nostr. Profiles, friends, requests, mute/block, reports and privacy.
// Everything runs on IO. With no connection it shows what is cached and says so (offline).
//
// Ideas adapted from OpenTune's P2PSocial / P2PMessaging, but kept in JSON files (no Room) and signed with SocialIdentity.

package com.mochyy.mochymusic.social

import android.content.Context
import android.net.Uri
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.clips.ClipCodec
import com.mochyy.mochymusic.clips.ClipKeyStore
import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SocialRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: SocialIdentity,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stateFile: File get() = File(context.filesDir, "social/state.json")
    private val saveLock = Mutex()
    private val state = MutableStateFlow(SocialState())
    private val chatStore = ChatStore(context, scope)
    private val groupStore = GroupStore(context, scope)
    private var inboxJob: Job? = null
    private var started = false
    @Volatile private var wanted = false
    private val dmRelaysCache = ConcurrentHashMap<String, List<String>>()

    private fun <T> Flow<T>.share(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, initial)

    /** My own public key, or null when this phone has no account. */
    val me: StateFlow<String?> = identity.keys.map { it?.publicKey }.share(null)

    /** My profile as published (null before the first save). */
    val myProfile: StateFlow<SocialUser?> = state.map { s -> s.owner?.let { s.profiles[it] } }.distinctUntilChanged().share(null)

    /** Every profile known on this phone, by public key. */
    val profiles: StateFlow<Map<String, SocialUser>> = state.map { it.profiles }.distinctUntilChanged().share(emptyMap())

    val friends: StateFlow<List<String>> = state.map { it.friends.sorted() }.distinctUntilChanged().share(emptyList())
    val following: StateFlow<Set<String>> = state.map { it.following }.distinctUntilChanged().share(emptySet())
    val followers: StateFlow<Set<String>> = state.map { it.followers }.distinctUntilChanged().share(emptySet())

    /** Requests other people sent me. */
    val incomingRequests: StateFlow<List<SocialRequest>> = state.map { it.incoming }.distinctUntilChanged().share(emptyList())

    /** Requests I sent and nobody has answered. */
    val outgoingRequests: StateFlow<List<SocialRequest>> = state.map { it.outgoing }.distinctUntilChanged().share(emptyList())

    val muted: StateFlow<Set<String>> = state.map { it.muted }.distinctUntilChanged().share(emptySet())
    val blocked: StateFlow<Set<String>> = state.map { it.blocked }.distinctUntilChanged().share(emptySet())

    /** Muted, blocked or reported: nothing from these people is shown. */
    val hidden: StateFlow<Set<String>> = state.map { it.hidden }.distinctUntilChanged().share(emptySet())
    val hiddenPosts: StateFlow<Set<String>> = state.map { it.hiddenPosts }.distinctUntilChanged().share(emptySet())

    val privacy: StateFlow<PrivacySettings> = state.map { it.privacy }.distinctUntilChanged().share(PrivacySettings())

    private val chatViews: StateFlow<ChatViews> = combine(
        chatStore.threads,
        state.map { it.blocked }.distinctUntilChanged(),
        state.map { it.friends }.distinctUntilChanged(),
    ) { threads, blocked, friends -> ChatRules.views(threads.values, blocked, friends) }.share(ChatViews())

    /** The Chats list: newest first, without blocked people or chat requests. */
    val chats: StateFlow<List<ChatSummary>> = chatViews.map { it.chats }.distinctUntilChanged().share(emptyList())

    /** "Chat requests": strangers who wrote while only friends may. */
    val chatRequests: StateFlow<List<ChatSummary>> = chatViews.map { it.requests }.distinctUntilChanged().share(emptyList())

    /** Group chats by id (the chat of a group is in [chats] under its id). */
    val groups: StateFlow<Map<String, ChatGroup>> = groupStore.groups

    /** Unread messages in Chats (requests are counted apart). */
    val unreadChats: StateFlow<Int> = chatViews.map { v -> v.chats.sumOf { it.unread } }.distinctUntilChanged().share(0)

    /** Invitations to listen together that friends sent me in chat, newest first (the Activity screen shows them). */
    val invitations: StateFlow<List<ChatMessage>> = combine(
        chatStore.threads,
        state.map { it.blocked }.distinctUntilChanged(),
    ) { threads, blocked ->
        threads.values.filter { it.peer !in blocked && it.state != ChatState.HIDDEN }
            .flatMap { t -> t.messages.filter { !it.fromMe && it.invite != null }.map { m -> if (m.sender.isNotEmpty()) m.copy(peer = m.sender) else m } }
            .sortedByDescending { it.createdAt }
            .take(INVITATIONS_MAX)
    }.share(emptyList())

    private val _offline = MutableStateFlow(false)

    /** True when no relay has answered for a few seconds: what is on screen is the saved copy. */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    init {
        scope.launch {
            combine(identity.keys, identity.loaded) { keys, loaded -> keys to loaded }.collectLatest { (keys, loaded) ->
                if (loaded) onKeys(keys)
            }
        }
        scope.launch {
            RelayPool.connectedCount.collectLatest { count ->
                if (count > 0) {
                    _offline.value = false
                } else {
                    delay(OFFLINE_GRACE_MS)
                    _offline.value = true
                }
            }
        }
    }

    // ───────────────────────────── State on disk ─────────────────────────────

    private suspend fun onKeys(keys: NostrKeys?) {
        stopInbox()
        if (keys == null) {
            chatStore.close()
            groupStore.close()
            state.value = SocialState()
            return
        }
        val saved = withContext(Dispatchers.IO) {
            runCatching { stateFile.takeIf { it.isFile }?.readText()?.let { json.decodeFromString<SocialState>(it) } }.getOrNull()
        }
        // the chats load first, so "the saved copy is ready" also means the chats are
        if (SocialFeatures.Enabled) {
            chatStore.open(keys.publicKey)
            groupStore.open(keys.publicKey)
        }
        state.value = if (saved?.owner == keys.publicKey) saved else SocialState(owner = keys.publicKey)
        if (wanted) begin()
    }

    private suspend fun change(block: (SocialState) -> SocialState) {
        state.update(block)
        val snapshot = state
        saveLock.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val value = snapshot.value
                    if (value.owner == null) return@runCatching
                    val file = stateFile
                    file.parentFile?.mkdirs()
                    val temp = File(file.parentFile, "state.json.tmp")
                    temp.writeText(json.encodeToString(SocialState.serializer(), value))
                    if (!temp.renameTo(file)) {
                        temp.copyTo(file, overwrite = true)
                        temp.delete()
                    }
                }.onFailure { Timber.tag("Social").w("Could not save the social cache: ${it.javaClass.simpleName}") }
            }
        }
    }

    private val keys: NostrKeys? get() = identity.keys.value

    private fun cap(map: Map<String, SocialUser>, keep: Set<String>): Map<String, SocialUser> {
        if (map.size <= PROFILE_CACHE_MAX) return map
        val extra = map.values.filter { it.pubkey !in keep }.sortedByDescending { it.updatedAt }.take(PROFILE_CACHE_MAX - keep.size)
        return map.filterKeys { it in keep } + extra.associateBy { it.pubkey }
    }

    private fun remember(users: Collection<SocialUser>, current: SocialState): SocialState {
        if (users.isEmpty()) return current
        val fresh = users.filter { u ->
            val existing = current.profiles[u.pubkey]
            existing == null || u.updatedAt >= existing.updatedAt
        }
        if (fresh.isEmpty()) return current
        val merged = current.profiles + fresh.associateBy { it.pubkey }
        val keep = current.following + current.followers.take(100) + current.incoming.map { it.pubkey } + listOfNotNull(current.owner)
        return current.copy(profiles = cap(merged, keep.toSet()))
    }

    // ───────────────────────────── Start / refresh ─────────────────────────────

    /** Opens the relays, refreshes my lists once and listens to my private inbox. Safe to call again. */
    fun start() {
        if (!SocialFeatures.Enabled) return
        wanted = true
        val k = keys ?: return
        if (state.value.owner == k.publicKey) begin()
    }

    // runs once the saved copy for the current key is loaded (see onKeys)
    private fun begin() {
        if (started || keys == null) return
        started = true
        RelayPool.warmUp()
        scope.launch { refresh() }
        startInbox()
        runCatching { ChatSyncWorker.schedule(context) }
    }

    /** Waits until the saved copy for the current key is loaded. */
    suspend fun awaitReady() {
        ready()
    }

    /** The key, once the saved copy that belongs to it is loaded (so nothing is written onto an old cache). */
    private suspend fun ready(): NostrKeys? {
        val k = keys ?: return null
        state.first { it.owner == k.publicKey }
        return k
    }

    /** Asks the relays for my profile, contacts, followers, mute list and inbox. Failures keep the saved copy. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext
        if (SocialFeatures.Enabled) runCatching { syncContacts(k) }
        runCatching { syncMyProfile(k) }
        if (SocialFeatures.Enabled) {
            runCatching { syncMuteList(k) }
            runCatching { syncInboxOnce(k) }
            runCatching { publishDmRelaysOnce(k) }
        }
    }

    private suspend fun syncMyProfile(k: NostrKeys) {
        val event = RelayPool.query(listOf(NostrFilter(authors = listOf(k.publicKey), kinds = listOf(Kinds.METADATA), limit = 1)))
            .maxByOrNull { it.createdAt } ?: return
        val user = SocialUser.fromEvent(event) ?: return
        val current = state.value.profiles[k.publicKey]
        if (current != null && current.updatedAt >= user.updatedAt) return
        change { s -> remember(listOf(user), s).copy(privacy = s.privacy.copy(isPrivate = user.isPrivate)) }
    }

    private suspend fun syncContacts(k: NostrKeys) {
        val latest = RelayPool.query(listOf(NostrFilter(authors = listOf(k.publicKey), kinds = listOf(Kinds.CONTACTS), limit = 1)))
            .maxByOrNull { it.createdAt }
        val followers = RelayPool.query(
            listOf(NostrFilter(kinds = listOf(Kinds.CONTACTS), tags = mapOf("#p" to listOf(k.publicKey)), limit = 500)),
        ).map { it.pubkey }.filter { it != k.publicKey }.toSet()
        val local = state.value.contactsEvent?.let { NostrEvent.fromJson(it) }
        change { s ->
            var next = s
            if (latest != null && (local == null || latest.createdAt > local.createdAt)) {
                next = next.copy(
                    following = latest.tagValues("p").filter { it.length == 64 }.toSet(),
                    contactsEvent = latest.toJson(),
                )
            }
            // Keep followers I already know (approved just now) when the relays have not heard of them yet.
            if (followers.isNotEmpty()) next = next.copy(followers = followers + (s.followers intersect s.following))
            next
        }
    }

    private suspend fun syncMuteList(k: NostrKeys) {
        val event = RelayPool.query(listOf(NostrFilter(authors = listOf(k.publicKey), kinds = listOf(Kinds.MUTE_LIST), limit = 1)))
            .maxByOrNull { it.createdAt } ?: return
        val entries = MuteList.parse(event, k) ?: return
        change { it.copy(muted = entries.muted, blocked = entries.blocked) }
    }

    // ───────────────────────────── Profiles ─────────────────────────────

    /** The saved copy of a profile, without asking the network. */
    fun cachedProfile(pubkey: String): SocialUser? = state.value.profiles[pubkey]

    /** A profile as a flow, so a screen updates when it changes. */
    fun observeProfile(pubkey: String) = state.map { it.profiles[pubkey] }.distinctUntilChanged()

    /** Fetches a profile (kind 0) and keeps it. Returns the saved copy when the network has nothing. */
    suspend fun profile(pubkey: String): SocialUser? = withContext(Dispatchers.IO) {
        if (pubkey.length != 64) return@withContext null
        loadProfiles(listOf(pubkey))
        state.value.profiles[pubkey]
    }

    /** Fetches several profiles at once (requests, friends). */
    suspend fun loadProfiles(pubkeys: Collection<String>) = withContext(Dispatchers.IO) {
        val wanted = pubkeys.filter { it.length == 64 }.distinct()
        wanted.chunked(100).forEach { chunk ->
            val events = runCatching { RelayPool.query(listOf(NostrFilter(authors = chunk, kinds = listOf(Kinds.METADATA)))) }
                .getOrDefault(emptyList())
            val users = events.groupBy { it.pubkey }.mapNotNull { (_, list) -> SocialUser.fromEvent(list.maxBy { it.createdAt }) }
            val fresh = users.filter { u -> (state.value.profiles[u.pubkey]?.updatedAt ?: -1) < u.updatedAt }
            if (fresh.isNotEmpty()) change { s -> remember(fresh, s) }
        }
    }

    /** Looks people up by `npub`, `nostr:` link, hex key or, failing that, by name (relay search, NIP-50). */
    suspend fun searchUsers(query: String): List<SocialUser> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val own = keys?.publicKey
        val blockedNow = state.value.blocked
        parsePublicKey(q)?.let { pubkey ->
            if (pubkey == own || pubkey in blockedNow) return@withContext emptyList()
            return@withContext listOfNotNull(profile(pubkey) ?: SocialUser(pubkey))
        }
        val events = RelayPool.query(
            listOf(NostrFilter(kinds = listOf(Kinds.METADATA), search = q, limit = 25)),
            relayUrls = listOf(RelayPool.SEARCH_RELAY),
        )
        val found = events.mapNotNull { SocialUser.fromEvent(it) }.distinctBy { it.pubkey }
            .filter { it.pubkey != own && it.pubkey !in blockedNow }
        if (found.isNotEmpty()) change { s -> remember(found, s) }
        found
    }

    /** `npub1…`, `nostr:npub1…`, hex, or a link with `?npub=`. */
    fun parsePublicKey(input: String): String? {
        val trimmed = input.trim()
        val fromLink = runCatching { Uri.parse(trimmed).getQueryParameter("npub") }.getOrNull()
        return Bech32.parsePublicKey(fromLink ?: trimmed)
    }

    /**
     * Saves my profile on the phone and publishes it. [edit] gets the current profile (or an empty one) and
     * returns the new one. The account's privacy flag always comes from the privacy settings.
     */
    suspend fun updateMyProfile(edit: (SocialUser) -> SocialUser): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val current = state.value.profiles[k.publicKey] ?: SocialUser(k.publicKey)
        val edited = edit(current).copy(pubkey = k.publicKey, isPrivate = state.value.privacy.isPrivate)
        val event = NostrEvent.sign(k, Kinds.METADATA, listOf(listOf("t", SocialUser.APP_TAG)), edited.toContent())
        change { s -> remember(listOf(edited.copy(updatedAt = event.createdAt)), s) }
        publishResult(event)
    }

    enum class CoverStage { PREPARING, UPLOADING }

    /**
     * Uploads any new avatar/cover, updates privacy, and publishes the profile.
     * Returns null on success or a string resource id on upload/publish failure.
     */
    suspend fun saveEditedProfile(
        name: String,
        username: String?,
        about: String?,
        newAvatar: Uri?,
        newCover: Uri?,
        newCoverIsVideo: Boolean,
        privacyUpdate: (PrivacySettings) -> PrivacySettings,
        onCoverStage: ((CoverStage) -> Unit)? = null,
    ): Int? {
        val current = myProfile.value
        var picture = current?.picture
        var banner = current?.banner
        var bannerVideo = current?.bannerVideo
        return try {
            newAvatar?.let { picture = uploadAvatar(it) ?: return com.mochyy.mochymusic.R.string.social_upload_failed }
            newCover?.let { cover ->
                if (newCoverIsVideo) {
                    val (video, poster) = uploadCoverVideo(cover, onCoverStage) ?: return com.mochyy.mochymusic.R.string.social_upload_failed
                    bannerVideo = video
                    banner = poster
                } else {
                    banner = uploadCoverPhoto(cover) ?: return com.mochyy.mochymusic.R.string.social_upload_failed
                    bannerVideo = null
                }
            }
            setPrivacy(republish = false, edit = privacyUpdate)
            val result = updateMyProfile {
                it.copy(
                    name = name.trim(),
                    username = username ?: it.username,
                    about = about?.trim() ?: it.about,
                    picture = picture,
                    banner = banner,
                    bannerVideo = bannerVideo,
                )
            }
            if (result == ActionResult.REJECTED) return com.mochyy.mochymusic.R.string.social_upload_failed
            if (result == ActionResult.OFFLINE) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, com.mochyy.mochymusic.R.string.social_saved_offline, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            null
        } catch (e: MediaProblem) {
            when (e.reason) {
                MediaProblem.Reason.TOO_BIG -> com.mochyy.mochymusic.R.string.social_media_too_big
                MediaProblem.Reason.TOO_LONG -> com.mochyy.mochymusic.R.string.social_media_too_long
                MediaProblem.Reason.UNREADABLE -> com.mochyy.mochymusic.R.string.social_media_unreadable
                MediaProblem.Reason.NO_CONNECTION -> com.mochyy.mochymusic.R.string.social_upload_no_connection
                MediaProblem.Reason.SERVER_REJECTED -> com.mochyy.mochymusic.R.string.social_upload_server_rejected
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            com.mochyy.mochymusic.R.string.social_upload_failed
        }
    }

    /** First profile after the key is made: the name and picture the person already has in the app. */
    fun createInitialProfile(name: String, pictureUri: Uri?) {
        scope.launch {
            val k = ready() ?: return@launch
            val cleanName = name.trim().take(SocialUser.NAME_MAX)
            updateMyProfile { it.copy(name = cleanName) }
            if (pictureUri != null) {
                val url = runCatching {
                    SocialMedia.compressPhoto(context, pictureUri, 512, square = true)?.let { SocialMedia.upload(k, it, "image/jpeg") }
                }.getOrNull()
                if (url != null) updateMyProfile { it.copy(picture = url) }
            }
        }
    }

    /** Uploads a profile photo. Null when every server failed (the screen offers to retry). */
    suspend fun uploadAvatar(uri: Uri): String? = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext null
        val bytes = SocialMedia.compressPhoto(context, uri, 512, square = true) ?: throw MediaProblem(MediaProblem.Reason.UNREADABLE)
        SocialMedia.upload(k, bytes, "image/jpeg")
    }

    /** Uploads a cover photo. */
    suspend fun uploadCoverPhoto(uri: Uri): String? = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext null
        val bytes = SocialMedia.compressPhoto(context, uri, 1280) ?: throw MediaProblem(MediaProblem.Reason.UNREADABLE)
        SocialMedia.upload(k, bytes, "image/jpeg")
    }

    /** Uploads an already made JPEG (the Time machine card). Null when every server failed. */
    suspend fun uploadShareImage(jpeg: ByteArray): String? = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext null
        SocialMedia.upload(k, jpeg, "image/jpeg")
    }

    /** Checks and uploads a cover video and its first frame. Returns (video url, frame url) or null on failure. Throws [MediaProblem]. */
    suspend fun uploadCoverVideo(uri: Uri, onStage: ((CoverStage) -> Unit)? = null): Pair<String, String>? = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext null
        onStage?.invoke(CoverStage.PREPARING)
        val prepared = SocialMedia.prepareCoverVideo(context, uri)
        onStage?.invoke(CoverStage.UPLOADING)
        val video = SocialMedia.uploadDetailed(k, prepared.video, prepared.mime)
        val poster = SocialMedia.uploadDetailed(k, prepared.poster, "image/jpeg")
        video to poster
    }

    // ───────────────────────────── Friends and requests ─────────────────────────────

    fun followState(pubkey: String): FollowState = state.value.followState(pubkey)

    fun observeFollowState(pubkey: String) = state.map { it.followState(pubkey) }.distinctUntilChanged()

    /** Does this person have a request waiting for me? */
    fun observeIncoming(pubkey: String) = state.map { s -> s.incoming.any { it.pubkey == pubkey } }.distinctUntilChanged()

    /** Can this person write to me, with my privacy settings and blocks? (Used when messages arrive.) */
    fun canWriteToMe(pubkey: String): Boolean = state.value.canWriteToMe(pubkey)

    /**
     * Add someone. Public account: follow (we are friends once they follow me back). Private account:
     * an encrypted request (NIP-17/59) goes to them instead; I follow them only after they accept.
     */
    suspend fun add(pubkey: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        if (pubkey == k.publicKey || pubkey in state.value.blocked) return@withContext ActionResult.REJECTED
        if (state.value.incoming.any { it.pubkey == pubkey }) return@withContext approve(pubkey)
        if (pubkey in state.value.following) return@withContext ActionResult.OK
        val target = state.value.profiles[pubkey] ?: profile(pubkey)
        if (target?.isPrivate == true) {
            if (state.value.outgoing.any { it.pubkey == pubkey }) return@withContext ActionResult.OK
            change { s -> s.copy(outgoing = s.outgoing + SocialRequest(pubkey, NostrEvent.now())) }
            if (sendControl(k, pubkey, CONTROL_REQUEST) > 0) ActionResult.OK else ActionResult.OFFLINE
        } else {
            follow(k, pubkey)
        }
    }

    /** Accept a request: I follow them and tell them (so they follow me back). */
    suspend fun approve(pubkey: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        change { s ->
            s.copy(
                incoming = s.incoming.filter { it.pubkey != pubkey },
                handledUntil = s.handledUntil + (pubkey to NostrEvent.now()),
                // they asked to follow me, so they count as following me from now on
                followers = s.followers + pubkey,
            )
        }
        val followed = follow(k, pubkey)
        val sent = sendControl(k, pubkey, CONTROL_APPROVED)
        if (followed == ActionResult.OK && sent > 0) ActionResult.OK else ActionResult.OFFLINE
    }

    /** Say no. The other person is not told; it only disappears from my list (and stays away if it arrives again). */
    suspend fun reject(pubkey: String) {
        change { s ->
            s.copy(
                incoming = s.incoming.filter { it.pubkey != pubkey },
                handledUntil = s.handledUntil + (pubkey to NostrEvent.now()),
            )
        }
    }

    /** Take back a request I sent: it is deleted here and the other phone is told to drop it. */
    suspend fun cancel(pubkey: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        change { s -> s.copy(outgoing = s.outgoing.filter { it.pubkey != pubkey }) }
        if (sendControl(k, pubkey, CONTROL_CANCEL) > 0) ActionResult.OK else ActionResult.OFFLINE
    }

    /** Stop following. Nobody is told. */
    suspend fun removeFriend(pubkey: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        publishContacts(k, state.value.following - pubkey)
    }

    private suspend fun follow(k: NostrKeys, pubkey: String): ActionResult {
        change { s -> s.copy(outgoing = s.outgoing.filter { it.pubkey != pubkey }) }
        return publishContacts(k, state.value.following + pubkey)
    }

    private suspend fun publishContacts(k: NostrKeys, wanted: Set<String>): ActionResult {
        // Do not overwrite a list published from another phone: fetch it first the very first time.
        if (state.value.contactsEvent == null) runCatching { syncContacts(k) }
        val previous = state.value.contactsEvent?.let { NostrEvent.fromJson(it) }
        val tags = previous?.tags.orEmpty().filter { it.firstOrNull() != "p" } + wanted.sorted().map { listOf("p", it) }
        val event = NostrEvent.sign(k, Kinds.CONTACTS, tags, previous?.content.orEmpty())
        change { s -> s.copy(following = wanted, contactsEvent = event.toJson()) }
        return publishResult(event)
    }

    // ───────────────────────────── Mute, block, report ─────────────────────────────

    suspend fun mute(pubkey: String, on: Boolean = true): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        if (pubkey == k.publicKey) return@withContext ActionResult.REJECTED
        change { s -> s.copy(muted = if (on) s.muted + pubkey else s.muted - pubkey) }
        publishMuteList(k)
    }

    /** Blocking also removes the person from my friends and drops their requests (both ways). */
    suspend fun block(pubkey: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        if (pubkey == k.publicKey) return@withContext ActionResult.REJECTED
        val wasFollowing = pubkey in state.value.following
        change { s ->
            s.copy(
                blocked = s.blocked + pubkey,
                muted = s.muted - pubkey,
                followers = s.followers - pubkey,
                incoming = s.incoming.filter { it.pubkey != pubkey },
                outgoing = s.outgoing.filter { it.pubkey != pubkey },
            )
        }
        val list = publishMuteList(k)
        if (wasFollowing) publishContacts(k, state.value.following - pubkey)
        list
    }

    suspend fun unblock(pubkey: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        change { s -> s.copy(blocked = s.blocked - pubkey) }
        publishMuteList(k)
    }

    private suspend fun publishMuteList(k: NostrKeys): ActionResult {
        val s = state.value
        val event = MuteList.build(k, MuteList.Entries(muted = s.muted, blocked = s.blocked))
        return publishResult(event)
    }

    /** NIP-56 report (kind 1984). The person (and the post) disappear for me right away. */
    suspend fun report(pubkey: String, reason: ReportReason, postId: String? = null, note: String = ""): ActionResult =
        withContext(Dispatchers.IO) {
            val k = ready() ?: return@withContext ActionResult.REJECTED
            if (pubkey == k.publicKey) return@withContext ActionResult.REJECTED
            change { s ->
                s.copy(
                    reported = if (postId == null) s.reported + pubkey else s.reported,
                    hiddenPosts = if (postId != null) s.hiddenPosts + postId else s.hiddenPosts,
                )
            }
            val tags = buildList {
                add(listOf("p", pubkey, reason.code))
                postId?.let { add(listOf("e", it, reason.code)) }
            }
            publishResult(NostrEvent.sign(k, Kinds.REPORT, tags, note.trim().take(500)))
        }

    // ───────────────────────────── Posts (only deletion and the private-post encryption for now) ─────────────────────────────

    /** NIP-09: asks relays to delete my own events. */
    suspend fun deletePosts(eventIds: Collection<String>): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val ids = eventIds.filter { it.length == 64 }.distinct()
        if (ids.isEmpty()) return@withContext ActionResult.REJECTED
        var result = ActionResult.OK
        ids.chunked(100).forEach { chunk ->
            val tags = chunk.map { listOf("e", it) } + listOf(listOf("k", Kinds.TEXT_NOTE.toString()))
            if (publishResult(NostrEvent.sign(k, Kinds.DELETION, tags, "")) != ActionResult.OK) result = ActionResult.OFFLINE
        }
        result
    }

    /** The ids of my public Dezzy posts found on the relays (to count them before deleting). */
    suspend fun myPostIds(): List<String> = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext emptyList()
        RelayPool.query(
            listOf(NostrFilter(authors = listOf(k.publicKey), kinds = listOf(Kinds.TEXT_NOTE), tags = mapOf("#t" to listOf(SocialUser.APP_TAG)), limit = 500)),
        ).map { it.id }.distinct()
    }

    /** Finds my public Dezzy posts on the relays and deletes them all. */
    suspend fun deleteAllMyPosts(): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val mine = RelayPool.query(
            listOf(NostrFilter(authors = listOf(k.publicKey), kinds = listOf(Kinds.TEXT_NOTE), tags = mapOf("#t" to listOf(SocialUser.APP_TAG)), limit = 500)),
        )
        if (mine.isEmpty()) ActionResult.OK else deletePosts(mine.map { it.id })
    }

    /**
     * Encrypts [text] separately for each friend (and for me) and sends it through their private inbox.
     * No screen uses this yet. Returns how many inboxes took it.
     */
    suspend fun sendPrivatePost(text: String, extraTags: List<List<String>> = emptyList()): Int = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext 0
        val tags = listOf(listOf("t", SocialUser.APP_TAG)) + extraTags + listOf(listOf(CONTROL_TAG, CONTROL_PRIVATE_POST))
        val rumor = NostrEvent.rumor(k.publicKey, Kinds.TEXT_NOTE, tags, text)
        sendWrapped(k, rumor, state.value.friends + k.publicKey)
    }

    /** Sends a friends-only clip (the private message of [ClipCodec.fromKeyMessage]) to each friend and to me. Returns how many inboxes took it. */
    suspend fun sendClipToFriends(rumor: NostrEvent): Int = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext 0
        sendWrapped(k, rumor, state.value.friends + k.publicKey)
    }

    // ───────────────────────────── Privacy ─────────────────────────────

    /** Changes the privacy settings. When the account turns private or public, the profile is published again. */
    suspend fun setPrivacy(republish: Boolean = true, edit: (PrivacySettings) -> PrivacySettings): ActionResult = withContext(Dispatchers.IO) {
        ready() ?: return@withContext ActionResult.REJECTED
        val before = state.value.privacy
        val after = edit(before)
        change { it.copy(privacy = after) }
        if (republish && after.isPrivate != before.isPrivate) updateMyProfile { it } else ActionResult.OK
    }

    // ───────────────────────────── Sign out ─────────────────────────────

    /** Deletes the key and everything cached. The account only comes back with the 12 words (or the nsec). */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        wanted = false
        stopInbox()
        chatStore.close()
        groupStore.close()
        ChatNotifier.clearAll(context)
        runCatching { ChatSyncWorker.cancel(context) }
        identity.signOut()
        runCatching { ClipKeyStore.of(context).clear() }
        state.value = SocialState()
        runCatching { File(context.filesDir, "social").deleteRecursively() }
        dmRelaysCache.clear()
    }

    // ───────────────────────────── Private inbox (NIP-17 / NIP-59) ─────────────────────────────

    private fun startInbox() {
        val k = keys ?: return
        if (inboxJob?.isActive == true) return
        inboxJob = scope.launch {
            val filter = NostrFilter(
                kinds = listOf(Kinds.GIFT_WRAP),
                tags = mapOf("#p" to listOf(k.publicKey)),
                since = NostrEvent.now() - CLOCK_MARGIN,
            )
            runCatching { RelayPool.stream(listOf(filter)).collect { handle(k, it) } }
                .onFailure { Timber.tag("Social").w("Inbox stream ended: ${it.javaClass.simpleName}") }
        }
    }

    private fun stopInbox() {
        inboxJob?.cancel()
        inboxJob = null
        started = false
    }

    private suspend fun syncInboxOnce(k: NostrKeys) {
        val last = state.value.lastInboxSync
        val filter = NostrFilter(
            kinds = listOf(Kinds.GIFT_WRAP),
            tags = mapOf("#p" to listOf(k.publicKey)),
            since = if (last > 0) last - CLOCK_MARGIN else null,
            limit = 500,
        )
        RelayPool.query(listOf(filter), timeoutMs = 10_000).forEach { handle(k, it) }
        change { it.copy(lastInboxSync = NostrEvent.now()) }
        chatStore.flush()
    }

    /** One check of the inbox with the app closed (the 15-minute worker). Gives up quietly when there is no account or no network. */
    suspend fun syncInboxInBackground() = withContext(Dispatchers.IO) {
        withTimeoutOrNull(15_000) { identity.awaitLoaded() } ?: return@withContext
        val k = withTimeoutOrNull(15_000) { ready() } ?: return@withContext
        withTimeoutOrNull(60_000) { runCatching { syncInboxOnce(k) } }
        chatStore.flush()
    }

    private suspend fun handle(k: NostrKeys, wrap: NostrEvent) {
        val rumor = withContext(Dispatchers.Default) { GiftWrap.unwrap(wrap, k) } ?: return
        // a message or a change of a group chat (several people tagged)
        if ((rumor.kind == Kinds.CHAT_MESSAGE || rumor.kind == Kinds.FILE_MESSAGE) && handleGroup(k, rumor)) return
        // chat messages: both the ones people send me and the copy I keep of my own (so history comes back on a new phone)
        if ((rumor.kind == Kinds.CHAT_MESSAGE || rumor.kind == Kinds.FILE_MESSAGE) && rumor.tagValues(CONTROL_TAG).isEmpty()) {
            handleChat(k, rumor)
            return
        }
        // a friends-only clip (its key): kept for the Clips screen, never shown as a chat bubble; my own copy counts too
        if (rumor.kind == Kinds.CHAT_MESSAGE && rumor.tagValues(CONTROL_TAG).firstOrNull() == ClipCodec.CONTROL) {
            if (rumor.pubkey !in state.value.blocked) ClipCodec.fromKeyMessage(rumor)?.let { ClipKeyStore.of(context).add(k.publicKey, it) }
            return
        }
        if (rumor.pubkey == k.publicKey) return
        val sender = rumor.pubkey
        if (sender in state.value.blocked) return
        if (rumor.kind != Kinds.CHAT_MESSAGE) return
        when (rumor.tagValues(CONTROL_TAG).firstOrNull()) {
            CONTROL_REQUEST -> {
                val s = state.value
                if (s.handledUntil[sender]?.let { rumor.createdAt <= it } == true) return
                if (sender in s.friends || s.incoming.any { it.pubkey == sender }) return
                change { it.copy(incoming = it.incoming + SocialRequest(sender, rumor.createdAt)) }
                runCatching { loadProfiles(listOf(sender)) }
            }
            CONTROL_APPROVED -> {
                val sent = state.value.outgoing.firstOrNull { it.pubkey == sender } ?: return
                if (rumor.createdAt < sent.createdAt - SKEW) return
                // They accepted: they follow me, and I follow them, so we are friends.
                change { it.copy(followers = it.followers + sender) }
                follow(k, sender)
                runCatching { loadProfiles(listOf(sender)) }
            }
            CONTROL_CANCEL -> {
                change { s ->
                    s.copy(
                        incoming = s.incoming.filter { it.pubkey != sender },
                        handledUntil = s.handledUntil + (sender to maxOf(rumor.createdAt, s.handledUntil[sender] ?: 0L)),
                    )
                }
            }
            // CONTROL_PRIVATE_POST: nothing shows it yet (a later step)
        }
    }

    // ───────────────────────────── Chats (NIP-17 kind 14) ─────────────────────────────

    private suspend fun chatsSince(): Long {
        state.value.chatsSince.takeIf { it > 0 }?.let { return it }
        val now = NostrEvent.now()
        change { if (it.chatsSince == 0L) it.copy(chatsSince = now) else it }
        return state.value.chatsSince
    }

    private suspend fun handleChat(k: NostrKeys, rumor: NostrEvent) {
        val message = ChatCodec.parse(rumor, k.publicKey) ?: return
        val peer = message.peer
        val s = state.value
        if (peer in s.blocked) return
        val existing = chatStore.stateOf(peer)
        val target = if (message.fromMe) {
            ChatState.NORMAL
        } else {
            ChatRules.stateForIncoming(existing, false, s.privacy.whoCanWrite, peer in s.friends) ?: return
        }
        if (existing == null && target == ChatState.REQUEST && chatStore.requestCount() >= ChatRules.MAX_REQUESTS) return
        val since = chatsSince()
        val fresh = chatStore.add(peer, listOf(message), target, readUpToIfNew = since)
        if (message.fromMe || fresh.isEmpty()) return
        // no notice for old messages (history coming back), for muted people, or for the 2nd+ message of a request
        if (message.createdAt < since || message.createdAt < NostrEvent.now() - NOTICE_MAX_AGE || peer in s.hidden) return
        if (state.value.profiles[peer] == null) runCatching { loadProfiles(listOf(peer)) }
        val name = state.value.profiles[peer]?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, peer.take(6))
        when {
            target == ChatState.NORMAL -> ChatNotifier.notifyMessage(context, peer, name, ChatNotifier.preview(context, message), message.createdAt)
            existing == null -> ChatNotifier.notifyRequest(context, peer, name)
        }
    }

    fun observeChat(peer: String): Flow<List<ChatMessage>> =
        combine(chatStore.threads.map { it[peer]?.messages.orEmpty() }.distinctUntilChanged(), blocked) { messages, blockedNow ->
            // in a group, what blocked people wrote is left out
            if (peer in blockedNow) emptyList() else messages.filter { it.sender.isEmpty() || it.sender !in blockedNow }
        }

    /** NORMAL, REQUEST (a stranger waiting for my answer), HIDDEN (a deleted request) or null (no conversation yet). */
    fun observeChatState(peer: String): Flow<ChatState?> =
        combine(chatStore.threads.map { it[peer]?.state }.distinctUntilChanged(), state.map { peer in it.friends }.distinctUntilChanged()) { chatState, isFriend ->
            if (chatState == ChatState.REQUEST && isFriend) ChatState.NORMAL else chatState
        }.distinctUntilChanged()

    /** Everything that arrived so far in this chat counts as read, and its notice goes away. */
    fun markChatRead(peer: String) {
        chatStore.markRead(peer)
        ChatNotifier.clear(context, peer)
    }

    /** Answering a chat request by writing back, or the Accept button: the conversation moves to Chats. */
    suspend fun acceptChatRequest(peer: String) {
        chatStore.setState(peer, ChatState.NORMAL)
        chatStore.flush()
    }

    /** Hides a chat request and drops its messages. If they write again it stays hidden. */
    suspend fun deleteChatRequest(peer: String) {
        chatStore.setState(peer, ChatState.HIDDEN)
        ChatNotifier.clear(context, peer)
        chatStore.flush()
    }

    /**
     * Sends a message: it is saved right away as "sending", then sealed once for the other person and once for me
     * (that copy brings the history back on a new phone) and published to their private-message relays.
     * OFFLINE = saved but not delivered; the chat shows "not sent, tap to retry".
     */
    suspend fun sendChat(peer: String, text: String, song: ChatSong? = null, inviteCode: String? = null): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        groupStore.get(peer)?.let { return@withContext sendToGroup(k, it, text, song, inviteCode) }
        if (peer.length != 64 || peer == k.publicKey || peer in state.value.blocked) return@withContext ActionResult.REJECTED
        val code = inviteCode?.let { ChatCodec.inviteCode(it) }
        if (text.isBlank() && song == null && code == null) return@withContext ActionResult.REJECTED
        val (rumor, message) = ChatCodec.compose(k.publicKey, peer, text, song, code, NostrEvent.now())
        chatStore.add(peer, listOf(message), ChatState.NORMAL, readUpToIfNew = message.createdAt)
        chatStore.markRead(peer)
        // in the repository's own scope: leaving the screen must not leave the message "sending" forever
        scope.async { deliver(k, rumor, peer, message.id) }.await()
    }

    /** Sends again a message that was not delivered (the same message, so the other phone does not show it twice). */
    suspend fun retryChat(peer: String, id: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        if (peer in state.value.blocked) return@withContext ActionResult.REJECTED
        val message = chatStore.threads.value[peer]?.messages?.firstOrNull { it.id == id && it.fromMe && it.status == SendStatus.FAILED }
            ?: return@withContext ActionResult.REJECTED
        chatStore.setStatus(peer, id, SendStatus.SENDING)
        // a voice note that never got uploaded starts from the upload again
        if (message.voice != null && message.voice.url.isEmpty()) return@withContext scope.async { uploadAndDeliver(k, message) }.await()
        val group = groupStore.get(peer)
        val rumor = if (group != null) GroupCodec.rumorOf(k.publicKey, message, group) else ChatCodec.rumorOf(k.publicKey, message)
        scope.async { deliver(k, rumor, peer, id, recipientsOf(k, peer)) }.await()
    }

    /**
     * Sends a voice note: the recording is encrypted on the phone (a new key each time), saved in the chat as "sending" and
     * uploaded encrypted to Blossom; then the kind 15 message goes out like any other. If the upload fails the note stays as
     * "not sent, tap to retry". The recording file is deleted afterwards.
     */
    suspend fun sendVoice(peer: String, clip: VoiceClip): ActionResult = withContext(Dispatchers.IO) {
        val k = ready()
        val plain = runCatching { clip.file.readBytes() }.getOrNull()
        clip.file.delete()
        if (k == null || plain == null || plain.isEmpty()) return@withContext ActionResult.REJECTED
        if (peer.length != 64 || peer == k.publicKey || peer in state.value.blocked) return@withContext ActionResult.REJECTED
        val sealed = VoiceCrypto.seal(plain)
        val localId = "pending-" + CryptoUtils.randomBytes(8).toHex()
        val voice = ChatVoice("", sealed.key, sealed.nonce, sealed.hash, clip.seconds.coerceIn(1, ChatCodec.VOICE_MAX_SECONDS))
        val message = ChatMessage(localId, peer, fromMe = true, createdAt = NostrEvent.now(), voice = voice, status = SendStatus.SENDING)
        // the encrypted copy (for the upload and any retry) and the audio itself (so I can play it) wait in the cache
        val saved = runCatching {
            VoiceFiles.pending(context, localId)!!.writeBytes(sealed.cipher)
            VoiceFiles.audio(context, localId)!!.writeBytes(plain)
        }.isSuccess
        if (!saved) return@withContext ActionResult.REJECTED
        chatStore.add(peer, listOf(message), ChatState.NORMAL, readUpToIfNew = message.createdAt)
        chatStore.markRead(peer)
        scope.async { uploadAndDeliver(k, message) }.await()
    }

    /** Uploads the encrypted audio of a pending voice note, gives the message its real id and sends it. */
    private suspend fun uploadAndDeliver(k: NostrKeys, pending: ChatMessage): ActionResult {
        val voice = pending.voice ?: return ActionResult.REJECTED
        val cipher = VoiceFiles.pending(context, pending.id)?.takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }
        val url = cipher?.let { SocialMedia.upload(k, it, "application/octet-stream") }
        if (url == null) {
            chatStore.setStatus(pending.peer, pending.id, SendStatus.FAILED)
            chatStore.flush()
            return ActionResult.OFFLINE
        }
        val group = groupStore.get(pending.peer)
        val (rumor, sent) = if (group != null) {
            GroupCodec.composeVoice(k.publicKey, group, voice.copy(url = url), pending.createdAt)
        } else {
            ChatCodec.composeVoice(k.publicKey, pending.peer, voice.copy(url = url), pending.createdAt)
        }
        VoiceFiles.rename(context, pending.id, sent.id)
        VoiceFiles.pending(context, pending.id)?.delete()
        chatStore.replace(pending.peer, pending.id, sent)
        return deliver(k, rumor, pending.peer, sent.id, recipientsOf(k, pending.peer))
    }

    /** The decrypted audio of a voice note, downloaded when it is not on the phone yet. Null when it cannot be had. */
    suspend fun voiceFile(message: ChatMessage): File? = withContext(Dispatchers.IO) {
        val voice = message.voice ?: return@withContext null
        if (voice.url.isEmpty()) VoiceFiles.audio(context, message.id)?.takeIf { it.isFile } else VoiceFiles.ensure(context, message.id, voice)
    }

    /**
     * Time capsule / hidden dedication: seals [plain] on the phone (new key each time), uploads it encrypted and tells [peer] in a
     * normal encrypted chat message ([label] and the link). REJECTED if too big, not signed in or [peer] is not allowed.
     */
    suspend fun sendSealedExtra(peer: String, label: String, kind: String, openAt: Long, plain: ByteArray): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        if (plain.isEmpty() || peer.length != 64 || peer == k.publicKey || peer in state.value.blocked) return@withContext ActionResult.REJECTED
        val sealed = VoiceCrypto.seal(plain)
        if (sealed.cipher.size > ExtraLink.MAX_CIPHER_BYTES) return@withContext ActionResult.REJECTED
        val url = SocialMedia.upload(k, sealed.cipher, "application/octet-stream") ?: return@withContext ActionResult.OFFLINE
        sendChat(peer, label.take(300) + "\n" + ExtraLink(url, sealed.key, sealed.nonce, sealed.hash, kind, openAt).text())
    }

    /** The decrypted bytes of a capsule / dedication, or null when it cannot be downloaded or does not open. */
    suspend fun openSealedExtra(link: ExtraLink): ByteArray? = withContext(Dispatchers.IO) {
        val cipher = SocialMedia.download(link.url, ExtraLink.MAX_CIPHER_BYTES) ?: return@withContext null
        VoiceCrypto.open(cipher, link.key, link.nonce, link.hash)
    }

    /** Chats and messages that match [query] (blocked people and deleted requests are left out). [nameOf] gives the name shown for a key. */
    fun searchChats(query: String, nameOf: (String) -> String): ChatSearchResult {
        val s = state.value
        val threads = chatStore.threads.value.values.filter { it.peer !in s.blocked && it.state != ChatState.HIDDEN }
        return ChatSearch.search(query, threads, s.friends.filter { it !in s.blocked }, nameOf)
    }

    // ───────────────────────────── Group chats (NIP-17 with several people) ─────────────────────────────

    fun group(id: String): ChatGroup? = groupStore.get(id)

    fun observeGroup(id: String): Flow<ChatGroup?> = groupStore.groups.map { it[id] }.distinctUntilChanged()

    /**
     * Reads [rumor] as a message or a change of a group. False when it is not about a group (the caller goes on with it);
     * true when it was used or thrown away (a blocked sender, a stranger who may not write to me, someone who is not in the group).
     */
    private suspend fun handleGroup(k: NostrKeys, rumor: NostrEvent): Boolean {
        val incoming = GroupCodec.parse(rumor, k.publicKey) ?: return false
        val s = state.value
        val message = incoming.message
        val sender = rumor.pubkey
        val mine = sender == k.publicKey
        if (!mine && sender in s.blocked) return true
        val known = groupStore.get(incoming.id)
        val current: ChatGroup
        if (known == null) {
            // a group I do not know: only someone who may write to me can bring me into one, and a goodbye does not make one
            if ((!mine && !s.canWriteToMe(sender)) || message.event?.type == GroupCodec.LEFT) return true
            val name = incoming.name.ifEmpty { context.getString(R.string.social_group_default_name) }
            current = ChatGroup(incoming.id, name, incoming.cover, incoming.members, message.createdAt)
            groupStore.put(current)
        } else {
            if (sender !in known.members) return true
            current = known
        }
        val group = GroupCodec.applyEvent(current, incoming, k.publicKey)
        if (group != current) groupStore.put(group)
        if (group.left) return true
        val since = chatsSince()
        val fresh = chatStore.add(group.id, listOf(message), ChatState.NORMAL, readUpToIfNew = since)
        // changes of the group make no notice, and neither do my own messages, old ones, muted people or a muted group
        if (mine || fresh.isEmpty() || message.event != null || group.muted) return true
        if (message.createdAt < since || message.createdAt < NostrEvent.now() - NOTICE_MAX_AGE || sender in s.hidden) return true
        if (state.value.profiles[sender] == null) runCatching { loadProfiles(listOf(sender)) }
        val who = state.value.profiles[sender]?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, sender.take(6))
        ChatNotifier.notifyMessage(context, group.id, group.name, ChatNotifier.preview(context, message), message.createdAt, senderName = who)
        return true
    }

    private suspend fun sendToGroup(k: NostrKeys, group: ChatGroup, text: String, song: ChatSong?, inviteCode: String?): ActionResult {
        if (group.left) return ActionResult.REJECTED
        val code = inviteCode?.let { ChatCodec.inviteCode(it) }
        if (text.isBlank() && song == null && code == null) return ActionResult.REJECTED
        val (rumor, message) = GroupCodec.compose(k.publicKey, group, text, song, code, NostrEvent.now())
        chatStore.add(group.id, listOf(message), ChatState.NORMAL, readUpToIfNew = message.createdAt)
        chatStore.markRead(group.id)
        return scope.async { deliver(k, rumor, group.id, message.id, recipientsOf(k, group.id)) }.await()
    }

    /** Shows a change of the group in its chat and sends it to [to]. */
    private suspend fun sendGroupEvent(k: NostrKeys, group: ChatGroup, type: String, who: List<String>, at: Long, to: List<String>): ActionResult {
        val (rumor, message) = GroupCodec.eventRumor(k.publicKey, group, type, who, at)
        chatStore.add(group.id, listOf(message), ChatState.NORMAL, readUpToIfNew = at)
        chatStore.markRead(group.id)
        return scope.async { deliver(k, rumor, group.id, message.id, to) }.await()
    }

    /**
     * Makes a group of me and [members]. Only friends get in (blocked people and strangers are left out), at least 3 people and at most 25 in all.
     * Returns the group id, or null when it cannot be made. The same people in the same group give the chat that already exists.
     */
    suspend fun createGroup(name: String, cover: String, members: Collection<String>): String? = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext null
        val s = state.value
        val chosen = GroupRules.eligible(emptyList(), members, k.publicKey, s.friends, s.blocked)
        val cleanName = GroupRules.cleanName(name)
        if (cleanName.isEmpty() || chosen.size + 1 < GroupRules.MIN_MEMBERS) return@withContext null
        val everyone = (chosen + k.publicKey).sorted()
        val id = GroupRules.idOf(everyone)
        groupStore.get(id)?.takeIf { !it.left }?.let { return@withContext it.id }
        val at = NostrEvent.now()
        val group = ChatGroup(id, cleanName, GroupRules.cleanCover(cover), everyone, at)
        groupStore.put(group)
        sendGroupEvent(k, group, GroupCodec.CREATED, emptyList(), at, chosen)
        id
    }

    /** Changes the name and, when [cover] is not null, the cover of a group, and tells the members. */
    suspend fun renameGroup(id: String, name: String, cover: String? = null): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val group = groupStore.get(id)?.takeIf { !it.left } ?: return@withContext ActionResult.REJECTED
        val at = NostrEvent.now()
        val updated = group.copy(
            name = GroupRules.cleanName(name).ifEmpty { group.name },
            cover = if (cover != null) GroupRules.cleanCover(cover) else group.cover,
            updatedAt = at,
        )
        groupStore.put(updated)
        sendGroupEvent(k, updated, GroupCodec.RENAMED, emptyList(), at, recipientsOf(k, id))
    }

    /** Adds friends to a group (the limit of 25 and the friends-only rule apply) and tells everyone. */
    suspend fun addToGroup(id: String, friends: Collection<String>): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val group = groupStore.get(id)?.takeIf { !it.left } ?: return@withContext ActionResult.REJECTED
        val s = state.value
        val added = GroupRules.eligible(group.members, friends, k.publicKey, s.friends, s.blocked)
        if (added.isEmpty()) return@withContext ActionResult.REJECTED
        val at = NostrEvent.now()
        val updated = group.copy(members = (group.members + added).sorted(), updatedAt = at)
        groupStore.put(updated)
        sendGroupEvent(k, updated, GroupCodec.ADDED, added, at, recipientsOf(k, id))
    }

    /** Leaves a group: the others are told, and the group and its messages disappear from this phone's Chats. */
    suspend fun leaveGroup(id: String): ActionResult = withContext(Dispatchers.IO) {
        val k = ready() ?: return@withContext ActionResult.REJECTED
        val group = groupStore.get(id)?.takeIf { !it.left } ?: return@withContext ActionResult.REJECTED
        val at = NostrEvent.now()
        val remaining = group.members.filter { it != k.publicKey }
        val after = group.copy(members = remaining, updatedAt = at, leftAt = at)
        groupStore.put(after)
        val result = sendGroupEvent(k, after, GroupCodec.LEFT, listOf(k.publicKey), at, remaining.filter { it !in state.value.blocked })
        chatStore.setState(id, ChatState.HIDDEN)
        ChatNotifier.clear(context, id)
        chatStore.flush()
        result
    }

    fun muteGroup(id: String, on: Boolean) {
        groupStore.update(id) { it.copy(muted = on) }
        if (on) ChatNotifier.clear(context, id)
    }

    /** Who gets a message of this chat: the other person, or every member of a group (blocked ones and me left out). */
    private fun recipientsOf(k: NostrKeys, peer: String): List<String> =
        groupStore.get(peer)?.members?.filter { it != k.publicKey && it !in state.value.blocked } ?: listOf(peer)

    private suspend fun deliver(k: NostrKeys, rumor: NostrEvent, peer: String, id: String, to: List<String> = listOf(peer)): ActionResult = coroutineScope {
        val mine = async { sendWrapped(k, rumor, listOf(k.publicKey)) }
        val delivered = sendWrapped(k, rumor, to)
        mine.await()
        chatStore.setStatus(peer, id, if (delivered > 0) SendStatus.SENT else SendStatus.FAILED)
        chatStore.flush()
        if (delivered > 0) ActionResult.OK else ActionResult.OFFLINE
    }

    // ───────────────────────────── Sending ─────────────────────────────

    private suspend fun publishResult(event: NostrEvent, relays: Collection<String> = RelayPool.DEFAULT_RELAYS): ActionResult =
        if (RelayPool.publish(event, relays) > 0) ActionResult.OK else ActionResult.OFFLINE

    private suspend fun sendControl(k: NostrKeys, peer: String, control: String): Int {
        val rumor = NostrEvent.rumor(k.publicKey, Kinds.CHAT_MESSAGE, listOf(listOf("p", peer), listOf(CONTROL_TAG, control)), "")
        return sendWrapped(k, rumor, listOf(peer))
    }

    /** Wraps [rumor] once per recipient (only they can open it) and publishes it to the relays they listen on. */
    private suspend fun sendWrapped(k: NostrKeys, rumor: NostrEvent, recipients: Collection<String>): Int {
        var delivered = 0
        recipients.distinct().forEach { recipient ->
            val wrap = withContext(Dispatchers.Default) { GiftWrap.wrap(rumor, k, recipient) }
            if (RelayPool.publish(wrap, dmRelaysOf(recipient)) > 0) delivered++
        }
        return delivered
    }

    /** Where a person says they receive private messages (kind 10050), plus the default relays. */
    private suspend fun dmRelaysOf(pubkey: String): List<String> {
        dmRelaysCache[pubkey]?.let { return it }
        val listed = runCatching {
            RelayPool.query(listOf(NostrFilter(authors = listOf(pubkey), kinds = listOf(Kinds.DM_RELAYS), limit = 1)), timeoutMs = 4000)
                .maxByOrNull { it.createdAt }
                ?.tags?.filter { it.firstOrNull() == "relay" }?.mapNotNull { it.getOrNull(1) }
                ?.filter { it.startsWith("wss://") }
                .orEmpty()
        }.getOrDefault(emptyList())
        val merged = (listed.take(4) + RelayPool.DEFAULT_RELAYS).distinct()
        dmRelaysCache[pubkey] = merged
        return merged
    }

    /** The relays to reach [pubkey] for a call: the same ones their private messages use, plus the default ones. */
    suspend fun callRelays(pubkey: String): List<String> = dmRelaysOf(pubkey)

    /**
     * Adds a line to the call log of the 1:1 chat with [peer]. It stays on this phone: nothing is sent.
     * The id comes from the call, so the same call is never written twice.
     */
    suspend fun logCall(peer: String, callId: String, log: CallLog, atSeconds: Long) {
        if (ready() == null || peer.length != 64) return
        val message = ChatMessage("call-$callId", peer, fromMe = log.outgoing, createdAt = atSeconds, call = log)
        val chatState = chatStore.stateOf(peer)?.takeIf { it != ChatState.HIDDEN } ?: ChatState.NORMAL
        chatStore.add(peer, listOf(message), chatState, readUpToIfNew = atSeconds)
        chatStore.flush()
    }

    private suspend fun publishDmRelaysOnce(k: NostrKeys) {
        if (state.value.dmRelaysPublished) return
        val event = NostrEvent.sign(k, Kinds.DM_RELAYS, RelayPool.DEFAULT_RELAYS.map { listOf("relay", it) }, "")
        if (RelayPool.publish(event) > 0) change { it.copy(dmRelaysPublished = true) }
    }

    private companion object {
        const val CONTROL_TAG = SocialUser.APP_TAG
        const val CONTROL_REQUEST = "follow_request"
        const val CONTROL_APPROVED = "follow_approved"
        const val CONTROL_CANCEL = "follow_cancel"
        const val CONTROL_PRIVATE_POST = "private_post"
        const val CLOCK_MARGIN = 3 * 24 * 60 * 60L
        const val SKEW = 120L
        const val NOTICE_MAX_AGE = 7 * 24 * 60 * 60L
        const val OFFLINE_GRACE_MS = 4000L
        const val PROFILE_CACHE_MAX = 400
        const val INVITATIONS_MAX = 20
    }
}
