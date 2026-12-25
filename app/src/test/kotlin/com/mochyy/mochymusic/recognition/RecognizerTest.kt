package com.mochyy.mochymusic.recognition

import com.mochyy.mochymusic.lyrics.AudioPrinter
import com.mochyy.mochymusic.lyrics.AudioPrints
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class RecognizerTest {
    private val rate = SoundTap.SampleRate

    /** Made-up music: three notes at a time, new ones four times a second. */
    private fun music(seed: Int, seconds: Int): ShortArray {
        val random = Random(seed)
        val step = rate / 4
        val notes = List(seconds * 4) { List(3) { 330.0 * 2.0.pow(random.nextInt(30) / 12.0) } }
        return ShortArray(seconds * rate) { i ->
            val fade = 1.0 - (i % step) / step.toDouble() * 0.7
            (notes[i / step].sumOf { hz -> sin(2 * PI * hz * i / rate) + 0.4 * sin(4 * PI * hz * i / rate) } * fade * 5_000).toInt().toShort()
        }
    }

    private fun printsOf(samples: ShortArray): AudioPrints =
        AudioPrinter().run {
            feed(ShortBuffer.wrap(samples), 1, rate, 0)
            finish()!!
        }

    private fun withNoise(samples: ShortArray, loud: Int): ShortArray {
        val random = Random(99)
        return ShortArray(samples.size) { (samples[it] + random.nextInt(-loud, loud)).coerceIn(-32_768, 32_767).toShort() }
    }

    @Test
    fun aPieceIsFoundInItsSongAndAtItsSecond() {
        val songs = (1..4).associate { "song$it" to music(it, 60) }
        val piece = withNoise(songs.getValue("song3").copyOfRange(20 * rate, 28 * rate), 1_500)
        val search = PrintSearch(PrintSearch.printsOf(piece)!!)
        songs.forEach { (id, samples) -> search.look(id, printsOf(samples)) }
        val hit = search.best
        assertNotNull(hit)
        assertEquals("song3", hit!!.songId)
        assertTrue("at ${hit.startMs}", abs(hit.startMs - 20_000) < 200)
    }

    @Test
    fun aSongThatIsNotSavedIsNotFound() {
        val search = PrintSearch(PrintSearch.printsOf(music(50, 8))!!)
        (1..4).forEach { search.look("song$it", printsOf(music(it, 60))) }
        assertNull(search.best)
    }

    @Test
    fun printsAreTheSameAfterSaving() {
        val prints = printsOf(music(7, 25))
        val (id, back) = SongPrints.read(SongPrints.write("LOCAL_ñ", prints))!!
        assertEquals("LOCAL_ñ", id)
        assertArrayEquals(prints.prints, back.prints)
        assertArrayEquals(prints.loud, back.loud)
        assertEquals(prints.originMs, back.originMs)
        assertNull(SongPrints.read(SongPrints.write("nothing", null)))
    }

    @Test
    fun quietSoundIsRaisedAndNoiseIsTakenDown() {
        val song = music(3, 8)
        val quiet = ShortArray(song.size) { (song[it] / 100).toShort() }
        assertTrue(SoundCleaner.level(SoundCleaner.boost(quiet, rate)) > SoundCleaner.level(quiet) * 20)
        val noisy = withNoise(song, 9_000)
        assertTrue(SoundCleaner.noise(noisy) > SoundCleaner.noise(song))
        assertTrue(SoundCleaner.noise(SoundCleaner.clean(noisy, rate)) < SoundCleaner.noise(noisy))
        assertTrue(SoundCleaner.isSilent(ShortArray(4_000)))
    }

    @Test
    fun aFasterSongGoesBackToItsSpeed() {
        val song = music(5, 60)
        val fast = SoundCleaner.speed(song.copyOfRange(10 * rate, 20 * rate), 1.25)
        assertEquals(8 * rate, fast.size)
        val search = PrintSearch(PrintSearch.printsOf(SoundCleaner.speed(fast, 0.8))!!)
        search.look("song5", printsOf(song))
        assertEquals("song5", search.best?.songId)
    }

    @Test
    fun wordsAreComparedWithTheLyrics() {
        val lyrics = "Camina despacio la tarde de invierno\nY nadie responde a mi canción"
        assertEquals(1f, WordSearch.share("la tarde de INVIERNO", lyrics), 0.001f)
        assertEquals(1f, WordSearch.share("a mi cancion", lyrics), 0.001f)
        assertTrue(WordSearch.share("la tarde de verano amarillo", lyrics) in 0.35f..0.8f)
        assertEquals(0f, WordSearch.share("mi tarde nadie", lyrics), 0.001f)
    }
}
