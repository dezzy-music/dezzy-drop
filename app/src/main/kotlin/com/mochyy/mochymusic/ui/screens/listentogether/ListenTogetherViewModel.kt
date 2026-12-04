// ListenTogetherViewModel.kt: what the Listen together pages read and do; the connection itself lives in ListenTogetherClient

package com.mochyy.mochymusic.ui.screens.listentogether

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ListenTogetherUsernameKey
import com.mochyy.mochymusic.listentogether.ChatMessagePayload
import com.mochyy.mochymusic.listentogether.ConnectionState
import com.mochyy.mochymusic.listentogether.ListenTogetherClient
import com.mochyy.mochymusic.listentogether.ListenTogetherEvent
import com.mochyy.mochymusic.listentogether.ListenTogetherServers
import com.mochyy.mochymusic.listentogether.RoomNotice
import com.mochyy.mochymusic.listentogether.RoomRole
import com.mochyy.mochymusic.listentogether.RoomSettings
import com.mochyy.mochymusic.listentogether.RoomState
import com.mochyy.mochymusic.listentogether.SuggestionReceivedPayload
import com.mochyy.mochymusic.listentogether.TrackInfo
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** one line of the server's public room list (the only fields the entry page shows) */
data class PublicRoom(
    val code: String,
    val hostName: String,
    val listeners: Int,
    val title: String,
    val artist: String,
    val cover: String?,
)

sealed interface PublicRooms {
    data object Loading : PublicRooms
    data class Ready(val rooms: List<PublicRoom>) : PublicRooms
}

@Serializable
private data class PublicRoomDto(
    val hostName: String = "",
    val code: String = "",
    val participantCount: Int = 0,
    val currentTrackTitle: String? = null,
    val currentTrackArtist: String? = null,
    val currentTrackThumbnail: String? = null,
)

@Serializable
private data class PublicRoomsDto(val rooms: List<PublicRoomDto> = emptyList())

/** what a create-room screen asks for, kept until the server confirms the room */
private data class PendingRoomSettings(val isPublic: Boolean, val canControl: Boolean, val canAdd: Boolean)

