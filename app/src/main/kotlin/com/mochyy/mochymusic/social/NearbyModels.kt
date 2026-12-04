// NearbyModels.kt: "Cerca de ti" and the map as plain data and pure rules. A person who turned "Aparecer cerca" on publishes one
// addressable event (kind 30078, d = "dezzy-nearby") that carries a 6-character geohash zone, never the exact place. It lasts 24 hours.

package com.mochyy.mochymusic.social

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Someone who is nearby right now, as read from a valid, not expired presence event. */
@Immutable
data class NearbyPresence(
    val pubkey: String,
    /** The 6-character zone. */
    val geohash: String,
    val createdAt: Long,
    /** Seconds: when it stops counting (never later than 24 h after it was made). */
    val expiresAt: Long,
    /** What they listen to, only when they chose to share it. */
    val song: ChatSong?,
)

/** A person on the "Cerca de ti" list: the zone is already turned into an approximate distance and direction. */
@Immutable
data class NearbyPerson(
    val pubkey: String,
    val geohash: String,
    /** Whole km (see [Geohash.approxKm]); [Geohash.FAR_KM] = more than 10 km. */
    val km: Int,
    /** Degrees clockwise from north, from my zone to theirs. */
    val bearing: Double,
    val song: ChatSong?,
)

/** A song and how many different people have it on in the area. */
@Immutable
data class SongRank(val song: ChatSong, val people: Int)

/** One of the nine zones on the map (5 characters) with who is in it. */
@Immutable
data class MapZone(val cell: String, val people: Int, val top: ChatSong?, val mine: Boolean)

object NearbyCodec {
    const val KIND = 30078
    const val D_TAG = "dezzy-nearby"
    const val LIFE_SECONDS = 24 * 60 * 60L

    /** The cleared event only needs to last a moment. */
    private const val CLEARED_LIFE = 60 * 60L
    private const val SKEW = 5 * 60L
    private const val TEXT_MAX = 200
    private val videoId = Regex("^[A-Za-z0-9_-]{6,32}$")

    /** Precision of the zone people publish and the area used for "what plays here". */
    const val ZONE = 6
    const val CELL = 5
    const val AREA = 4

    /** What a reader of the zone can ask for with `#g`: the 4, 5 and 6 character prefixes. */
    fun geoTags(zone: String): List<List<String>> = listOf(AREA, CELL, ZONE).map { listOf("g", zone.take(it)) }

    fun tags(zone: String, expiresAt: Long): List<List<String>> =
        listOf(listOf("d", D_TAG)) + geoTags(zone) + listOf(listOf("t", SocialUser.APP_TAG), listOf("expiration", expiresAt.toString()))

    private fun content(song: ChatSong?): String = buildJsonObject {
        if (song != null) {
            put(
                "song",
                buildJsonObject {
                    put("id", song.videoId)
                    put("title", song.title.take(TEXT_MAX))
                    put("artist", song.artist.take(TEXT_MAX))
                },
            )
        }
    }.toString()

    /** The presence event. It lasts until [startedAt] + 24 h, so it never outlives the switch. */
    fun build(keys: NostrKeys, zone: String, song: ChatSong?, startedAt: Long, now: Long = NostrEvent.now()): NostrEvent =
        NostrEvent.sign(keys, KIND, tags(zone, startedAt + LIFE_SECONDS), content(song), now)

    /** An empty event with the same `d`: it takes the place of the presence on the relays (no zone, no song). */
    fun buildCleared(keys: NostrKeys, now: Long = NostrEvent.now()): NostrEvent =
        NostrEvent.sign(keys, KIND, listOf(listOf("d", D_TAG), listOf("expiration", (now + CLEARED_LIFE).toString())), "", now)

    /** NIP-09 request to delete the presence (addressed by `a`, so every version goes). */
    fun buildDeletion(keys: NostrKeys, now: Long = NostrEvent.now()): NostrEvent =
        NostrEvent.sign(keys, Kinds.DELETION, listOf(listOf("a", "$KIND:${keys.publicKey}:$D_TAG"), listOf("k", KIND.toString())), "", now)

    /** The query for the zones in [cells] (5 characters). */
    fun filter(cells: Collection<String>, now: Long = NostrEvent.now(), limit: Int = 500): NostrFilter = NostrFilter(
        kinds = listOf(KIND),
        tags = mapOf("#g" to cells.toList(), "#t" to listOf(SocialUser.APP_TAG), "#d" to listOf(D_TAG)),
        since = now - LIFE_SECONDS,
        limit = limit,
    )

    /** True for any event of this kind, even a cleared one: it still tells that an older presence of that person is gone. */
    fun isPresenceEvent(event: NostrEvent): Boolean = event.kind == KIND && event.tag("d") == D_TAG

