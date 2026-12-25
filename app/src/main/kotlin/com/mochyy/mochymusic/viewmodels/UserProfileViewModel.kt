// what the profile page shows, listening totals, what you've been playing, your playlists and the artists you play most, all of it comes from the local library and play history

package com.mochyy.mochymusic.viewmodels

import com.mochyy.mochymusic.social.SocialFeatures

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.social.PrivacySettings
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialPost
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.recap.toStoredMillis
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

/** One "Total listens" card: how many different songs, and for how long, over [label]'s span. */
@Immutable
data class ListenTotal(val label: String, val songs: Int, val playTimeMs: Long) {
    companion object {
        /** Shown until the first count arrives, so the numbers roll up from zero instead of popping in. */
        val Placeholder: List<ListenTotal> get() = listOf(ListenTotal(appText(R.string.txt_all_time), 0, 0L), ListenTotal(appText(R.string.txt_this_month), 0, 0L), ListenTotal(appText(R.string.txt_this_week), 0, 0L))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UserProfileViewModel @Inject constructor(
    private val database: MusicDatabase,
    private val socialRepository: SocialRepository,
    private val socialFeed: SocialFeed,
) : ViewModel() {

    val socialPubkey: StateFlow<String?> = socialRepository.me
    val socialProfile: StateFlow<SocialUser?> = socialRepository.myProfile
    val socialFollowersCount: StateFlow<Int> = socialRepository.followers
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val socialFollowingCount: StateFlow<Int> = socialRepository.following
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val unreadChats: StateFlow<Int> = socialRepository.unreadChats
    val privacy: StateFlow<PrivacySettings> = socialRepository.privacy
    val myPosts: StateFlow<List<SocialPost>> = socialRepository.me
        .flatMapLatest { pubkey ->
            if (!SocialFeatures.Enabled || pubkey == null) flowOf(emptyList()) else socialFeed.postsByAuthor(pubkey)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refreshSocialProfile() {
        val pubkey = socialRepository.me.value ?: return
        viewModelScope.launch {
            if (SocialFeatures.Enabled) runCatching { socialFeed.refreshAuthor(pubkey) }
            runCatching { socialRepository.refresh() }
        }
    }

    suspend fun saveSocialProfile(
        name: String,
        newAvatar: android.net.Uri?,
        newCover: android.net.Uri?,
        newCoverIsVideo: Boolean,
        isPrivate: Boolean,
        onCoverStage: ((com.mochyy.mochymusic.social.SocialRepository.CoverStage) -> Unit)? = null,
    ): Int? = socialRepository.saveEditedProfile(
        name = name,
        username = null,
        about = null,
        newAvatar = newAvatar,
        newCover = newCover,
        newCoverIsVideo = newCoverIsVideo,
        privacyUpdate = { if (SocialFeatures.Enabled) it.copy(isPrivate = isPrivate) else it },
        onCoverStage = onCoverStage,
    )

    fun signOutSocial() {
        viewModelScope.launch {
            socialRepository.signOut()
        }
    }

    val recentSongs: StateFlow<List<Song>?> = database.recentlyPlayedSongs(limit = 20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Bookmarked playlists, the most recently changed first. */
    val playlists: StateFlow<List<Playlist>?> = database.playlistsByUpdatedDateAsc()
        .map { it.asReversed() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val likedCount: StateFlow<Int> = database.likedSongsCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val topArtists: StateFlow<List<Artist>?> = database.mostPlayedArtists(fromTimeStamp = 0L, limit = 12)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // the total play time changes with every logged play, which is exactly when these go stale
    val listens: StateFlow<List<ListenTotal>?> = database.totalListeningTimeMs()
        .distinctUntilChanged()
        .mapLatest { countListens() }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // keeps every list above loaded for as long as the caller stays collecting so the profile page has them the moment it opens instead of filling in while it animates
    suspend fun keepWarm() {
        merge(recentSongs, playlists, likedCount, topArtists, listens).collect { }
    }

    private suspend fun countListens(): List<ListenTotal> {
        val today = LocalDate.now()
        val monthStart = today.withDayOfMonth(1).toStoredMillis()
        val weekStart = today.with(DayOfWeek.MONDAY).toStoredMillis()
        // one read of the whole history; the month and the week are slices of it
        val events = database.recapEvents(0L, today.plusDays(1).toStoredMillis())

        fun total(label: String, from: Long): ListenTotal {
            val songs = HashSet<String>()
            var ms = 0L
            for (e in events) {
                if (e.timestamp < from) continue
                songs += e.songId
                ms += e.playTime.coerceAtLeast(0L)
            }
            return ListenTotal(label, songs.size, ms)
        }

        return listOf(total(appText(R.string.txt_all_time), 0L), total(appText(R.string.txt_this_month), monthStart), total(appText(R.string.txt_this_week), weekStart))
    }
}
