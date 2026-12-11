package com.mochyy.mochymusic.modules.web

import com.mochyy.mochymusic.modules.web.ModuleLinks.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// a pasted link read as the exact json file it names, and what each kind of json file turns into
class ModuleLinksTest {

    private fun fixture(name: String) = requireNotNull(javaClass.classLoader?.getResourceAsStream("modules/$name")) { name }.bufferedReader().use { it.readText() }

    // what the registry does first: normalize, then ask for the folder and the exact file
    private fun exactOf(link: String): String? {
        val address = ModuleLinks.normalize(link)
        val base = requireNotNull(WebModuleManifest.baseOf(address))
        return ModuleLinks.exactFile(address, base)
    }

    @Test fun `a json with another name is the exact file and its folder is the base`() {
        assertEquals("https://x.com/a/lrclib.json", exactOf("https://x.com/a/lrclib.json"))
        assertEquals("https://x.com/a", WebModuleManifest.baseOf("https://x.com/a/lrclib.json"))
    }

    @Test fun `a manifest json is the exact file too`() {
        assertEquals("https://x.com/a/manifest.json", exactOf("https://x.com/a/manifest.json"))
        assertEquals("https://x.com/a", WebModuleManifest.baseOf("https://x.com/a/manifest.json"))
    }

    @Test fun `a folder or a site has no exact file`() {
        assertNull(exactOf("https://x.com/a/"))
        assertNull(exactOf("https://x.com"))
    }

    @Test fun `a link without https gets one`() {
        assertEquals("https://x.com/a/lrclib.json", exactOf("x.com/a/lrclib.json"))
        assertEquals("http://192.168.1.5:8080/m.json", exactOf("192.168.1.5:8080/m.json"))
    }

    @Test fun `a github page for a file becomes its raw address`() {
        assertEquals(
            "https://raw.githubusercontent.com/u/r/main/letras.json",
            ModuleLinks.normalize("https://github.com/u/r/blob/main/letras.json"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/u/r/main/dir/letras.json",
            exactOf("github.com/u/r/blob/main/dir/letras.json"),
        )
    }

    @Test fun `a github link with a query keeps it`() {
        assertEquals(
            "https://raw.githubusercontent.com/u/r/main/letras.json?raw=1",
            ModuleLinks.normalize("https://github.com/u/r/blob/main/letras.json?raw=1"),
        )
        assertEquals("https://x.com/a/lrclib.json?dl=1", exactOf("https://x.com/a/lrclib.json?dl=1"))
    }

    @Test fun `a github project and a release are left alone`() {
        assertEquals("https://github.com/u/r", ModuleLinks.normalize("https://github.com/u/r"))
        assertEquals("https://github.com/u/r/releases/tag/v1", ModuleLinks.normalize("https://github.com/u/r/releases/tag/v1"))
    }

    @Test fun `a gist becomes its raw file`() {
        val raw = "https://gist.githubusercontent.com/someone/0123abcd/raw"
        assertEquals(raw, ModuleLinks.normalize("https://gist.github.com/someone/0123abcd"))
        assertEquals(raw, exactOf("https://gist.github.com/someone/0123abcd#file-a-json"))
    }

    @Test fun `a gist link that names its raw file is not changed`() {
        val link = "https://gist.githubusercontent.com/someone/0123abcd/raw/abc/lrclib.json"
        assertEquals(link, ModuleLinks.normalize(link))
        assertEquals(link, exactOf(link))
    }

    @Test fun `a lyrics provider is a module that brings a service`() {
        val kind = ModuleLinks.classify(fixture("lyrics-provider.json"))
        assertTrue(kind is Kind.Module)
        assertEquals("https://lrclib.net", (kind as Kind.Module).manifest.url)
        assertTrue(kind.manifest.hasLyrics)
    }

    @Test fun `a look on its own is a module`() {
        assertTrue(ModuleLinks.classify(fixture("look-only.json")) is Kind.Module)
    }

    @Test fun `a websites manifest is a website`() {
        assertEquals(Kind.Website, ModuleLinks.classify(fixture("website-manifest.json")))
    }

    @Test fun `a list of sources gives its links, github projects included`() {
        val kind = ModuleLinks.classify(fixture("sources-list.json"))
        assertEquals(
            Kind.Links(
                listOf(
                    "https://raw.githubusercontent.com/u/r/main/letras.json",
                    "https://x.com/a/lrclib.json",
                    "https://github.com/someone/mochy-module",
                ),
            ),
            kind,
        )
    }

    @Test fun `an array of links gives each once`() {
        assertEquals(
            Kind.Links(listOf("https://x.com/a/manifest.json", "https://x.com/b/other.json")),
            ModuleLinks.classify(fixture("links-array.json")),
        )
    }

    @Test fun `json that says nothing a module does is unknown`() {
        assertEquals(Kind.Unknown, ModuleLinks.classify(fixture("unknown.json")))
        assertEquals(Kind.Unknown, ModuleLinks.classify("[]"))
        assertEquals(Kind.Unknown, ModuleLinks.classify("42"))
    }

    @Test fun `a web page is not json`() {
        assertEquals(Kind.NotJson, ModuleLinks.classify("<!doctype html><html></html>"))
    }
}
