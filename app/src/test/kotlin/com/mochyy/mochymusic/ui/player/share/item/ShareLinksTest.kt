package com.mochyy.mochymusic.ui.player.share.item

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinksTest {
    private fun radio(open: Map<String, String> = mapOf("id" to "abc-123", "n" to "Faro FM")) =
        ShareItem(ShareKind.RADIO, "Faro FM", open = open)

    @Test fun `youtube link is kept as it is`() {
        val item = ShareItem(ShareKind.ALBUM, "A", publicLink = "https://music.youtube.com/playlist?list=OLAK5uy_x")
        assertEquals("https://music.youtube.com/playlist?list=OLAK5uy_x", ShareLinks.of(item, false))
    }

    @Test fun `youtube link takes the minute`() {
        val item = ShareItem(
            ShareKind.VIDEO, "V", publicLink = "https://www.youtube.com/watch?v=abc",
            moment = ShareMoment("12:40", 760_000L),
        )
        assertEquals("https://www.youtube.com/watch?v=abc&t=760s", ShareLinks.of(item, true))
        assertEquals("https://www.youtube.com/watch?v=abc", ShareLinks.of(item, false))
        val short = item.copy(publicLink = "https://youtu.be/abc")
        assertEquals("https://youtu.be/abc?t=760s", ShareLinks.of(short, true))
    }

    @Test fun `a link that is not youtube is not used`() {
        val item = ShareItem(ShareKind.RADIO, "R", publicLink = "https://evil.example/x", open = mapOf("id" to "1"))
        assertTrue(ShareLinks.of(item, false)!!.startsWith("https://dezzy-tele.vercel.app/a/#k=radio"))
    }

    @Test fun `kinds Dezzy cannot open give no link without youtube`() {
        assertNull(ShareLinks.of(ShareItem(ShareKind.ALBUM, "A", open = mapOf("id" to "1")), false))
        assertNull(ShareLinks.of(radio(emptyMap()), false))
    }

    @Test fun `the data sits after the hash and round trips`() {
        val link = ShareLinks.of(radio(), false)!!
        assertTrue(link.startsWith("https://dezzy-tele.vercel.app/a/#"))
        val parsed = ShareLinks.parse(link)!!
        assertEquals(ShareKind.RADIO, parsed.kind)
        assertEquals("Faro FM", parsed.data["n"])
        assertEquals("abc-123", parsed.data["id"])
        assertNull(parsed.atMs)
    }

    @Test fun `the moment is carried and read back`() {
        val item = radio().copy(moment = ShareMoment("capítulo 5", 90_000L))
        val parsed = ShareLinks.parse(ShareLinks.of(item, true)!!)!!
        assertEquals(90_000L, parsed.atMs)
    }

    @Test fun `reads the app address with a question mark or a hash`() {
        assertEquals(ShareKind.ROOM, ShareLinks.parse("dezzy://open?k=room&c=K7M2QX")!!.kind)
        assertEquals(ShareKind.ROOM, ShareLinks.parse("dezzy://open#k=room&c=K7M2QX")!!.kind)
        assertEquals(ShareKind.ROOM, ShareLinks.parse("dezzy://open/?k=room&c=K7M2QX")!!.kind)
    }

    @Test fun `refuses anything odd`() {
        assertNull(ShareLinks.parse("https://dezzy-tele.vercel.app.evil.com/a/#k=radio&id=1"))
        assertNull(ShareLinks.parse("https://dezzy-tele.vercel.app/abc#k=radio&id=1"))
        assertNull(ShareLinks.parse("https://other.example/a/#k=radio&id=1"))
        assertNull(ShareLinks.parse("dezzy://link?c=7KQ4M2XD"))
        assertNull(ShareLinks.parse("dezzy://open?k=nothing&id=1"))
        assertNull(ShareLinks.parse("dezzy://open?k=album&id=1"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=../../etc"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=a/../b"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=http://x"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=%00"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=%ZZ"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&Bad=1"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=1&id=2"))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=" + "x".repeat(201)))
        assertNull(ShareLinks.parse("dezzy://open?k=radio&id=1&t=abc"))
        assertNotNull(ShareLinks.parse("dezzy://open?k=radio&id=1&t=30"))
    }

    @Test fun `values that are addresses are never put in a link`() {
        val link = ShareLinks.of(radio(mapOf("id" to "1", "u" to "http://iptv.example/list.m3u")), false)!!
        assertTrue(!link.contains("iptv"))
    }

    @Test fun `a podcast feed travels only when it is https`() {
        val podcast = { feed: String -> ShareItem(ShareKind.PODCAST, "Show", open = mapOf("feed" to feed)) }
        val link = ShareLinks.of(podcast("https://example.org/rss.xml"), false)!!
        assertEquals("https://example.org/rss.xml", ShareLinks.parse(link)!!.data["feed"])
        assertNull(ShareLinks.of(podcast("http://example.org/rss.xml"), false))
    }
}
