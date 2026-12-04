// Listen Together wire format, checked against listen-together/src/protocol/messages.rs
package com.mochyy.mochymusic.listentogether

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class MessageCodecTest {
    private val codec = MessageCodec(MessageFormat.PROTOBUF, false)

    private val track = TrackInfo(
        id = "abc123",
        title = "Song",
        artist = "Artist",
        album = "Album",
        duration = 215_000L,
        thumbnail = "https://example.com/t.jpg",
    )

    private fun envelope(type: String, payload: ByteArray) =
        ProtoBuf.encodeToByteArray(Message.serializer(), Message(type = type, payload = payload))

    @Test
    fun playbackActionWithTrackInfoRoundTrips() {
        val action = PlaybackActionPayload(
            action = PlaybackActions.CHANGE_TRACK,
            trackId = track.id,
            position = 0L,
            trackInfo = track,
            seqNbr = 7L,
            playAt = 1_700_000_000_350L,
            repeatMode = 2,
            shuffleEnabled = true,
        )
        val (type, payload) = codec.decode(codec.encode(MessageTypes.PLAYBACK_ACTION, action))
        assertEquals(MessageTypes.PLAYBACK_ACTION, type)
        // the server sends the same payload back under sync_playback
        val back = codec.decodePayload(MessageTypes.SYNC_PLAYBACK, payload, MessageFormat.PROTOBUF)
        assertEquals(action, back)
    }

    @Test
    fun roomStateInsideJoinApprovedRoundTrips() {
        val state = RoomState(
            roomCode = "ABC123",
            hostId = "usr_1",
            users = listOf(UserInfo("usr_1", "Host", isHost = true), UserInfo("usr_2", "Guest")),
            currentTrack = track,
            isPlaying = true,
            position = 42_000L,
            lastUpdate = 1_700_000_000_000L,
            volume = 0.5f,
            queue = listOf(track.copy(id = "next")),
            seqNbr = 9L,
            settings = RoomSettings(allowGuestsToControlPlayback = true, theme = "MIXED"),
            repeatMode = 1,
            shuffleEnabled = true,
        )
        val joined = JoinApprovedPayload("ABC123", "usr_2", "token", state)
        val bytes = envelope(MessageTypes.JOIN_APPROVED, ProtoBuf.encodeToByteArray(joined))
        val (type, payload) = codec.decode(bytes)
        assertEquals(MessageTypes.JOIN_APPROVED, type)
        assertEquals(joined, codec.decodePayload(type, payload, MessageFormat.PROTOBUF))
    }

    @Test
    fun reconnectedUsesServerTags() {
        // server: is_host = tag 3 (varint), state = tag 4
        val bytes = ProtoBuf.encodeToByteArray(ReconnectedPayload(roomCode = "R", userId = "U", isHost = true, state = RoomState(roomCode = "R")))
        val tag3 = byteArrayOf(0x18, 0x01)
        assertTrue(bytes.toList().windowed(2).any { it == tag3.toList() })
        assertEquals(true, ProtoBuf.decodeFromByteArray<ReconnectedPayload>(bytes).isHost)
    }

    @Test
    fun chatIsAPlainChatMessagePayload() {
        val chat = ChatMessagePayload(message = "hola", messageId = "m1", replyToId = "m0", replyToText = "antes", type = "text")
        val (type, payload) = codec.decode(codec.encode(MessageTypes.CHAT, chat))
        assertEquals(MessageTypes.CHAT, type)
        // no ErrorPayload envelope: the bytes are the ChatMessagePayload itself (message = tag 3)
        assertEquals(chat, ProtoBuf.decodeFromByteArray<ChatMessagePayload>(payload))
        assertEquals(chat, codec.decodePayload(MessageTypes.CHAT, payload, MessageFormat.PROTOBUF))
    }
}
