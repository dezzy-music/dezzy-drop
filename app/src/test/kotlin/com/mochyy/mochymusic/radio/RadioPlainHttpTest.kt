package com.mochyy.mochymusic.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RadioPlainHttpTest {
    @Test
    fun httpsCandidateOnlyForHttp() {
        assertEquals("https://radio.example/live.mp3", radioHttpsCandidate("http://radio.example/live.mp3"))
        assertEquals("https://radio.example:8000/live", radioHttpsCandidate("http://radio.example:8000/live"))
        assertEquals("https://radio.example/live", radioHttpsCandidate("http://radio.example:80/live"))
        assertNull(radioHttpsCandidate("https://radio.example/live"))
        assertNull(radioHttpsCandidate("ftp://radio.example/live"))
    }

    @Test
    fun parsesIcyResponse() {
        val head = parseRadioHttpHead("ICY 200 OK\r\nicy-name: Test FM\r\nIcy-MetaInt: 16000\r\nContent-Type: audio/mpeg\r\n\r\n")!!
        assertEquals(200, head.status)
        assertEquals("OK", head.message)
        assertEquals("16000", head.header("icy-metaint"))
        assertEquals("audio/mpeg", head.header("Content-Type"))
    }

    @Test
    fun parsesHttpRedirect() {
        val head = parseRadioHttpHead("HTTP/1.1 302 Found\nLocation: /next\n\n")!!
        assertEquals(302, head.status)
        assertEquals("/next", head.header("location"))
    }

    @Test
    fun rejectsNonHttpAnswer() {
        assertNull(parseRadioHttpHead("garbage"))
        assertNull(parseRadioHttpHead(""))
    }

    @Test
    fun resolvesRedirects() {
        assertEquals("http://a.example/next", resolveRadioRedirect("http://a.example/x/y", "/next"))
        assertEquals("https://b.example/s", resolveRadioRedirect("http://a.example/x", "https://b.example/s"))
    }
}
