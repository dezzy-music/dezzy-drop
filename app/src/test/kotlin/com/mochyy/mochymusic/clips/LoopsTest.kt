// LoopsTest.kt: reading Loops answers (with and without fields), what may be shown, the mix of tag feeds,
// the wait after a 429, server addresses and the sign-in link

package com.mochyy.mochymusic.clips

import com.mochyy.mochymusic.clips.loops.LoopsParse
import com.mochyy.mochymusic.clips.loops.LoopsRules
import com.mochyy.mochymusic.clips.loops.LoopsVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopsTest {
    private val full = """
        {"data":{"id":"42","account":{"id":"7","name":"Valeria","username":"valeria.sol","avatar":"https://x/a.jpg"},
        "caption":"Mi version #cover #guitarra","url":"https://loops.video/v/abc",
        "is_sensitive":false,
        "media":{"thumbnail":"https://x/t.jpg","src_url":"https://x/v.mp4","hls_url":null,"duration":14.5,"width":720,"height":1280},
        "likes":1200,"shares":3,"comments":48,"has_liked":true,"tags":["cover","guitarra"],
        "permissions":{"can_embed":true,"can_download":false},
        "audio":{"sound_id":"99"},"meta":{"contains_ai":false,"contains_ad":false},"extra_new_field":{"a":1}}}
    """.trimIndent()

    private fun video(
        id: String,
        tags: List<String> = emptyList(),
        canEmbed: Boolean? = true,
        sensitive: Boolean = false,
        ad: Boolean = false,
        src: String? = "https://x/$id.mp4",
        user: String = "u$id",
    ) = LoopsVideo(
        id = id, url = "https://loops.video/v/$id", username = user, displayName = user, avatarUrl = null, accountId = null,
        caption = "", thumbnailUrl = null, srcUrl = src, hlsUrl = null, durationSec = 10.0, width = 720, height = 1280,
        likes = 0, comments = 0, shares = 0, hasLiked = false, tags = tags, isSensitive = sensitive, containsAd = ad,
        canEmbed = canEmbed, soundId = null,
    )

    @Test
    fun readsAFullVideoResource() {
        val v = LoopsParse.single(full)!!
        assertEquals("42", v.id)
        assertEquals("valeria.sol", v.username)
        assertEquals("@valeria.sol", v.handle)
        assertEquals("https://x/v.mp4", v.playUrl)
        assertEquals(14.5, v.durationSec, 0.001)
        assertEquals(1200L, v.likes)
        assertEquals(48L, v.comments)
        assertTrue(v.hasLiked)
        assertEquals(listOf("cover", "guitarra"), v.tags)
        assertEquals(true, v.canEmbed)
        assertEquals("99", v.soundId)
        assertTrue(v.isComplete)
    }

    @Test
    fun readsAVideoWithAlmostNothing() {
        val v = LoopsParse.single("""{"id":5}""")!!
        assertEquals("5", v.id)
        assertEquals("", v.username)
        assertNull(v.playUrl)
        assertNull(v.canEmbed)
        assertEquals(0L, v.likes)
        assertTrue(v.tags.isEmpty())
        assertFalse(v.isComplete)
    }

    @Test
    fun toleratesCountsAsTextAndNulls() {
        val v = LoopsParse.single("""{"id":"1","likes":"15","comments":null,"has_liked":"1","media":{"src_url":null}}""")!!
        assertEquals(15L, v.likes)
        assertEquals(0L, v.comments)
        assertTrue(v.hasLiked)
        assertNull(v.srcUrl)
    }

    @Test
    fun answerWithoutAnIdIsNotAVideo() {
        assertNull(LoopsParse.single("""{"data":{"caption":"hi"}}"""))
        assertNull(LoopsParse.single("not json"))
    }

    @Test
    fun tagFeedRowsLackTheAddressAndPermissionsAndEmptyRowsAreSkipped() {
        val text = """{"data":[
            {"id":"1","caption":"a","media":{"thumbnail":"https://x/1.jpg","duration":9}},
            [],
            {"video":{"id":"2","media":{}}},
            {"id":"3"}
        ],"meta":{"next_cursor":"abc","per_page":10}}"""
        val page = LoopsParse.page(text)
        assertEquals(listOf("1", "2", "3"), page.videos.map { it.id })
        assertEquals("abc", page.nextCursor)
        assertTrue(page.videos.none { it.isComplete })
        assertNull(page.videos[0].canEmbed)
    }

    @Test
    fun pageAcceptsABareArrayAndNoCursor() {
        val page = LoopsParse.page("""[{"id":"1"},{"id":"2"}]""")
        assertEquals(2, page.videos.size)
        assertNull(page.nextCursor)
        assertEquals(0, LoopsParse.page("garbage").videos.size)
    }

    @Test
    fun readsTrendingTagsAsObjectsOrText() {
        val tags = LoopsParse.tags("""{"data":[{"id":"1","name":"music"},"#Guitarra",{"tag":"beat"},{}]}""")
        assertEquals(listOf("music", "Guitarra", "beat"), tags.map { it.name })
        assertEquals("1", tags[0].id)
    }

    @Test
    fun readsReportReasons() {
        val list = LoopsParse.reportReasons("""{"data":[{"key":"spam","title":"Spam"},{"id":"abuse","name":"Abuse"}]}""")
        assertEquals(listOf("spam" to "Spam", "abuse" to "Abuse"), list)
        val map = LoopsParse.reportReasons("""{"spam":"Spam","other":{"title":"Other"}}""")
        assertEquals(listOf("spam" to "Spam", "other" to "Other"), map)
    }

    @Test
    fun onlyEmbeddableVideosAreShown() {
        assertTrue(LoopsRules.isShowable(video("1"), hideSensitive = true))
        assertFalse(LoopsRules.isShowable(video("1", canEmbed = false), true))
        assertFalse(LoopsRules.isShowable(video("1", canEmbed = null), true))
        assertFalse(LoopsRules.isShowable(video("1", src = null), true))
    }

    @Test
    fun sensitiveAndAdsAreHidden() {
        assertFalse(LoopsRules.isShowable(video("1", sensitive = true), hideSensitive = true))
        assertTrue(LoopsRules.isShowable(video("1", sensitive = true), hideSensitive = false))
        assertFalse(LoopsRules.isShowable(video("1", ad = true), hideSensitive = false))
    }

    @Test
    fun picksTheMusicalTags() {
        assertEquals(listOf("Music", "baile"), LoopsRules.musicTagsAmong(listOf("Music", "cats", "baile", "news")))
        assertTrue(LoopsRules.isMusical(video("1", tags = listOf("#Guitarra"))))
        assertFalse(LoopsRules.isMusical(video("1", tags = listOf("cats"))))
    }

    @Test
    fun mixInterleavesWithoutRepeats() {
        val a = listOf(video("1"), video("2"), video("3"))
        val b = listOf(video("10"), video("2"), video("11"))
        val mixed = LoopsRules.mix(listOf(a, b), seen = emptySet())
        assertEquals(listOf("1", "10", "2", "3", "11"), mixed.map { it.id })
    }

    @Test
    fun mixLeavesOutWhatWasSeenOrHidden() {
        val a = listOf(video("1"), video("2"), video("3", user = "bad"))
        val mixed = LoopsRules.mix(listOf(a), seen = setOf("2")) { it.username == "bad" }
        assertEquals(listOf("1"), mixed.map { it.id })
        assertTrue(LoopsRules.mix(emptyList(), emptySet()).isEmpty())
    }

    @Test
    fun lessLikeThisPushesThemDownKeepingTheOrder() {
        val list = listOf(video("1", tags = listOf("cover")), video("2", tags = listOf("piano")), video("3", user = "pesado"), video("4"))
        val out = LoopsRules.demote(list, mapOf("cover" to 1), mapOf("pesado" to 1))
        assertEquals(listOf("2", "4", "1", "3"), out.map { it.id })
        assertEquals(list, LoopsRules.demote(list, emptyMap(), emptyMap()))
    }

    @Test
    fun keepsOnlyTheNewestSeenIds() {
        val ids = (1..2500).map { it.toString() }
        val kept = LoopsRules.trimSeen(ids)
        assertEquals(2000, kept.size)
        assertEquals("2500", kept.last())
        assertEquals("501", kept.first())
    }

    @Test
    fun waitAfterA429() {
        val now = 1_800_000_000_000L
        assertEquals(7_000L, LoopsRules.rateLimitWaitMs("7", null, now))
        assertEquals(12_000L, LoopsRules.rateLimitWaitMs(null, "${now / 1000 + 12}", now))
        assertEquals(20_000L, LoopsRules.rateLimitWaitMs(null, "20", now))
        assertEquals(LoopsRules.DefaultWaitMs, LoopsRules.rateLimitWaitMs(null, null, now))
        assertEquals(LoopsRules.DefaultWaitMs, LoopsRules.rateLimitWaitMs(null, "soon", now))
        // a reset already in the past still waits a moment, and an absurd one is capped
        assertEquals(1_000L, LoopsRules.rateLimitWaitMs(null, "${now / 1000 - 50}", now))
        assertEquals(15 * 60_000L, LoopsRules.rateLimitWaitMs("999999", null, now))
    }

    @Test
    fun serverAddressesAreCleanedOrRefused() {
        assertEquals("https://loops.video", LoopsRules.normalizeServer("loops.video"))
        assertEquals("https://loops.video", LoopsRules.normalizeServer("  HTTPS://Loops.Video/some/path?x=1 "))
        assertEquals("https://loops.example:8443", LoopsRules.normalizeServer("https://loops.example:8443"))
        assertNull(LoopsRules.normalizeServer("http://loops.video"))
        assertNull(LoopsRules.normalizeServer("localhost"))
        assertNull(LoopsRules.normalizeServer(""))
        assertNull(LoopsRules.normalizeServer("https://user:pass@loops.video"))
        assertNull(LoopsRules.normalizeServer("javascript:alert(1)"))
    }

    @Test
    fun signInLinkUsesPkceAndTheDezzyCallback() {
        val url = LoopsRules.authorizeUrl("https://loops.video", "12", "st4te", "chal")
        assertTrue(url.startsWith("https://loops.video/oauth/authorize?"))
        assertTrue(url.contains("client_id=12"))
        assertTrue(url.contains("redirect_uri=dezzy%3A%2F%2Floops-callback"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("code_challenge=chal"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("state=st4te"))
        assertNotNull(url)
    }
}
