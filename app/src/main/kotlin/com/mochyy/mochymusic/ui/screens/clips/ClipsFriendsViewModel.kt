// ClipsFriendsViewModel.kt: the "Amigos" tab: the clips of the people I follow, from Nostr, plus the friends-only ones.

package com.mochyy.mochymusic.ui.screens.clips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.clips.ClipsFriendsRepository
import com.mochyy.mochymusic.clips.FriendClip
import com.mochyy.mochymusic.social.SocialUser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class ClipsFriendsViewModel @Inject constructor(private val repository: ClipsFriendsRepository) : ViewModel() {
    val clips: StateFlow<List<FriendClip>> = repository.clips
    val refreshing: StateFlow<Boolean> = repository.refreshing
    val me: StateFlow<String?> = repository.me
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    suspend fun localFile(clip: FriendClip): File? = repository.localFile(clip)

    /** "Ocultar a esta persona": muted with the same list the wall uses, so it also hides them there */
    fun hide(clip: FriendClip) {
        viewModelScope.launch { repository.mute(clip.author) }
    }
}
