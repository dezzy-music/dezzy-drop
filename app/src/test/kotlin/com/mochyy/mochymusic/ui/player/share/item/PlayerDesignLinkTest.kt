package com.mochyy.mochymusic.ui.player.share.item

import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.ui.component.SeekBarStyle
import com.mochyy.mochymusic.ui.player.pieces.PieceButtons
import com.mochyy.mochymusic.ui.player.pieces.PieceCover
import com.mochyy.mochymusic.ui.player.pieces.PieceExtras
import com.mochyy.mochymusic.ui.player.pieces.PieceTitle
import com.mochyy.mochymusic.ui.player.pieces.PlayerDesign
import com.mochyy.mochymusic.ui.player.pieces.PlayerDesigns
import com.mochyy.mochymusic.ui.player.pieces.PlayerPieces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDesignLinkTest {
    private val pieces = PlayerPieces(
        cover = PieceCover.TURNTABLE,
        title = PieceTitle.CENTER,
        buttons = PieceButtons.M3_TONAL,
        extras = PieceExtras.VOLUME,
    )
    private val design = PlayerDesign("Mi reproductor", PlayerStyle.GLASS, pieces)

    // what the web page in front of the link accepts: letters, digits and % . _ ~ * -
    private val pageSafe = Regex("[A-Za-z0-9%._~*-]*")

    private fun read(link: String): PlayerDesign? {
        val parsed = ShareLinks.parse(link)!!
        assertEquals(ShareKind.PLAYER, parsed.kind)
        return PlayerDesigns.fromLink(parsed.data["s"], parsed.data["p"], parsed.data["n"], "fallback")
    }

    @Test fun `a design goes out as a link and comes back the same`() {
        val link = ShareLinks.of(PlayerDesigns.shareItem(design), false)!!
        assertTrue(link.startsWith("https://dezzy-tele.vercel.app/a/#k=player"))
        assertTrue(link.length < 1200)
        assertEquals(design, read(link))
    }

    @Test fun `every value of the link is spelled with characters the page accepts`() {
        val link = ShareLinks.of(PlayerDesigns.shareItem(design.copy(name = "Mi reproductor de prueba ñandú")), false)!!
        val query = link.substringAfter('#')
        query.split('&').forEach { pair ->
            assertTrue(pair, pageSafe.matches(pair.substringBefore('=')))
            assertTrue(pair, pageSafe.matches(pair.substringAfter('=')))
        }
    }

    @Test fun `the text is the name and the link`() {
        val item = PlayerDesigns.shareItem(design)
        assertEquals("Mi reproductor\n" + ShareLinks.of(item.copy(text = null), false), item.text)
    }

    @Test fun `a design with no pieces round trips`() {
        val plain = PlayerDesign("Plain", PlayerStyle.DEEZER, PlayerPieces())
        assertEquals(plain, read(ShareLinks.of(PlayerDesigns.shareItem(plain), false)!!))
    }

    @Test fun `the pieces written with a semicolon are still read`() {
        val made = PlayerDesigns.fromLink("SPOTIFY", "v1;c=TURNTABLE;t=BIG", "x", "f")!!
        assertEquals(PieceCover.TURNTABLE, made.pieces.cover)
        assertEquals(PieceTitle.BIG, made.pieces.title)
    }

    @Test fun `an unknown style is refused`() {
        assertNull(PlayerDesigns.fromLink("NOPE", "v1", "n", "f"))
        assertNull(PlayerDesigns.fromLink(null, "v1", "n", "f"))
    }

    @Test fun `a style with no pieces to swap is refused`() {
        assertNull(PlayerDesigns.fromLink("FLAGSHIP", "v1", "n", "f"))
        assertNull(PlayerDesigns.fromLink("MODULE", "v1", "n", "f"))
    }

    @Test fun `made up pieces are left out and the rest is kept`() {
        val made = PlayerDesigns.fromLink("GLASS", "v1.c-HOLOGRAM.t-BIG.z-1.b-NOPE.u-ROUND", "n", "f")!!
        assertNull(made.pieces.cover)
        assertNull(made.pieces.bar)
        assertEquals(PieceTitle.BIG, made.pieces.title)
        assertEquals(PieceButtons.ROUND, made.pieces.buttons)
    }

    @Test fun `pieces a style does not have are cut away`() {
        // Matrix only takes a bar
        val made = PlayerDesigns.fromLink("OPEN_MATRIX", "v1.c-TURNTABLE.t-BIG.b-" + SeekBarStyle.PLAIN.name, "n", "f")!!
        assertNull(made.pieces.cover)
        assertNull(made.pieces.title)
        assertEquals(SeekBarStyle.PLAIN, made.pieces.bar)
    }

    @Test fun `junk instead of pieces gives the plain design`() {
        assertTrue(PlayerDesigns.fromLink("GLASS", "%%%;;;===", "n", "f")!!.pieces.isEmpty)
        assertTrue(PlayerDesigns.fromLink("GLASS", "x".repeat(5000), "n", "f")!!.pieces.isEmpty)
        assertTrue(PlayerDesigns.fromLink("GLASS", null, "n", "f")!!.pieces.isEmpty)
    }

    @Test fun `a very long name is cut and a bad one is cleaned`() {
        val long = PlayerDesigns.fromLink("GLASS", "v1", "n".repeat(500), "f")!!
        assertEquals(PlayerDesigns.MaxName, long.name.length)
        val bad = PlayerDesigns.fromLink("GLASS", "v1", "  a\u0000b\nc\\d  ", "f")!!
        assertEquals("abcd", bad.name)
        assertEquals("fallback", PlayerDesigns.fromLink("GLASS", "v1", "\u0001\u0002", "fallback")!!.name)
    }

    @Test fun `a name that looks like an address does not drop out of the link`() {
        val named = design.copy(name = "http://evil/../x")
        assertTrue(!named.copy(name = PlayerDesigns.cleanName(named.name)).name.contains("://"))
        val clean = PlayerDesigns.cleanName(named.name)
        val link = ShareLinks.of(PlayerDesigns.shareItem(named.copy(name = clean)), false)!!
        assertEquals(clean, read(link)!!.name)
    }

    @Test fun `a link with a long name still fits the limit`() {
        val link = ShareLinks.of(PlayerDesigns.shareItem(design.copy(name = "ñ".repeat(40))), false)!!
        assertTrue(link.length < 1200)
        assertEquals(PlayerDesigns.MaxName, read(link)!!.name.length)
    }
}
