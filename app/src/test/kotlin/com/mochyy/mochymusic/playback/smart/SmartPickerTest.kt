package com.mochyy.mochymusic.playback.smart

import com.mochyy.mochymusic.playback.smart.SmartPicker.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SmartPickerTest {
    private fun song(id: String, artist: String, title: String = id, duration: Int = 200) = SmartSong(id, title, listOf(artist), duration)

    @Test
    fun versionsOfOneSongAreTheSame() {
        val plain = song("a", "Kioto", "Marea baja")
        listOf("Marea Baja (En vivo)", "Marea baja - 2011 Remaster", "Marea baja feat. Aurora", "Marea baja [Official Video]")
            .forEach { assertEquals(it, plain.work, song("b", "kioto", it).work) }
        assertFalse(plain.work == song("b", "Kioto", "Marea alta").work)
        assertFalse(plain.work == song("b", "Aurora", "Marea baja").work)
    }

    @Test
    fun everyArtistSpeaksBeforeAnyRepeats() {
        val list = List(20) { song("k$it", "Kioto") } + listOf(song("a", "Aurora"), song("l", "Luna"))
        repeat(20) { round ->
            val seeds = SmartPicker.seeds(list, emptyMap(), 3, emptySet(), Random(round))
            assertEquals(setOf("kioto", "aurora", "luna"), seeds.map { it.artist }.toSet())
        }
    }

    @Test
    fun usedSeedsAreNotAskedAgain() {
        val list = List(5) { song("s$it", "a$it") }
        val seeds = SmartPicker.seeds(list, emptyMap(), 10, setOf("s0", "s1"), Random(1))
        assertEquals(setOf("s2", "s3", "s4"), seeds.map { it.id }.toSet())
    }

    @Test
    fun agreementBeatsASingleFirstPlace() {
        val shared = song("shared", "x")
        val answers = listOf(
            SmartAnswer(listOf(song("one", "y"), song("o2", "y2"), shared)),
            SmartAnswer(listOf(song("two", "z"), song("o3", "z2"), shared)),
        )
        assertEquals("shared", SmartPicker.rank(answers, listOf(song("mine", "m"))).first().id)
    }

    @Test
    fun leavesOutWhatTheListHasAndWhatWasRemoved() {
        val list = listOf(song("mine", "Kioto", "Marea baja"))
        val answer = SmartAnswer(
            listOf(
                song("mine", "Kioto"), song("live", "Kioto", "Marea baja (Live)"), song("gone", "Aurora"),
                song("mix", "DJ", duration = 3600), song("jingle", "Ad", duration = 12), song("good", "Luna"),
            ),
        )
        assertEquals(listOf("good"), SmartPicker.rank(listOf(answer), list, blocked = setOf("gone")).map { it.id })
    }

    @Test
    fun anArtistNeverFloodsAndOneThrownOutThreeTimesIsGone() {
        val answer = SmartAnswer(List(6) { song("k$it", "Kioto") } + song("a", "Aurora"))
        val list = listOf(song("m", "Mar"))
        assertEquals(2, SmartPicker.rank(listOf(answer), list).count { it.artist == "kioto" })
        assertEquals(listOf("a"), SmartPicker.rank(listOf(answer), list, rejectedArtists = mapOf("kioto" to 3)).map { it.id })
    }

    @Test
    fun oneNewSongForEveryThreeOfYours() {
        val upcoming = List(9) { Slot("a$it") }
        assertEquals(3, SmartPicker.room(upcoming, 3))
        assertEquals(listOf(0, 1, 2, -1, 3, 4, 5, -2, 6, 7, 8, -3), SmartPicker.weave(upcoming, listOf("x", "y", "z"), 3))
    }

    @Test
    fun aNewSongNeverSitsNextToItsOwnArtist() {
        val upcoming = listOf(Slot("a"), Slot("b"), Slot("kioto"), Slot("aurora"), Slot("c"))
        // both first picks clash with a neighbour, so the third goes in
        assertEquals(listOf(0, 1, 2, -3, 3, 4), SmartPicker.weave(upcoming, listOf("kioto", "aurora", "luna"), 3))
    }

    @Test
    fun toppingUpCountsFromTheLastNewSongAndSkipsHandQueuedOnes() {
        val upcoming = listOf(Slot("q", fixed = true), Slot("a"), Slot("b"), Slot("n", smart = true), Slot("c"), Slot("d"), Slot("e"))
        assertEquals(1, SmartPicker.room(upcoming, 3))
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, -1), SmartPicker.weave(upcoming, listOf("x"), 3))
    }

    @Test
    fun aShortListStillGetsOne() {
        val upcoming = listOf(Slot("a"), Slot("b"))
        assertEquals(1, SmartPicker.room(upcoming, 3))
        assertEquals(listOf(0, 1, -1), SmartPicker.weave(upcoming, listOf("x"), 3))
        assertEquals(0, SmartPicker.room(emptyList(), 3))
        assertEquals(emptyList<Int>(), SmartPicker.weave(emptyList(), listOf("x"), 3))
    }

    @Test
    fun artistsAreKeptApart() {
        repeat(50) { round ->
            val songs = (List(5) { "a$it" } + List(4) { "b$it" } + List(3) { "c$it" }).shuffled(Random(round))
            val spread = SmartPicker.spread(songs, "a") { it.take(1) }
            assertEquals(songs.sorted(), spread.sorted())
            assertTrue(spread.toString(), spread.first().take(1) != "a")
            assertTrue(spread.toString(), spread.zipWithNext().none { (x, y) -> x[0] == y[0] })
        }
    }

    @Test
    fun aListByOneArtistStillPlaysWhole() {
        val songs = List(6) { "a$it" }
        assertEquals(songs, SmartPicker.spread(songs, "a") { it.take(1) })
    }
}
