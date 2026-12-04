// SocialNetworkViewModel.kt: friends, search, requests, blocked lists, privacy and post deletion for the part 2 screens

package com.mochyy.mochymusic.ui.screens.social

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.FollowState
import com.mochyy.mochymusic.social.PrivacySettings
import com.mochyy.mochymusic.social.SocialIdentity
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialRequest
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.social.ReportReason
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SocialNetworkViewModel @Inject constructor(
    private val repository: SocialRepository,
    private val identity: SocialIdentity,
) : ViewModel() {

    private fun <T> Flow<T>.keep(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val me: StateFlow<String?> = repository.me
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val friends: StateFlow<List<String>> = repository.friends
    val following: StateFlow<Set<String>> = repository.following
    val incoming: StateFlow<List<SocialRequest>> = repository.incomingRequests
    val outgoing: StateFlow<List<SocialRequest>> = repository.outgoingRequests
    val blocked: StateFlow<Set<String>> = repository.blocked
    val muted: StateFlow<Set<String>> = repository.muted
    val privacy: StateFlow<PrivacySettings> = repository.privacy
    val offline: StateFlow<Boolean> = repository.offline
    val unreadChats: StateFlow<Int> = repository.unreadChats

    /** What is typed in the search box, and what it found (null = nothing searched yet). */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _results = MutableStateFlow<List<SocialUser>?>(null)
    val results: StateFlow<List<SocialUser>?> = _results.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()
    private var searchJob: Job? = null

    private val _busy = MutableStateFlow(setOf<String>())

    /** The people an action is running for, so their buttons wait. */
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice.asStateFlow()

    init {
        repository.start()
        // every person a list shows needs a profile (name and photo): ask for the missing ones whenever a list changes
        viewModelScope.launch {
            combine(friends, incoming, outgoing, blocked, muted) { f, i, o, b, m ->
                (f + i.map { it.pubkey } + o.map { it.pubkey } + b + m).toSet()
            }.collectLatest { keys -> runCatching { repository.loadProfiles(keys) } }
        }
    }

    fun followState(pubkey: String): FollowState = repository.followState(pubkey)

    fun isBackedUp(): Boolean = identity.isBackedUp()

    fun search(text: String) {
        _query.value = text
        searchJob?.cancel()
        if (text.isBlank()) {
            _results.value = null
            _searching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(400)
            _searching.value = true
            _results.value = runCatching { repository.searchUsers(text) }.getOrDefault(emptyList())
            _searching.value = false
        }
    }

    @StringRes
    private fun noticeFor(result: ActionResult): Int? = when (result) {
        ActionResult.OK -> null
        ActionResult.OFFLINE -> R.string.social_saved_offline
        ActionResult.REJECTED -> R.string.social_failed
    }

    private fun run(pubkey: String, block: suspend () -> ActionResult) {
        if (pubkey in _busy.value) return
        _busy.value = _busy.value + pubkey
        _notice.value = null
        viewModelScope.launch {
            val result = runCatching { block() }.getOrDefault(ActionResult.REJECTED)
            _notice.value = noticeFor(result)
            _busy.value = _busy.value - pubkey
        }
    }

    fun add(pubkey: String) = run(pubkey) { repository.add(pubkey) }
    fun approve(pubkey: String) = run(pubkey) { repository.approve(pubkey) }
    fun cancel(pubkey: String) = run(pubkey) { repository.cancel(pubkey) }
    fun unblock(pubkey: String) = run(pubkey) { repository.unblock(pubkey) }
    fun unmute(pubkey: String) = run(pubkey) { repository.mute(pubkey, false) }

    fun reject(pubkey: String) {
        viewModelScope.launch { repository.reject(pubkey) }
    }

    fun setPrivacy(edit: (PrivacySettings) -> PrivacySettings) = run("privacy") { repository.setPrivacy(edit = edit) }

    // ───────────── delete my posts ─────────────

    private val _postIds = MutableStateFlow<List<String>?>(null)

    /** The posts about to be deleted (null = the question is not open). */
    val postIds: StateFlow<List<String>?> = _postIds.asStateFlow()
    private val _counting = MutableStateFlow(false)
    val counting: StateFlow<Boolean> = _counting.asStateFlow()

    val serverCount: Int = RelayPool.DEFAULT_RELAYS.size

    fun askDeletePosts() {
        if (_counting.value) return
        _counting.value = true
        viewModelScope.launch {
            _postIds.value = runCatching { repository.myPostIds() }.getOrDefault(emptyList())
            _counting.value = false
        }
    }

    fun closeDeletePosts() {
        _postIds.value = null
    }

    fun deletePosts() {
        val ids = _postIds.value.orEmpty()
        _postIds.value = null
        if (ids.isNotEmpty()) run("posts") { repository.deletePosts(ids) }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.signOut()
            onDone()
        }
    }

    suspend fun sendReport(pubkey: String, reason: ReportReason, note: String): ActionResult =
        runCatching { repository.report(pubkey, reason, null, note) }.getOrDefault(ActionResult.REJECTED)

    suspend fun profile(pubkey: String): SocialUser? = repository.cachedProfile(pubkey) ?: runCatching { repository.profile(pubkey) }.getOrNull()
}