@HiltViewModel
class ListenTogetherViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val client: ListenTogetherClient,
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = client.connectionState
    val roomState: StateFlow<RoomState?> = client.roomState
    val role: StateFlow<RoomRole> = client.role
    val userId: StateFlow<String?> = client.userId
    val bufferingUsers: StateFlow<List<String>> = client.bufferingUsers
    val pendingSuggestions: StateFlow<List<SuggestionReceivedPayload>> = client.pendingSuggestions
    val messages: StateFlow<List<ChatMessagePayload>> = client.messages
    val typingUsers: StateFlow<Set<String>> = client.typingUsers

    private val _publicRooms = MutableStateFlow<PublicRooms>(PublicRooms.Loading)
    val publicRooms: StateFlow<PublicRooms> = _publicRooms.asStateFlow()

    /** true when the server did not answer or said 503: the entry page shows the sleeping character */
    private val _asleep = MutableStateFlow(false)
    val asleep: StateFlow<Boolean> = _asleep.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** joins and leaves for the chat; they live in the client so they are not lost while the chat is closed */
    val notices: StateFlow<List<RoomNotice>> = client.notices

    private var pendingSettings: PendingRoomSettings? = null

    private val http by lazy {
        OkHttpClient.Builder()
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }
    private val json = Json { ignoreUnknownKeys = true }

    init {
        viewModelScope.launch {
            client.events.collect { event ->
                when (event) {
                    is ListenTogetherEvent.RoomCreated -> {
                        // the room is born with the server's defaults; the host's choices go in right after
                        pendingSettings?.let {
                            client.updateSettings(
                                RoomSettings(
                                    allowGuestsToControlPlayback = it.canControl,
                                    allowGuestsToAddTracks = it.canAdd,
                                    isPublic = it.isPublic,
                                    theme = "MIXED",
                                ),
                            )
                        }
                        pendingSettings = null
                        _busy.value = false
                    }
                    is ListenTogetherEvent.JoinApproved, is ListenTogetherEvent.Reconnected -> _busy.value = false
                    is ListenTogetherEvent.Connected -> _asleep.value = false
                    is ListenTogetherEvent.JoinRejected, is ListenTogetherEvent.ServerError -> {
                        _busy.value = false
                        _error.value = context.getString(R.string.lt_join_failed)
                    }
                    is ListenTogetherEvent.ConnectionError -> {
                        _busy.value = false
                        if (!client.isInRoom) _asleep.value = true
                    }
                    else -> Unit
                }
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    /** the name used in rooms; saved so the next room remembers it */
    suspend fun savedName(): String =
        context.dataStore.data.first()[ListenTogetherUsernameKey]?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.lt_default_name)

    fun joinRoom(code: String) {
        if (_busy.value) return
        _error.value = null
        _busy.value = true
        viewModelScope.launch {
            val name = savedName()
            client.joinRoom(code.trim().uppercase(), name)
        }
    }

    fun createRoom(name: String, isPublic: Boolean, canControl: Boolean, canAdd: Boolean) {
        if (_busy.value) return
        _error.value = null
        _busy.value = true
        val clean = name.trim().take(24).ifBlank { context.getString(R.string.lt_default_name) }
        pendingSettings = PendingRoomSettings(isPublic, canControl, canAdd)
        viewModelScope.launch {
            context.dataStore.edit { it[ListenTogetherUsernameKey] = clean }
            client.createRoom(clean, isPublic)
        }
    }

    fun leaveRoom() = client.leaveRoom()

    fun approveSuggestion(id: String) = client.approveSuggestion(id)

    fun rejectSuggestion(id: String) = client.rejectSuggestion(id)

    fun sendChat(text: String, replyTo: ChatMessagePayload? = null, type: String = "text") {
        client.sendChat(
            message = text,
            replyToId = replyTo?.messageId,
            replyToText = replyTo?.let { chatPreview(it) },
            type = type,
        )
    }

    fun sendTyping(typing: Boolean) = client.sendTyping(typing)

    fun shareSong(meta: MediaMetadata) = client.sendChat(songMessageJson(meta.toTrackInfo()))

    /** a guest asks the host for a song; the client already shows the "sent" toast */
    fun suggest(track: TrackInfo) = client.suggestTrack(track)

    /** Asks the public list once; the entry page calls this every 10 s while it is on screen. */
    suspend fun refreshPublicRooms() {
        val url = publicRoomsUrl()
        val result = withContext(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    json.decodeFromString<PublicRoomsDto>(response.body?.string().orEmpty())
                }
            } catch (e: Exception) {
                null
            }
        }
        if (result == null) {
            _asleep.value = true
        } else {
            _asleep.value = false
            _publicRooms.value = PublicRooms.Ready(
                result.rooms.filter { it.code.isNotBlank() }.map {
                    PublicRoom(
                        code = it.code,
                        hostName = it.hostName,
                        listeners = it.participantCount,
                        title = it.currentTrackTitle.orEmpty(),
                        artist = it.currentTrackArtist.orEmpty(),
                        cover = it.currentTrackThumbnail?.takeIf { url -> url.isNotBlank() },
                    )
                },
            )
        }
    }

    /** "Retry" on the sleeping page: back to loading until the next answer */
    suspend fun retry() {
        _publicRooms.value = PublicRooms.Loading
        refreshPublicRooms()
    }

    /** wss://host/ws -> https://host/api/v1/public-rooms, from the same server the room connection uses */
    private fun publicRoomsUrl(): String {
        val base = ListenTogetherServers.defaultServerUrl
            .replaceFirst("wss://", "https://")
            .replaceFirst("ws://", "http://")
            .removeSuffix("/ws")
        return "$base/api/v1/public-rooms"
    }
}
