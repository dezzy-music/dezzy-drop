package com.mochyy.mochymusic.ui.player.share.item

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareableFeedTest {
    @Test fun `a plain public feed passes`() {
        assertEquals("https://feeds.example.org/show/rss.xml", shareableFeed("https://feeds.example.org/show/rss.xml"))
    }

    @Test fun `not https, with a query, a user or a fragment is refused`() {
        assertNull(shareableFeed("http://feeds.example.org/rss"))
        assertNull(shareableFeed("https://feeds.example.org/rss?key=1"))
        assertNull(shareableFeed("https://user@feeds.example.org/rss"))
        assertNull(shareableFeed("https://feeds.example.org/rss#x"))
        assertNull(shareableFeed(null))
    }

    @Test fun `paid and private hosts are refused`() {
        assertNull(shareableFeed("https://www.patreon.com/rss/show"))
        assertNull(shareableFeed("https://feeds.supercast.com/podcasts/abc"))
        assertNull(shareableFeed("https://show.supportingcast.fm/feed"))
        assertNull(shareableFeed("https://x.memberful.com/rss"))
        assertNull(shareableFeed("https://author.substack.com/feed"))
    }

    @Test fun `a path piece that looks like a key is refused`() {
        assertNull(shareableFeed("https://feeds.example.org/p/9f8a7b6c5d4e3f2a1b0c9d8e7f6a5b4c/rss"))
        assertEquals("https://feeds.example.org/the-long-name-of-a-show-without-numbers", shareableFeed("https://feeds.example.org/the-long-name-of-a-show-without-numbers"))
    }
}