    /** Reads one event; null when it is not a presence, is cleared, expired, made in the future, or has no valid zone. */
    fun parse(event: NostrEvent, now: Long = NostrEvent.now()): NearbyPresence? {
        if (!isPresenceEvent(event)) return null
        if (event.tag("t") != SocialUser.APP_TAG) return null
        if (event.createdAt > now + SKEW) return null
        val declared = event.tag("expiration")?.toLongOrNull() ?: return null
        val expiresAt = minOf(declared, event.createdAt + LIFE_SECONDS + SKEW)
        if (expiresAt <= now) return null
        val zone = event.tagValues("g").firstOrNull { it.length == ZONE && Geohash.isValid(it) } ?: return null
        val song = runCatching { songOf(NostrEvent.json.parseToJsonElement(event.content).jsonObject) }.getOrNull()
        return NearbyPresence(event.pubkey, zone, event.createdAt, expiresAt, song)
    }

    private fun songOf(o: JsonObject): ChatSong? {
        val s = o["song"] as? JsonObject ?: return null
        val id = s["id"]?.jsonPrimitive?.contentOrNull?.takeIf { videoId.matches(it) } ?: return null
        val title = s["title"]?.jsonPrimitive?.contentOrNull.orEmpty().take(TEXT_MAX)
        if (title.isBlank()) return null
        return ChatSong(
            videoId = id,
            title = title,
            artist = s["artist"]?.jsonPrimitive?.contentOrNull.orEmpty().take(TEXT_MAX),
            thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        )
    }
}

object NearbyRules {
    /**
     * Who is nearby: the newest event of each person counts (a cleared or expired one removes them), and never me,
     * nor anybody muted, blocked or reported ([hidden]).
     */
    fun visible(events: Collection<NostrEvent>, me: String?, hidden: Set<String>, now: Long): List<NearbyPresence> =
        events.filter { NearbyCodec.isPresenceEvent(it) && it.pubkey != me && it.pubkey !in hidden }
            .groupBy { it.pubkey }
            .mapNotNull { (_, list) -> NearbyCodec.parse(list.maxBy { it.createdAt }, now) }

    /** The nine zones (5 characters) "near you" looks at: mine and its neighbours. */
    fun cells(myZone: String): List<String> = Geohash.withNeighbors(myZone.take(NearbyCodec.CELL))

    /** The people in my nine zones, the closest first (then by key so the order does not jump). */
    fun people(visible: List<NearbyPresence>, myZone: String): List<NearbyPerson> {
        val inside = cells(myZone).toSet()
        return visible.filter { it.geohash.take(NearbyCodec.CELL) in inside }
            .map { NearbyPerson(it.pubkey, it.geohash, Geohash.approxKm(myZone, it.geohash), Geohash.bearing(myZone, it.geohash), it.song) }
            .sortedWith(compareBy<NearbyPerson> { it.km }.thenBy { it.pubkey })
    }

    /** What plays in my area (the 4-character zone): songs by number of different people, then by title. */
    fun topSongs(visible: List<NearbyPresence>, myZone: String, limit: Int = 20): List<SongRank> =
        visible.filter { it.geohash.take(NearbyCodec.AREA) == myZone.take(NearbyCodec.AREA) && it.song != null }
            .groupBy { it.song!!.videoId }
            .map { (_, list) -> SongRank(list.first().song!!, list.map { it.pubkey }.distinct().size) }
            .sortedWith(compareByDescending<SongRank> { it.people }.thenBy { it.song.title.lowercase() }.thenBy { it.song.videoId })
            .take(limit)

    /** The 3 x 3 zones around mine, north row first, west to east. A missing one (past a pole) is left out of its row. */
    fun grid(myZone: String): List<List<String?>> {
        val mine = myZone.take(NearbyCodec.CELL)
        return (1 downTo -1).map { dy -> (-1..1).map { dx -> Geohash.shift(mine, dy, dx) } }
    }

    /** People and the most played song in each zone of the map. */
    fun zones(visible: List<NearbyPresence>, myZone: String): List<MapZone> {
        val mine = myZone.take(NearbyCodec.CELL)
        return grid(myZone).flatten().filterNotNull().map { cell ->
            val here = visible.filter { it.geohash.take(NearbyCodec.CELL) == cell }
            val top = topSongs(here, cell.take(NearbyCodec.AREA), 1).firstOrNull()?.song
            MapZone(cell, here.map { it.pubkey }.distinct().size, top, cell == mine)
        }
    }

    /**
     * Where a person is drawn on the radar, as (x, y) with both between -0.8 and 0.8 (x to the east, y to the south, like a screen).
     * The direction is the one to their zone and the distance grows with the rounded km. Two people in the same direction
     * or in my own zone get a small, fixed shift from their key so they do not sit on top of each other.
     */
    fun radarPoint(person: NearbyPerson, myZone: String): Pair<Float, Float> {
        val seed = person.pubkey.take(4).toIntOrNull(16) ?: 0
        val angle = (if (person.geohash == myZone) (seed % 360).toDouble() else person.bearing) + ((seed / 360) % 17 - 8)
        val radius = 0.3f + 0.45f * minOf(person.km, Geohash.FAR_KM) / Geohash.FAR_KM + ((seed % 7) - 3) * 0.01f
        val rad = Math.toRadians(angle)
        return (radius * kotlin.math.sin(rad)).toFloat() to (-radius * kotlin.math.cos(rad)).toFloat()
    }
}
