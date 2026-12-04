// ClipsFriendsRepository.kt: clips of friends over Nostr. Reads the public clips (kind 22) of the people I follow and the
// friends-only ones that arrived by private message, publishes mine (public: the video as it is on Blossom; friends only: the
// video encrypted with VoiceCrypto and the event with the key sent by NIP-17 to each friend), and reads / writes their comments.
// It reuses SocialRepository (friends, mute lists, private inbox), SocialMedia (Blossom) and PostCodec (comments).

package com.mochyy.mochymusic.clips

import android.content.Context
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.SocialIdentity
import com.mochyy.mochymusic.social.SocialMedia
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.social.VoiceCrypto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class ClipPublishResult { Ok, Offline, NoFriends, NoAccount }

@Singleton
class ClipsFriendsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: SocialIdentity,
    private val social: SocialRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val keyStore = ClipKeyStore.of(context)
    private val publicClips = MutableStateFlow<List<FriendClip>>(emptyList())
    private val refreshLock = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** the clips the Friends tab shows: public ones of the people I follow, and the friends-only ones I received or made */
    val clips: StateFlow<List<FriendClip>> = combine(
        publicClips, keyStore.events, social.following, social.hidden, social.me,
    ) { pub, priv, following, hidden, me ->
        FriendClipRules.visible(pub + priv.mapNotNull(ClipCodec::parse), me, following, hidden)
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val me: StateFlow<String?> get() = social.me
    val profiles: StateFlow<Map<String, SocialUser>> get() = social.profiles
    val friendCount: Int get() = social.friends.value.size

    init {
        scope.launch { social.me.collectLatest { account -> if (account != null) keyStore.open(account) else publicClips.value = emptyList() } }
    }

    /** asks the relays for the newest public clips of the people I follow (the private ones arrive through the inbox) */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val k = identity.keys.value ?: return@withContext
        if (!refreshLock.tryLock()) return@withContext
        _refreshing.value = true
        try {
            social.awaitReady()
            keyStore.open(k.publicKey)
            val filters = (social.following.value + k.publicKey).toList().chunked(AuthorsPerFilter).map {
                NostrFilter(authors = it, kinds = listOf(ClipCodec.KIND), tags = mapOf("#t" to listOf(SocialUser.APP_TAG)), limit = PerFilter)
            }
            val found = runCatching { RelayPool.query(filters, timeoutMs = 9000) }.getOrDefault(emptyList()).mapNotNull(ClipCodec::parse)
            publicClips.value = (found + publicClips.value).distinctBy { it.id }.sortedByDescending { it.createdAt }.take(KeepPublic)
            runCatching { social.loadProfiles(found.map { it.author }.distinct().filter { social.cachedProfile(it) == null }.take(60)) }
        } finally {
            _refreshing.value = false
            refreshLock.unlock()
        }
    }

    /**
     * Publishes a clip. [everyone] = "Todos en Nostr": the video as it is, public. Otherwise "Amigos": encrypted, and only the friends
     * (and I) get the event with the key. The video has no sound and no location already (see [ClipVideoPrep]).
     */
    suspend fun publish(
        video: ClipVideo,
        caption: String,
        song: ChatSong?,
        songStartSec: Int,
        songLengthSec: Int,
        everyone: Boolean,
    ): ClipPublishResult = withContext(Dispatchers.IO) {
        val k = identity.keys.value ?: return@withContext ClipPublishResult.NoAccount
        social.awaitReady()
        if (!everyone && social.friends.value.isEmpty()) return@withContext ClipPublishResult.NoFriends
        val prepared = video.prepared
        val base = ClipDraft(
            caption = ClipCodec.cleanCaption(caption), url = "", poster = null, mime = prepared.mime, hash = "",
            width = video.width, height = video.height, durationSec = video.durationSec,
            song = song, songStartSec = songStartSec, songLengthSec = songLengthSec,
        )
        if (everyone) {
            val url = SocialMedia.upload(k, prepared.video, prepared.mime) ?: return@withContext ClipPublishResult.Offline
            val poster = SocialMedia.upload(k, prepared.poster, "image/jpeg")
            val event = ClipCodec.compose(k, base.copy(url = url, poster = poster, hash = CryptoUtils.sha256(prepared.video).toHex()))
            ClipCodec.parse(event)?.let { mine -> publicClips.value = listOf(mine) + publicClips.value }
            return@withContext if (RelayPool.publish(event) > 0) ClipPublishResult.Ok else ClipPublishResult.Offline
        }
        val sealed = VoiceCrypto.seal(prepared.video)
        val url = SocialMedia.upload(k, sealed.cipher, "application/octet-stream") ?: return@withContext ClipPublishResult.Offline
        val event = ClipCodec.compose(k, base.copy(url = url, hash = sealed.hash, key = sealed.key, nonce = sealed.nonce))
        keyStore.add(k.publicKey, event)
        val delivered = social.sendClipToFriends(ClipCodec.keyMessage(k.publicKey, event))
        if (delivered > 0) ClipPublishResult.Ok else ClipPublishResult.Offline
    }

    /**
     * The file to play for a friends-only clip: the encrypted video is downloaded, opened with the clip's key and kept in the cache
     * (a few at a time). Null when it cannot be had or does not open. A public clip plays straight from its address instead.
     */
    suspend fun localFile(clip: FriendClip): File? = withContext(Dispatchers.IO) {
        val key = clip.key ?: return@withContext null
        val nonce = clip.nonce ?: return@withContext null
        val dir = File(context.cacheDir, "clips_friends").apply { mkdirs() }
        val file = File(dir, "${clip.id}.mp4")
        if (file.isFile && file.length() > 0) return@withContext file
        val cipher = SocialMedia.download(clip.url, MaxBytes) ?: return@withContext null
        val plain = VoiceCrypto.open(cipher, key, nonce, clip.hash) ?: return@withContext null
        runCatching {
            file.writeBytes(plain)
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KeepFiles)?.forEach { it.delete() }
        }.onFailure { Timber.tag("Clips").d("Could not keep a friend clip: ${it.javaClass.simpleName}") }
        file.takeIf { it.isFile && it.length() > 0 }
    }

    // ───────────────────────────── comments ─────────────────────────────

    /** the comments of a clip, oldest first; nobody muted or blocked */
    suspend fun comments(clip: FriendClip): List<ClipComment> = withContext(Dispatchers.IO) {
        val events = runCatching {
            RelayPool.query(listOf(NostrFilter(kinds = listOf(Kinds.TEXT_NOTE), tags = mapOf("#e" to listOf(clip.id)), limit = 200)), timeoutMs = 8000)
        }.getOrDefault(emptyList())
        val hidden = social.hidden.value
        val list = events.mapNotNull { ClipCodec.readComment(it, clip) }.filter { it.author !in hidden }
            .distinctBy { it.id }.sortedWith(compareBy({ it.createdAt }, { it.id }))
        runCatching { social.loadProfiles(list.map { it.author }.distinct().filter { social.cachedProfile(it) == null }.take(60)) }
        list
    }

    /** writes a comment (kind 1, NIP-10 like the wall's; sealed with the clip's key when the clip is friends-only); null when it could not go out */
    suspend fun comment(clip: FriendClip, text: String): ClipComment? = withContext(Dispatchers.IO) {
        val k = identity.keys.value ?: return@withContext null
        social.awaitReady()
        val clean = ClipCodec.cleanComment(text)
        if (clean.isEmpty() || clip.author in social.blocked.value) return@withContext null
        val event = NostrEvent.sign(k, Kinds.TEXT_NOTE, ClipCodec.commentTags(clip), ClipCodec.commentContent(clip, clean))
        if (RelayPool.publish(event) <= 0) return@withContext null
        ClipComment(event.id, k.publicKey, event.createdAt, clean)
    }

    suspend fun profile(pubkey: String): SocialUser? = social.cachedProfile(pubkey) ?: social.profile(pubkey)

    /** "Ocultar a esta persona" for a friend: muted (the same list the wall uses) */
    suspend fun mute(pubkey: String) = social.mute(pubkey, true)

    private companion object {
        const val AuthorsPerFilter = 50
        const val PerFilter = 40
        const val KeepPublic = 100
        const val KeepFiles = 12
        const val MaxBytes = 32 * 1024 * 1024
    }
}
