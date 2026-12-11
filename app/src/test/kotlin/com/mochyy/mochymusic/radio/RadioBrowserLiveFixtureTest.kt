package com.mochyy.mochymusic.radio

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

class RadioBrowserLiveFixtureTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/radio/$name"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun decodesStationFieldsFromThePublicCatalog() {
        val stations = json.decodeFromString<List<RadioStation>>(fixture("stations-live.json"))
        val los40 = stations.single { it.id == "86fb3b9a-2b61-11e8-91bf-52543be04c81" }
        assertEquals("Los 40 Principales México", los40.name)
        assertEquals("MX", los40.countryCode)
        assertEquals("Ciudad de México", los40.location)
        assertEquals(listOf("hits", "latin pop", "top 40"), los40.genres)
        assertEquals(128, los40.bitrate)
        assertEquals(1, los40.lastCheckOk)
        assertTrue(los40.resolvedUrl.startsWith("http://"))
        assertTrue(requireNotNull(los40.logo).startsWith("https://"))
        assertNull(stations.single { it.name == "Oldies Internet Radio" }.logo)
    }

    @Test
    fun triesTheNextMirrorAndUsesItFirstOnTheFollowingRequest() = runBlocking {
        val discovered = json.parseToJsonElement(fixture("servers-live.json")).jsonArray.single()
            .jsonObject.getValue("name").jsonPrimitive.content
        val unavailable = "mirror-fallido.invalid"
        // Seed the cache and use an in-process request so the production retry loop opens no sockets.
        val mirrors = RadioBrowser::class.java.getDeclaredField("mirrors").apply { isAccessible = true }
        val previous = mirrors.get(null)
        try {
            mirrors.set(null, listOf(unavailable, discovered))
            val attempted = mutableListOf<String>()
            val result = fromMirror { host ->
                attempted += host
                if (host == unavailable) throw IOException("Test mirror unavailable")
                host
            }
            assertEquals(discovered, result)
            assertEquals(listOf(unavailable, discovered), attempted)

            attempted.clear()
            val next = fromMirror { host ->
                attempted += host
                host
            }
            assertEquals(discovered, next)
            assertEquals(listOf(discovered), attempted)
        } finally {
            mirrors.set(null, previous)
        }
    }

    private suspend fun fromMirror(request: suspend (String) -> String): String =
        suspendCoroutineUninterceptedOrReturn { continuation ->
            val method = RadioBrowser::class.java.getDeclaredMethod(
                "fromMirror", Function2::class.java, Continuation::class.java,
            )
            method.isAccessible = true
            method.invoke(RadioBrowser, request, continuation)
        }
}
