package com.mochyy.mochymusic.ui.player.pieces

import com.mochyy.mochymusic.constants.PlayerStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDesignsTest {
    private val one = PlayerDesign("One", PlayerStyle.GLASS, PlayerPieces(cover = PieceCover.ROUND_DISC, extras = PieceExtras.NONE))
    private val two = PlayerDesign("Two", PlayerStyle.OPEN_CLASSIC, PlayerPieces())

    @Test fun `the list is written and read back`() {
        assertEquals(listOf(one, two), PlayerDesigns.read(PlayerDesigns.write(listOf(one, two))))
    }

    @Test fun `reading never throws`() {
        listOf(null, "", "   ", "not json", "{}", "[1,2,3]", "[{\"s\":5}]", "[null]", "[[]]", "[{").forEach {
            assertTrue(it, PlayerDesigns.read(it).isEmpty())
        }
    }

    @Test fun `an entry with an unknown style is left out and the others stay`() {
        val json = "[{\"n\":\"a\",\"s\":\"NOPE\",\"p\":\"v1\"},{\"n\":\"b\",\"s\":\"GLASS\",\"p\":\"v1;c=TURNTABLE\"},{\"n\":\"c\",\"s\":\"FLAGSHIP\",\"p\":\"v1\"}]"
        val read = PlayerDesigns.read(json)
        assertEquals(1, read.size)
        assertEquals("b", read[0].name)
        assertEquals(PieceCover.TURNTABLE, read[0].pieces.cover)
    }

    @Test fun `no more than forty are kept`() {
        val many = List(60) { PlayerDesign("n$it", PlayerStyle.GLASS, PlayerPieces()) }
        assertEquals(PlayerDesigns.MaxDesigns, PlayerDesigns.read(PlayerDesigns.write(many)).size)
    }

    @Test fun `names are cleaned`() {
        assertEquals("", PlayerDesigns.cleanName(null))
        assertEquals("ab", PlayerDesigns.cleanName(" a\tb "))
        assertEquals(PlayerDesigns.MaxName, PlayerDesigns.cleanName("x".repeat(100)).length)
    }

    @Test fun `origins list who each piece comes from`() {
        val origins = PlayerDesigns.originsOf(one.pieces)
        assertEquals(listOf(PieceSlot.COVER to PieceSource.MOCHY, PieceSlot.EXTRAS to PieceSource.DEZZY), origins)
        assertTrue(PlayerDesigns.originsOf(PlayerPieces()).isEmpty())
    }
}
