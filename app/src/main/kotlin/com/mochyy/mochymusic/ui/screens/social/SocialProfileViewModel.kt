// SocialProfileViewModel.kt: one view model for my profile (social/me) and anyone else's (social/user/{pubkey})

package com.mochyy.mochymusic.ui.screens.social

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.p2p.crypto.isHex64
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.FollowState
import com.mochyy.mochymusic.social.ListeningStatus
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialIdentity
import com.mochyy.mochymusic.social.SocialPost
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SocialProfileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SocialRepository,
    private val identity: SocialIdentity,
    private val feed: SocialFeed,
) : ViewModel() {

    /** The key in the route, or null on my own profile. */
    private val argKey: String? = savedStateHandle.get<String>("pubkey")?.lowercase()

    val isMe: Boolean = argKey == null
    val valid: Boolean = argKey == null || argKey.isHex64()

    private fun <T> kotlinx.coroutines.flow.Flow<T>.keep(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val pubkey: StateFlow<String?> = if (argKey != null) MutableStateFlow(argKey) else repository.me

    val user: StateFlow<SocialUser?> =
        (if (argKey != null) repository.observeProfile(argKey) else repository.myProfile).keep(null)

    val followState: StateFlow<FollowState> =
        (if (argKey != null) repository.observeFollowState(argKey) else flowOf(FollowState.NONE)).keep(FollowState.NONE)

    /** This person asked to add me and I have not answered. */
    val theyRequested: StateFlow<Boolean> =
        (if (argKey != null) repository.observeIncoming(argKey) else flowOf(false)).keep(false)

    val isBlocked: StateFlow<Boolean> = repository.blocked.map { argKey != null && argKey in it }.keep(false)

    val isMuted: StateFlow<Boolean> = repository.muted.map { argKey != null && argKey in it }.keep(false)

    val friendCount: StateFlow<Int> = repository.friends.map { it.size }.keep(0)

    val offline: StateFlow<Boolean> = repository.offline

    val posts: StateFlow<List<SocialPost>> =
        if (argKey != null && argKey.isHex64()) feed.postsByAuthor(argKey).keep(emptyList())
        else MutableStateFlow(emptyList())

    val listeningStatus: StateFlow<ListeningStatus?> =
        if (argKey != null) feed.statuses.map { it[argKey] }.keep(null)
        else MutableStateFlow(null)

    private val _followersCount = MutableStateFlow<Int?>(null)
    val followersCount: StateFlow<Int?> = _followersCount.asStateFlow()

    private val _followingCount = MutableStateFlow<Int?>(null)
    val followingCount: StateFlow<Int?> = _followingCount.asStateFlow()

    fun refreshOther() {
        val key = argKey ?: return
        if (!key.isHex64()) return
        viewModelScope.launch {
            runCatching { feed.refreshAuthor(key) }
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val contacts = RelayPool.query(
                    listOf(NostrFilter(authors = listOf(key), kinds = listOf(Kinds.CONTACTS), limit = 1)),
                    timeoutMs = 5000,
                ).maxByOrNull { it.createdAt }
                if (contacts != null) {
                    _followingCount.value = contacts.tags.count { it.firstOrNull() == "p" }
                }
                val followers = RelayPool.query(
                    listOf(NostrFilter(kinds = listOf(Kinds.CONTACTS), tags = mapOf("#p" to listOf(key)), limit = 501)),
                    timeoutMs = 6000,
                )
                _followersCount.value = followers.map { it.pubkey }.distinct().size
            }
        }
    }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _notice = MutableStateFlow<Int?>(null)

    /** A short message about the last action (string resource), or null. */
    val notice: StateFlow<Int?> = _notice.asStateFlow()

    init {
        if (valid) {
            repository.start()
            if (argKey != null) viewModelScope.launch { repository.profile(argKey) }
        }
    }

    fun isBackedUp(): Boolean = identity.isBackedUp()

    private fun run(block: suspend () -> ActionResult) {
        if (_busy.value) return
        _busy.value = true
        _notice.value = null
        viewModelScope.launch {
            val result = runCatching { block() }.getOrDefault(ActionResult.REJECTED)
            _notice.value = noticeFor(result)
            _busy.value = false
        }
    }

    @StringRes
    private fun noticeFor(result: ActionResult): Int? = when (result) {
        ActionResult.OK -> null
        ActionResult.OFFLINE -> R.string.social_saved_offline
        ActionResult.REJECTED -> R.string.social_failed
    }

    fun add() = argKey?.let { key -> run { repository.add(key) } }
    fun cancelRequest() = argKey?.let { key -> run { repository.cancel(key) } }
    fun approve() = argKey?.let { key -> run { repository.approve(key) } }
    fun removeFriend() = argKey?.let { key -> run { repository.removeFriend(key) } }
    fun mute(on: Boolean) = argKey?.let { key -> run { repository.mute(key, on) } }
    fun block() = argKey?.let { key -> run { repository.block(key) } }
    fun unblock() = argKey?.let { key -> run { repository.unblock(key) } }

    fun reject() {
        val key = argKey ?: return
        viewModelScope.launch { repository.reject(key) }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.signOut()
            onDone()
        }
    }
}
