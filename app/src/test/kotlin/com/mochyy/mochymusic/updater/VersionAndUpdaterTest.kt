package com.mochyy.mochymusic.updater

import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.core.updater.ApkVerifier
import com.mochyy.mochymusic.core.updater.FullVersion
import com.mochyy.mochymusic.core.updater.NewsSource
import com.mochyy.mochymusic.core.updater.ReleaseNews
import com.mochyy.mochymusic.core.updater.canUseMochyRepoUpdater
import com.mochyy.mochymusic.core.updater.isNewerVersion
import com.mochyy.mochymusic.core.updater.parseFullVersion
import com.mochyy.mochymusic.ui.screens.update.shortVersion
import com.mochyy.mochymusic.video.ui.screens.settings.about.compareVersions
import com.mochyy.mochymusic.video.ui.screens.settings.about.versionOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VersionAndUpdaterTest {
    @Test
    fun `version 9_0_0 parses cleanly across updater, changelog and About helpers`() {
        val parsed = parseFullVersion("9.0.0")
        assertEquals(FullVersion(major = 9, minor = 0, patch = 0, buildNumber = 0, nightly = 0), parsed)
        assertEquals("9.0.0", parsed.name)
        assertEquals("9.0.0", shortVersion("9.0.0"))
        assertTrue(parsed > parseFullVersion("8.5.2 build#1313"))

        assertEquals(listOf(9, 0, 0), versionOf("9.0.0".substringBefore('-')))
        assertTrue(compareVersions(versionOf("9.0.0"), versionOf("v8.5.2.txt")) > 0)
        assertEquals("com.dezzy.app.debug", BuildConfig.APPLICATION_ID)
        assertEquals("9.0.1", BuildConfig.VERSION_NAME)
        assertEquals(77, BuildConfig.VERSION_CODE)
    }

    @Test
    fun `updater never offers Mochy APKs and only trusts its own repo`() {
        assertFalse(canUseMochyRepoUpdater("com.dezzy.app"))
        assertFalse(canUseMochyRepoUpdater("com.dezzy.app.debug"))
        assertTrue(canUseMochyRepoUpdater("com.mochyy.mochymusic"))

        assertTrue(isNewerVersion("v9.0.1", "9.0.0"))
        assertFalse(isNewerVersion("v8.5.2", "9.0.0"))

        // no network: the check is on the link, so a Mochy release can never be downloaded
        assertFalse(ApkVerifier.isAllowedUpdateUrl("https://github.com/realidkroo/Mochy-Music/releases/download/v9.1.0/app.apk"))
        assertTrue(ApkVerifier.isAllowedUpdateUrl("https://github.com/dezzy-music/dezzy-drop/releases/download/v9.1.0/app.apk"))
    }

    @Test
    fun `pickText follows exact tag, then language, then English, then the first`() {
        val texts = mapOf("en" to "Hello", "es" to "Hola", "pt-BR" to "Oi", "zh-TW" to "Ni hao", "id" to "Halo", "he" to "Shalom")
        assertEquals("Oi", ReleaseNews.pickText(texts, Locale.forLanguageTag("pt-BR")))
        assertEquals("Hola", ReleaseNews.pickText(texts, Locale.forLanguageTag("es-MX")))
        assertEquals("Ni hao", ReleaseNews.pickText(texts, Locale.forLanguageTag("zh-TW")))
        // android still says in / iw for these
        assertEquals("Halo", ReleaseNews.pickText(texts, Locale("in", "ID")))
        assertEquals("Shalom", ReleaseNews.pickText(texts, Locale("iw")))
        assertEquals("Hello", ReleaseNews.pickText(texts, Locale.forLanguageTag("fr")))
        assertEquals("Bonjour", ReleaseNews.pickText(mapOf("de" to "Bonjour"), Locale.forLanguageTag("fr")))
        assertEquals("", ReleaseNews.pickText(emptyMap(), Locale.ENGLISH))
    }

    @Test
    fun `a news pack is read leniently`() {
        val json = """
            {"format": 7, "version": "9.1.0", "future": {"x": 1},
             "cards": [
               {"image": {"dark": "a.webp", "light": "../evil.webp"}, "title": {"en": "One"}, "icon": "nope", "open": "x"},
               {"image": {"dark": "b.webp"}, "text": {"en": "no title, dropped"}},
               {"title": {"en": "No picture"}, "image": 5}
             ],
             "sections": [
               {"kind": "new", "items": [{"icon": "check", "text": {"en": "A"}}, {"text": {}}]},
               {"kind": "surprise", "items": [{"text": {"en": "skipped"}}]},
               {"kind": "fixed", "items": []}
             ]}
        """.trimIndent()
        val news = ReleaseNews.parse(json, NewsSource.Assets)!!
        assertEquals("9.1.0", news.version)
        assertEquals(2, news.cards.size)
        assertEquals("a.webp", news.cards[0].imageDark)
        assertNull(news.cards[0].imageLight)
        assertEquals("a.webp", news.cards[0].imageFor(dark = false))
        assertNull(news.cards[1].imageDark)
        assertEquals(1, news.sections.size)
        assertEquals(1, news.sections[0].items.size)

        assertNull(ReleaseNews.parse("not json", NewsSource.Assets))
        assertNull(ReleaseNews.parse("""{"cards": [], "sections": []}""", NewsSource.Assets))
    }

    @Test
    fun `only plain json and image names pass the zip filter`() {
        assertTrue(ReleaseNews.isSafeEntryName("novedades.json"))
        assertTrue(ReleaseNews.isSafeEntryName("widgets-oscuro.webp"))
        assertTrue(ReleaseNews.isSafeEntryName("a_b.PNG"))
        assertFalse(ReleaseNews.isSafeEntryName("../x.json"))
        assertFalse(ReleaseNews.isSafeEntryName("dir/x.png"))
        assertFalse(ReleaseNews.isSafeEntryName("dir\\x.png"))
        assertFalse(ReleaseNews.isSafeEntryName(".hidden.json"))
        assertFalse(ReleaseNews.isSafeEntryName("run.sh"))
        assertFalse(ReleaseNews.isSafeEntryName("noextension"))
        assertFalse(ReleaseNews.isSafeEntryName("a b.png"))
        assertFalse(ReleaseNews.isSafeEntryName(""))
    }
}
