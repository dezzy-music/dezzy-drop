// NearbyTest.kt: geohash (known vectors, neighbours, edges, distance), the "Aparecer cerca" event (kind 30078), blocked people and the map ranking

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class NearbyTest {
    private val alice = NostrKeys.generate()
    private val bob = NostrKeys.generate()
    private val carol = NostrKeys.generate()
    private val me = NostrKeys.generate()
    private val now = 1_800_000_000L
    private val here = Geohash.encode(0.001, 0.001, 6)
    private val song = ChatSong("dQw4w9WgXcQ", "Luz de neon", "Valeria Sol")
    private val other = ChatSong("9bZkp7q19f0", "Marea alta", "Los Faros")

    private fun presence(keys: NostrKeys, zone: String, song: ChatSong?, at: Long = now - 100, startedAt: Long = at) =
        NearbyCodec.build(keys, zone, song, startedAt, at)

    private fun angleGap(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)

    // ───────────── geohash ─────────────

    @Test
    fun encode_matches_known_vectors() {
        assertEquals("u4pruydqqvj", Geohash.encode(57.64911, 10.40744, 11))
        assertEquals("u4pruy", Geohash.encode(57.64911, 10.40744, 6))
        assertEquals("ezs42", Geohash.encode(42.6, -5.6, 5))
        assertEquals("s00000", Geohash.encode(0.0, 0.0, 6))
    }

    @Test
    fun center_is_inside_the_zone_and_round_trips() {
        val c = Geohash.center("ezs42")!!
        assertEquals(42.605, c.lat, 0.03)
        assertEquals(-5.603, c.lon, 0.03)
        assertEquals("ezs42", Geohash.encode(c.lat, c.lon, 5))
        assertNull(Geohash.center("not a hash"))
        assertNull(Geohash.center("ezsa2")) // 'a' is not in the alphabet
        assertFalse(Geohash.isValid(""))
    }

    @Test
    fun has_eight_distinct_neighbours_at_the_right_distance() {
        val zone = "ezs42"
        val around = Geohash.neighbors(zone)
        assertEquals(8, around.size)
        assertEquals(8, around.toSet().size)
        assertFalse(zone in around)
        around.forEach { n ->
            assertEquals(5, n.length)
            val km = Geohash.distanceKm(zone, n)!!
            assertTrue("km $km", km in 3.0..7.0)
            assertTrue(zone in Geohash.neighbors(n)) // being a neighbour goes both ways
        }
        assertEquals(9, Geohash.withNeighbors(zone).size)
    }

    @Test
    fun neighbours_wrap_around_the_date_line() {
        val west = Geohash.encode(0.0, 179.99, 5)
        val east = Geohash.encode(0.0, -179.99, 5)
        assertTrue(east in Geohash.neighbors(west))
        assertTrue(west in Geohash.neighbors(east))
    }

    @Test
    fun poles_have_fewer_neighbours() {
        assertEquals(5, Geohash.neighbors(Geohash.encode(89.99, 10.0, 5)).size)
        assertEquals(5, Geohash.neighbors(Geohash.encode(-89.99, 10.0, 5)).size)
        assertNull(Geohash.shift(Geohash.encode(89.99, 10.0, 5), 1, 0))
        assertTrue(Geohash.neighbors("???").isEmpty())
    }

    @Test
    fun distance_is_rounded_and_far_is_capped() {
        assertEquals(1, Geohash.approxKm(here, here)) // the same zone is "1 km", never 0
        assertEquals(1, Geohash.approxKm(here, Geohash.shift(here, 0, 1)!!))
        assertEquals(2, Geohash.approxKm(here, Geohash.shift(here, 0, 2)!!))
        assertEquals(4, Geohash.approxKm(here, Geohash.shift(here, 0, 3)!!))
        assertEquals(10, Geohash.approxKm(here, Geohash.shift(here, 0, 8)!!))
        assertEquals(Geohash.FAR_KM, Geohash.approxKm(here, Geohash.shift(here, 0, 9)!!))
        assertEquals(Geohash.FAR_KM, Geohash.approxKm(here, "u4pruy"))
        assertEquals(Geohash.FAR_KM, Geohash.approxKm(here, "nope!"))
    }

    @Test
    fun bearing_points_the_right_way() {
        assertEquals(0.0, angleGap(Geohash.bearing(here, Geohash.shift(here, 3, 0)!!), 0.0), 1.0)
        assertEquals(0.0, angleGap(Geohash.bearing(here, Geohash.shift(here, 0, 3)!!), 90.0), 1.0)
        assertEquals(0.0, angleGap(Geohash.bearing(here, Geohash.shift(here, -3, 0)!!), 180.0), 1.0)
        assertEquals(0.0, angleGap(Geohash.bearing(here, Geohash.shift(here, 0, -3)!!), 270.0), 1.0)
        assertEquals(0.0, Geohash.bearing(here, here), 0.0)
    }

    @Test
    fun places_outside_the_earth_are_refused() {
        assertTrue(Geohash.isPlace(10.0, 20.0))
        assertFalse(Geohash.isPlace(91.0, 0.0))
        assertFalse(Geohash.isPlace(0.0, 181.0))
        assertFalse(Geohash.isPlace(Double.NaN, 0.0))
    }

    // ───────────── the event ─────────────

    @Test
    fun presence_has_the_agreed_shape() {
        val event = presence(alice, "u4pruy", song)
        assertEquals(30078, event.kind)
        assertEquals("dezzy-nearby", event.tag("d"))
        assertEquals(listOf("u4pr", "u4pru", "u4pruy"), event.tagValues("g"))
        assertEquals("dezzy", event.tag("t"))
        assertEquals((now - 100 + 24 * 60 * 60).toString(), event.tag("expiration"))
        assertTrue(event.verify())
        // nothing finer than the zone: no other place data in the event
        assertFalse(event.content.contains("lat"))
        assertFalse(event.tags.any { it.getOrNull(0) == "location" })
    }

    @Test
    fun presence_round_trip_with_and_without_song() {
        val read = NearbyCodec.parse(presence(alice, "u4pruy", song), now)!!
        assertEquals(alice.publicKey, read.pubkey)
        assertEquals("u4pruy", read.geohash)
        assertEquals(song.videoId, read.song?.videoId)
        assertEquals("Luz de neon", read.song?.title)
        assertEquals(now - 100 + 24 * 60 * 60, read.expiresAt)
        assertNull(NearbyCodec.parse(presence(alice, "u4pruy", null), now)!!.song)
    }

    @Test
    fun expired_cleared_and_odd_events_are_ignored() {
        // 25 hours old: past its 24
        val old = presence(alice, "u4pruy", song, at = now - 25 * 3600)
        assertNull(NearbyCodec.parse(old, now))
        // the empty event that replaces a presence
        val cleared = NearbyCodec.buildCleared(alice, now - 10)
        assertNull(NearbyCodec.parse(cleared, now))
        assertTrue(NearbyCodec.isPresenceEvent(cleared))
        // another kind, another d, no dezzy tag, made in the future
        assertNull(NearbyCodec.parse(NostrEvent.sign(alice, Kinds.TEXT_NOTE, NearbyCodec.tags("u4pruy", now + 3600), "{}", now - 5), now))
        val otherD = NearbyCodec.tags("u4pruy", now + 3600).map { if (it[0] == "d") listOf("d", "something") else it }
        assertNull(NearbyCodec.parse(NostrEvent.sign(alice, NearbyCodec.KIND, otherD, "{}", now - 5), now))
        val noT = NearbyCodec.tags("u4pruy", now + 3600).filter { it[0] != "t" }
        assertNull(NearbyCodec.parse(NostrEvent.sign(alice, NearbyCodec.KIND, noT, "{}", now - 5), now))
        assertNull(NearbyCodec.parse(NostrEvent.sign(alice, NearbyCodec.KIND, NearbyCodec.tags("u4pruy", now + 3600), "{}", now + 3600), now))
        // a zone that is not 6 characters, or not a geohash
        assertNull(NearbyCodec.parse(NostrEvent.sign(alice, NearbyCodec.KIND, listOf(listOf("d", "dezzy-nearby"), listOf("g", "u4pru"), listOf("t", "dezzy"), listOf("expiration", (now + 3600).toString())), "{}", now - 5), now))
        assertNull(NearbyCodec.parse(NostrEvent.sign(alice, NearbyCodec.KIND, NearbyCodec.tags("u4pru!", now + 3600), "{}", now - 5), now))
    }

    @Test
    fun an_expiration_far_in_the_future_is_cut_to_24_hours() {
        val greedy = NostrEvent.sign(alice, NearbyCodec.KIND, NearbyCodec.tags("u4pruy", now + 365 * 24 * 3600L), "{}", now - 100)
        val read = NearbyCodec.parse(greedy, now)!!
        assertTrue(read.expiresAt <= now - 100 + 24 * 3600 + 5 * 60)
    }

    @Test
    fun song_data_is_checked() {
        val bad = NostrEvent.sign(alice, NearbyCodec.KIND, NearbyCodec.tags("u4pruy", now + 3600), """{"song":{"id":"../x","title":"A"}}""", now - 5)
        val read = NearbyCodec.parse(bad, now)!!
        assertNull(read.song)
        val broken = NostrEvent.sign(alice, NearbyCodec.KIND, NearbyCodec.tags("u4pruy", now + 3600), "not json", now - 5)
        assertNotNull(NearbyCodec.parse(broken, now))
        assertNull(NearbyCodec.parse(broken, now)!!.song)
    }

    @Test
    fun turning_off_makes_a_deletion_and_an_empty_event() {
        val deletion = NearbyCodec.buildDeletion(alice, now)
        assertEquals(Kinds.DELETION, deletion.kind)
        assertEquals("30078:${alice.publicKey}:dezzy-nearby", deletion.tag("a"))
        assertEquals("30078", deletion.tag("k"))
        val cleared = NearbyCodec.buildCleared(alice, now)
        assertEquals("dezzy-nearby", cleared.tag("d"))
        assertEquals("", cleared.content)
        assertTrue(cleared.tagValues("g").isEmpty())
    }

    @Test
    fun the_query_asks_for_the_nine_zones_and_recent_events() {
        val cells = NearbyRules.cells(here)
        assertEquals(9, cells.size)
        assertTrue(cells.all { it.length == 5 })
        val json = NearbyCodec.filter(cells + here.take(4), now).toJson().toString()
        assertTrue(json.contains("\"#g\""))
        assertTrue(json.contains("\"#t\":[\"dezzy\"]"))
        assertTrue(json.contains("30078"))
        assertTrue(json.contains("\"since\":${now - 24 * 3600}"))
    }

    // ───────────── who shows up ─────────────

    @Test
    fun the_newest_event_of_a_person_counts_and_a_cleared_one_removes_them() {
        val first = presence(alice, here, song, at = now - 300)
        val moved = presence(alice, Geohash.shift(here, 0, 1)!!, other, at = now - 100)
        val list = NearbyRules.visible(listOf(first, moved), me.publicKey, emptySet(), now)
        assertEquals(1, list.size)
        assertEquals(other.videoId, list.single().song?.videoId)

        val gone = NearbyCodec.buildCleared(alice, now - 50)
        assertTrue(NearbyRules.visible(listOf(first, moved, gone), me.publicKey, emptySet(), now).isEmpty())
    }

    @Test
    fun blocked_muted_and_me_do_not_appear() {
        val events = listOf(
            presence(alice, here, song),
            presence(bob, here, song),
            presence(carol, here, song),
            presence(me, here, song),
        )
        val all = NearbyRules.visible(events, me.publicKey, emptySet(), now)
        assertEquals(setOf(alice.publicKey, bob.publicKey, carol.publicKey), all.map { it.pubkey }.toSet())
        val filtered = NearbyRules.visible(events, me.publicKey, setOf(bob.publicKey, carol.publicKey), now)
        assertEquals(listOf(alice.publicKey), filtered.map { it.pubkey })
    }

    @Test
    fun the_list_keeps_the_nine_zones_and_the_closest_first() {
        val near = presence(alice, Geohash.shift(here, 0, 1)!!, song)
        val farther = presence(bob, Geohash.shift(here, 0, 3)!!, null)
        val outside = presence(carol, Geohash.encode(48.85, 2.35, 6), song)
        val visible = NearbyRules.visible(listOf(farther, near, outside), me.publicKey, emptySet(), now)
        val people = NearbyRules.people(visible, here)
        assertEquals(listOf(alice.publicKey, bob.publicKey), people.map { it.pubkey })
        assertTrue(people[0].km <= people[1].km)
    }

    @Test
    fun radar_points_stay_inside_the_circle() {
        val zones = listOf(here, Geohash.shift(here, 0, 3)!!, Geohash.shift(here, -2, -2)!!, "u4pruy")
        zones.forEach { zone ->
            listOf(alice, bob, carol).forEach { keys ->
                val person = NearbyPerson(keys.publicKey, zone, Geohash.approxKm(here, zone), Geohash.bearing(here, zone), null)
                val (x, y) = NearbyRules.radarPoint(person, here)
                assertTrue("x $x", x in -0.8f..0.8f)
                assertTrue("y $y", y in -0.8f..0.8f)
            }
        }
    }

    // ───────────── the map ─────────────

    @Test
    fun ranking_counts_different_people_in_the_area() {
        val e1 = presence(alice, here, song)
        val e2 = presence(bob, Geohash.shift(here, 0, 1)!!, song)
        val e3 = presence(carol, here, other)
        val e4 = presence(NostrKeys.generate(), here, null)
        val faraway = presence(NostrKeys.generate(), Geohash.encode(48.85, 2.35, 6), other) // another area
        val visible = NearbyRules.visible(listOf(e1, e2, e3, e4, faraway), me.publicKey, emptySet(), now)
        val ranking = NearbyRules.topSongs(visible, here)
        assertEquals(listOf(song.videoId, other.videoId), ranking.map { it.song.videoId })
        assertEquals(listOf(2, 1), ranking.map { it.people })
        assertEquals(1, NearbyRules.topSongs(visible, here, limit = 1).size)
    }

    @Test
    fun ranking_breaks_ties_by_title() {
        val visible = NearbyRules.visible(
            listOf(presence(alice, here, song), presence(bob, here, other)),
            me.publicKey, emptySet(), now,
        )
        // one person each: "Luz de neon" comes before "Marea alta"
        assertEquals(listOf(song.videoId, other.videoId), NearbyRules.topSongs(visible, here).map { it.song.videoId })
    }

    @Test
    fun the_same_person_counts_once_per_song() {
        val visible = NearbyRules.visible(
            listOf(presence(alice, here, song, at = now - 400), presence(alice, here, song, at = now - 100)),
            me.publicKey, emptySet(), now,
        )
        assertEquals(1, NearbyRules.topSongs(visible, here).single().people)
    }

    @Test
    fun map_zones_are_the_grid_around_me_with_the_top_song() {
        val grid = NearbyRules.grid(here)
        assertEquals(3, grid.size)
        assertTrue(grid.all { it.size == 3 })
        assertEquals(here.take(5), grid[1][1])
        val east = Geohash.shift(here.take(5), 0, 1)!!
        assertEquals(east, grid[1][2])
        assertEquals(Geohash.shift(here.take(5), 1, 0), grid[0][1])

        val visible = NearbyRules.visible(
            listOf(presence(alice, here, song), presence(bob, here, song), presence(carol, here, other)),
            me.publicKey, emptySet(), now,
        )
        val zones = NearbyRules.zones(visible, here)
        assertEquals(9, zones.size)
        val mine = zones.single { it.mine }
        assertEquals(here.take(5), mine.cell)
        assertEquals(3, mine.people)
        assertEquals(song.videoId, mine.top?.videoId)
        assertTrue(zones.filter { !it.mine }.all { it.people == 0 && it.top == null })
    }

    @Test
    fun grid_leaves_out_what_is_past_a_pole() {
        val grid = NearbyRules.grid(Geohash.encode(89.99, 10.0, 6))
        assertTrue(grid[0].all { it == null })
        assertTrue(grid[1].all { it != null })
    }
}
