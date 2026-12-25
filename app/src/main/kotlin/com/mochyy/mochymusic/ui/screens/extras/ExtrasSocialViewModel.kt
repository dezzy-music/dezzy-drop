// ExtrasSocialViewModel.kt: friends, the capsules and dedications found in chats, and sending. It only uses the existing
// social pieces (SocialRepository: friends, NIP-17 encrypted chat, encrypted upload); nothing is encrypted by its own code.

package com.mochyy.mochymusic.ui.screens.extras

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.extras.capsula.ExtraPayload
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.ExtraLink
import com.mochyy.mochymusic.social.SocialRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class InboxItem(val peer: String, val messageId: String, val createdAt: Long, val link: ExtraLink)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExtrasSocialViewModel @Inject constructor(
    private val repository: SocialRepository,
) : ViewModel() {
    val me: StateFlow<String?> = repository.me
    val friends: StateFlow<List<String>> = repository.friends

    /** Capsules and dedications friends sent me, newest first. */
    val inbox: StateFlow<List<InboxItem>> = repository.friends.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyList())
        else combine(list.map { peer -> repository.observeChat(peer) }) { threads ->
            threads.flatMapIndexed { i, messages ->
                messages.filter { !it.fromMe }.mapNotNull { m -> ExtraLink.find(m.text)?.let { InboxItem(list[i], m.id, m.createdAt, it) } }
            }.sortedByDescending { it.createdAt }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch { repository.loadProfiles(repository.friends.value) }
    }

    fun nameOf(pubkey: String): String =
        repository.cachedProfile(pubkey)?.let { it.name.ifBlank { it.username } }?.ifBlank { null } ?: (pubkey.take(8) + "...")

    suspend fun send(peer: String, label: String, kind: String, openAt: Long, payload: ExtraPayload): ActionResult =
        repository.sendSealedExtra(peer, label, kind, openAt, payload.toBytes())

    suspend fun open(link: ExtraLink): ExtraPayload? = repository.openSealedExtra(link)?.let { ExtraPayload.parse(it) }
}
